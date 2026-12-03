import Foundation

struct CartChange: Sendable {
    let orderId: DocumentID
    var updatedLines: [String: CartLineItem] = [:]
    var removedLines: [String] = []
    var stockDeltas: [DocumentID: Int64] = [:]
    var status: OrderStatus?
}

enum CartReservations {
    static func adding(_ item: SaleItem, to order: Order) -> CartChange? {
        guard !order.isPaid, item.documentId.locationId == order.documentId.locationId, item.quantity > 0 else { return nil }
        // Catalog edits must not change an open cart's captured price or photo.
        let existing = order.cart.filter { $0.value.saleItemId == item.documentId.id }.min { $0.value.createdAt < $1.value.createdAt }
        let key = existing?.key ?? CartLineItem.newLineItemId()
        var line = existing?.value ?? CartLineItem(from: item, qty: 0)
        line.qty += 1
        return CartChange(orderId: order.documentId, updatedLines: [key: line], stockDeltas: [item.documentId: -1], status: .inProcess)
    }

    static func decreasing(_ lineId: String, in order: Order, catalog: [SaleItem], removeLine: Bool = false) -> CartChange? {
        guard !order.isPaid, var line = order.cart[lineId] else { return nil }
        let returned = removeLine ? line.qty : 1
        line.qty -= returned
        let id = DocumentID(id: line.saleItemId, locationId: order.documentId.locationId)
        // Deleting a product also discards its reservations, so stale lines carry no stock credit.
        let deltas: [DocumentID: Int64] = catalog.contains(where: { $0.documentId == id }) ? [id: Int64(returned)] : [:]
        return CartChange(orderId: order.documentId, updatedLines: line.qty > 0 ? [lineId: line] : [:], removedLines: line.qty > 0 ? [] : [lineId], stockDeltas: deltas)
    }

    static func clearing(_ order: Order, cancel: Bool = false) -> CartChange? {
        guard !order.isPaid, !order.cart.isEmpty else { return nil }
        // Several recorded lines can share a product; clearing must return all of their units.
        var deltas: [DocumentID: Int64] = [:]
        for line in order.cart.values {
            let id = DocumentID(id: line.saleItemId, locationId: order.documentId.locationId)
            deltas[id, default: 0] += Int64(line.qty)
        }
        return CartChange(orderId: order.documentId, removedLines: Array(order.cart.keys), stockDeltas: deltas, status: cancel ? .canceled : nil)
    }

    static func removingDeletedItems(from order: Order, catalog: [SaleItem]?) -> CartChange? {
        // Until the first local result arrives, missing catalog data says nothing about deletion.
        guard !order.isPaid, let catalog else { return nil }
        let ids = Set(catalog.map(\.documentId))
        let removed = order.cart.filter { !ids.contains(DocumentID(id: $0.value.saleItemId, locationId: order.documentId.locationId)) }.map(\.key)
        guard !removed.isEmpty else { return nil }
        return CartChange(orderId: order.documentId, removedLines: removed)
    }

    static func shortage(for line: CartLineItem, orderId: DocumentID, catalog: [SaleItem]) -> String? {
        let id = DocumentID(id: line.saleItemId, locationId: orderId.locationId)
        guard let item = catalog.first(where: { $0.documentId == id }), item.quantity < 0 else { return nil }
        return "Out of stock (\(item.quantity) available). Remove items or update inventory to continue."
    }

    // This cart already holds its units, so reserving the last one still permits payment at zero stock.
    static func canPay(_ order: Order, catalog: [SaleItem]) -> Bool {
        guard !order.isPaid, !order.cart.isEmpty else { return false }
        return order.cart.values.allSatisfy { line in
            catalog.contains { $0.documentId == DocumentID(id: line.saleItemId, locationId: order.documentId.locationId) && $0.quantity >= 0 }
        }
    }
}
