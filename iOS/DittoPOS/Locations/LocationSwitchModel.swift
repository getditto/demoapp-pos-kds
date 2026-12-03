import Combine
import Foundation

@MainActor final class LocationSwitchModel: ObservableObject {
    @Published private(set) var isLoading = true
    @Published var destination: Location?
    @Published private(set) var didSelect = false
    private var order: Order?
    private let session: CartSession
    private let observe: (DocumentID) -> AnyPublisher<Order?, Never>
    private let apply: (CartChange) async throws -> Void
    private let activeLocation: () -> String?
    private let activate: (String) -> Void
    private let observation = VisibleObservation<DocumentID, Order?>()
    private var cancellables = Set<AnyCancellable>()
    private var visible = false

    init(session: CartSession, observe: @escaping (DocumentID) -> AnyPublisher<Order?, Never>, apply: @escaping (CartChange) async throws -> Void,
         activeLocation: @escaping () -> String?, activate: @escaping (String) -> Void) {
        self.session = session; self.observe = observe; self.apply = apply
        self.activeLocation = activeLocation; self.activate = activate
        session.$isBusy.receive(on: DispatchQueue.main).sink { [weak self] _ in self?.objectWillChange.send() }.store(in: &cancellables)
        session.$selectedId.dropFirst().receive(on: DispatchQueue.main).sink { [weak self] _ in self?.updateObservation() }.store(in: &cancellables)
    }

    var canSelect: Bool { !isLoading && !session.isBusy && !didSelect }

    func setVisible(_ value: Bool) { guard visible != value else { return }; visible = value; updateObservation() }

    private func updateObservation() {
        order = nil
        let id = visible && session.selectedId?.locationId == activeLocation() ? session.selectedId : nil
        isLoading = id != nil
        observation.set(id, observe: observe) { [weak self] order in self?.order = order; self?.isLoading = false }
    }

    func request(_ location: Location) {
        guard canSelect else { return }
        if location.id != activeLocation(), let order, !order.isPaid, !order.cart.isEmpty { destination = location }
        else { Task { try! await complete(location, cancelCart: false) } }
    }

    func confirm(_ destination: Location) async throws {
        guard canSelect else { return }
        try await complete(destination, cancelCart: true)
    }

    private func complete(_ location: Location, cancelCart: Bool) async throws {
        try await session.perform {
            guard !self.didSelect else { return }
            // Release the outgoing cart before location changes replace its query and sync scope.
            if location.id != self.activeLocation() {
                if cancelCart, let order = self.order, order.documentId.locationId == self.activeLocation(), let change = CartReservations.clearing(order, cancel: true) {
                    try await self.apply(change)
                }
                self.session.clearSelection()
            }
            self.didSelect = true
            self.destination = nil
            self.activate(location.id)
        }
    }
}
