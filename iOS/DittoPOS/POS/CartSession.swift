import Combine
import Foundation

@MainActor final class CartSession: ObservableObject {
    @Published private(set) var selectedId: DocumentID?
    @Published private(set) var isBusy = false
    private let saveSelection: (DocumentID?) -> Void
    private let createOrder: (Order) async throws -> Void

    init(savedId: DocumentID?, saveSelection: @escaping (DocumentID?) -> Void, createOrder: @escaping (Order) async throws -> Void) {
        selectedId = savedId
        self.saveSelection = saveSelection
        self.createOrder = createOrder
    }

    convenience init(repository: OrdersRepository, defaults: UserDefaults = .standard) {
        let key = "live.ditto.DittoPOS.selectedCart"
        let saved = defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(DocumentID.self, from: $0) }
        self.init(savedId: saved, saveSelection: { id in
            defaults.set(id.flatMap { try? JSONEncoder().encode($0) }, forKey: key)
        }, createOrder: repository.add)
    }

    func select(locationId: String) async throws {
        if selectedId?.locationId == locationId { return }
        _ = try await perform { try await self.openNewOrder(locationId: locationId) }
    }

    func openNewOrder(locationId: String) async throws {
        let order = Order.new(locationId: locationId)
        try await createOrder(order)
        selectedId = order.documentId
        saveSelection(selectedId)
    }

    func clearSelection() {
        selectedId = nil
        saveSelection(nil)
    }

    @discardableResult func perform(_ action: () async throws -> Void) async throws -> Bool {
        // Drop overlapping local actions; replaying them later could affect a newly selected cart.
        guard !isBusy else { return false }
        isBusy = true
        defer { isBusy = false }
        try await action()
        return true
    }
}
