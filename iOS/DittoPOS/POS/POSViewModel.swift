import Combine
import DittoSwift
import Foundation

@MainActor class POSViewModel: ObservableObject {
    @Published private(set) var currentOrder: Order?
    @Published private(set) var saleItems: [SaleItem] = []
    @Published private(set) var isCatalogLoading = true
    var isLoading: Bool { isCatalogLoading || currentOrder == nil }
    var isBusy: Bool { session.isBusy }
    var canPay: Bool { !isBusy && currentOrder.map { CartReservations.canPay($0, catalog: saleItems) } == true }
    var photoStore: DittoStore { saleItemsRepository.store }
    var orderItems: [(id: String, item: CartLineItem)] {
        currentOrder?.cart.sorted { $0.value.createdAt < $1.value.createdAt }.map { (id: $0.key, item: $0.value) } ?? []
    }
    var presentation: POSPresentation { POSPresentation(order: currentOrder, itemCount: saleItems.count) }

    private let ordersRepository: OrdersRepository
    private let saleItemsRepository: SaleItemsRepository
    private let session: CartSession
    private let locationId: () -> String?
    private let catalogObservation = VisibleObservation<String, [SaleItem]>()
    private let orderObservation = VisibleObservation<DocumentID, Order?>()
    private var isVisible = false
    private var observedOrderId: DocumentID?
    private var observedLocation: String?
    private var cancellables = Set<AnyCancellable>()

    init(ordersRepository: OrdersRepository, saleItemsRepository: SaleItemsRepository, session: CartSession,
         locationPublisher: AnyPublisher<String?, Never>, locationId: @escaping () -> String?) {
        self.ordersRepository = ordersRepository
        self.saleItemsRepository = saleItemsRepository
        self.session = session
        self.locationId = locationId
        locationPublisher.removeDuplicates().receive(on: DispatchQueue.main).sink { [weak self] _ in
            self?.currentOrder = nil
            self?.activate()
        }.store(in: &cancellables)
        session.$selectedId.dropFirst().receive(on: DispatchQueue.main).sink { [weak self] _ in
            self?.updateObservations()
        }.store(in: &cancellables)
        session.$isBusy.receive(on: DispatchQueue.main).sink { [weak self] busy in
            self?.objectWillChange.send()
            if !busy { self?.removeDeletedLines() }
        }.store(in: &cancellables)
    }

    func setVisible(_ visible: Bool) {
        guard isVisible != visible else { return }
        isVisible = visible
        currentOrder = nil
        activate()
    }

    private func activate() {
        updateObservations()
        guard isVisible, let location = locationId() else { return }
        Task { try! await session.select(locationId: location); updateObservations() }
    }

    private func updateObservations() {
        let activeLocation = isVisible ? locationId() : nil
        if observedLocation != activeLocation {
            saleItems = []
            isCatalogLoading = true
            observedLocation = activeLocation
        }
        catalogObservation.set(activeLocation, observe: saleItemsRepository.observeLocationSaleItems) { [weak self] items in
            guard let self else { return }
            saleItems = items
            isCatalogLoading = false
            removeDeletedLines()
        }
        let id = session.selectedId
        let activeId = activeLocation == id?.locationId ? id : nil
        if observedOrderId != activeId { currentOrder = nil; observedOrderId = activeId }
        orderObservation.set(activeId, observe: ordersRepository.observeOrder) { [weak self] order in
            guard let self else { return }
            currentOrder = order
            if order == nil {
                guard let location = activeLocation else { return }
                Task { try! await session.perform { try await self.session.openNewOrder(locationId: location) } }
            } else {
                removeDeletedLines()
            }
        }
    }

    func shortage(for line: CartLineItem) -> String? {
        guard let order = currentOrder else { return nil }
        return CartReservations.shortage(for: line, orderId: order.documentId, catalog: saleItems)
    }

    func canAdd(_ id: DocumentID) -> Bool {
        !isBusy && currentOrder?.isPaid == false && saleItems.contains { $0.documentId == id && $0.quantity > 0 }
    }

    func addOrderItem(_ item: SaleItem) {
        mutate { order in
            guard let latest = self.saleItems.first(where: { $0.documentId == item.documentId }) else { return nil }
            return CartReservations.adding(latest, to: order)
        }
    }

    func decreaseLine(_ id: String, remove: Bool = false) {
        mutate { CartReservations.decreasing(id, in: $0, catalog: self.saleItems, removeLine: remove) }
    }

    func clearCurrentOrderCart() { mutate { CartReservations.clearing($0) } }

    func payCurrentOrder() { Task { try! await submitPayment() } }

    func submitPayment() async throws {
        try await session.perform {
            guard let order = self.currentOrder, order.documentId.locationId == self.locationId(),
                  !self.isCatalogLoading, CartReservations.canPay(order, catalog: self.saleItems) else { return }
            let payment = Payment(type: .cash, amount: order.total, status: .complete)
            try await self.ordersRepository.addPayment(payment, paymentId: Payment.newPaymentId(), to: order)
            try await self.session.openNewOrder(locationId: order.documentId.locationId)
        }
    }

    func linePresentation(id: String, line: CartLineItem) -> POSOrderLineViewModel? {
        guard let order = currentOrder else { return nil }
        let itemId = DocumentID(id: line.saleItemId, locationId: order.documentId.locationId)
        return POSOrderLineViewModel(id: id, line: line, orderID: order.documentId, shortage: shortage(for: line), canIncrease: canAdd(itemId), canEdit: !isBusy && !order.isPaid)
    }

    func increaseLine(_ id: String) {
        guard let order = currentOrder, let line = order.cart[id],
              let item = saleItems.first(where: { $0.documentId == DocumentID(id: line.saleItemId, locationId: order.documentId.locationId) }) else { return }
        addOrderItem(item)
    }

    private func mutate(_ change: @escaping (Order) -> CartChange?) {
        Task {
            try! await session.perform {
                guard let order = self.currentOrder, self.isVisible, !self.isCatalogLoading,
                      order.documentId.locationId == self.locationId(), let change = change(order) else { return }
                try await self.ordersRepository.apply(change)
            }
        }
    }

    private func removeDeletedLines() {
        guard isVisible, !isBusy, !isCatalogLoading, let order = currentOrder,
              let change = CartReservations.removingDeletedItems(from: order, catalog: saleItems) else { return }
        mutate { current in current.documentId == change.orderId ? CartReservations.removingDeletedItems(from: current, catalog: self.saleItems) : nil }
    }
}
