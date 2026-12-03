import Combine
import DittoSwift
import XCTest

@MainActor final class ItemEditStoreTests: XCTestCase {
    func testMetadataAndPhotoEditsKeepConcurrentStockAndFrozenReceiptsWhileExplicitQuantityRestarts() async throws {
        try await TestDitto.withInstance { ditto in
            let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let orders = OrdersRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let id = DocumentID(id: "coffee", locationId: "A")
            let foreign = DocumentID(id: id.id, locationId: "B")
            let metadata = SaleItemMetadata(documentId: id, name: "Coffee", price: Price(cents: 195))
            try await catalog.create(
                SaleItemCreation(metadata: metadata, initialQuantity: 2),
                photo: PhotoPreparation.prepare(PhotoTestImages.png(.red)))
            try await catalog.create(
                SaleItemCreation(
                    metadata: SaleItemMetadata(documentId: foreign, name: "Other", price: Price(cents: 250)),
                    initialQuantity: 9))
            let original = try await item(id, ditto)
            let recorded = Order.new(locationId: "A").addingCartLineItem(
                CartLineItem(from: original), lineItemId: "coffee")
            let paid = recorded.addingPayment(Payment(type: .cash, amount: recorded.total), paymentId: "cash")
            try await orders.add(order: paid)
            let frozen = try await order(paid.documentId, ditto)
            let model = ItemEditModel(
                item: original, currentLocation: { "A" }, save: catalog.edit, delete: catalog.delete)
            model.draft.name = "Edited"
            model.draft.price = "0"
            try await catalog.increment(-4, id: id)
            let savedMetadata = try await model.submit()
            XCTAssertTrue(savedMetadata)
            let metadataOnly = try await item(id, ditto)
            XCTAssertEqual(metadataOnly.quantity, -2)
            XCTAssertEqual(metadataOnly.name, "Edited")
            XCTAssertEqual(metadataOnly.price.amount, 0)
            XCTAssertEqual(metadataOnly.image, original.image)
            let photoModel = ItemEditModel(
                item: metadataOnly, currentLocation: { "A" }, save: catalog.edit, delete: catalog.delete)
            photoModel.draft.photo.select(try PhotoPreparation.prepare(PhotoTestImages.png(.blue)))
            let savedPhoto = try await photoModel.submit()
            XCTAssertTrue(savedPhoto)
            let replaced = try await item(id, ditto)
            XCTAssertEqual(replaced.quantity, -2)
            XCTAssertNotNil(replaced.image)
            XCTAssertNotEqual(replaced.image, original.image)
            let replacementAndQuantity = ItemEditModel(
                item: replaced, currentLocation: { "A" }, save: catalog.edit, delete: catalog.delete)
            replacementAndQuantity.draft.quantity = "6"
            replacementAndQuantity.draft.photo.select(try PhotoPreparation.prepare(PhotoTestImages.png(.green)))
            let savedBoth = try await replacementAndQuantity.submit()
            XCTAssertTrue(savedBoth)
            let combined = try await item(id, ditto)
            XCTAssertEqual(combined.quantity, 6)
            XCTAssertNotEqual(combined.image, replaced.image)
            let absolute = ItemEditModel(
                item: combined, currentLocation: { "A" }, save: catalog.edit, delete: catalog.delete)
            absolute.draft.quantity = "0"
            absolute.draft.photo.remove()
            try await catalog.increment(5, id: id)
            XCTAssertEqual(absolute.draft.quantity, "0")
            XCTAssertTrue(absolute.canSave)
            XCTAssertTrue(ditto.store.observers.isEmpty)
            let savedQuantity = try await absolute.submit()
            XCTAssertTrue(savedQuantity)
            let withoutPhoto = try await item(id, ditto)
            XCTAssertEqual(withoutPhoto.quantity, 0)
            XCTAssertNil(withoutPhoto.image)
            let preserved = try await order(paid.documentId, ditto)
            XCTAssertEqual(preserved, frozen)
            let untouched = try await item(foreign, ditto)
            XCTAssertEqual(untouched.quantity, 9)
            XCTAssertEqual(untouched.name, "Other")
        }
    }

    func testDeletingItemsCleansUnpaidLinesOnPOSReentryWithoutReturningStockOrChangingPaidHistory() async throws {
        try await TestDitto.withInstance { ditto in
            let ids = Just<String?>("A").eraseToAnyPublisher()
            let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: ids)
            let orders = OrdersRepository(ditto: ditto, locationPublisher: ids)
            for (name, location, quantity) in [("coffee", "A", Int64(1)), ("tea", "A", 2), ("coffee", "B", 9)] {
                try await catalog.create(
                    SaleItemCreation(
                        metadata: SaleItemMetadata(
                            documentId: DocumentID(id: name, locationId: location), name: name, price: Price(cents: 195)
                        ), initialQuantity: quantity))
            }
            let coffee = try await item(DocumentID(id: "coffee", locationId: "A"), ditto)
            let tea = try await item(DocumentID(id: "tea", locationId: "A"), ditto)
            let cart = Order.new(locationId: "A").addingCartLineItem(CartLineItem(from: coffee), lineItemId: "coffee")
                .addingCartLineItem(CartLineItem(from: tea, qty: 2), lineItemId: "tea")
            let recorded = Order.new(locationId: "A").addingCartLineItem(
                CartLineItem(from: coffee), lineItemId: "coffee")
            let paid = recorded.addingPayment(Payment(type: .cash, amount: recorded.total), paymentId: "cash")
            try await orders.add(order: cart)
            try await orders.add(order: paid)
            let frozen = try await order(paid.documentId, ditto)
            let session = CartSession(savedId: cart.documentId, saveSelection: { _ in }, createOrder: orders.add)
            let pos = POSViewModel(
                ordersRepository: orders, saleItemsRepository: catalog, session: session, locationPublisher: ids,
                locationId: { "A" })
            defer { pos.setVisible(false) }
            let editor = ItemEditModel(
                item: coffee, currentLocation: { "A" }, save: catalog.edit, delete: catalog.delete)
            let deleted = try await editor.deleteItem()
            XCTAssertTrue(deleted)
            XCTAssertTrue(ditto.store.observers.isEmpty)
            let stillUnobserved = try await order(cart.documentId, ditto)
            XCTAssertEqual(stillUnobserved.cart.count, 2)
            await expect(pos.$currentOrder, { $0?.cart.keys.sorted() == ["tea"] }) { pos.setVisible(true) }
            let unchangedTea = try await item(tea.documentId, ditto)
            XCTAssertEqual(unchangedTea.quantity, 2)
            let other = try await item(DocumentID(id: "coffee", locationId: "B"), ditto)
            XCTAssertEqual(other.quantity, 9)
            let preserved = try await order(paid.documentId, ditto)
            XCTAssertEqual(preserved, frozen)
            let last = ItemEditModel(item: tea, currentLocation: { "A" }, save: catalog.edit, delete: catalog.delete)
            let deletedLast = try await last.deleteItem()
            XCTAssertTrue(deletedLast)
            await expect(pos.$currentOrder, { $0?.cart.isEmpty == true }) {}
            let empty = try await ditto.store.execute(
                query: "SELECT * FROM sale_items_v2 WHERE _id.locationId = :locationId", arguments: ["locationId": "A"])
            XCTAssertTrue(empty.items.isEmpty)
            let paidAfterEmptyCatalog = try await order(paid.documentId, ditto)
            XCTAssertEqual(paidAfterEmptyCatalog, frozen)
        }
    }

    private func item(_ id: DocumentID, _ ditto: Ditto) async throws -> SaleItem {
        let result = try await ditto.store.execute(
            query:
                "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": id.id, "locationId": id.locationId])
        let values: [SaleItem] = result.decodeOrSkip()
        return try XCTUnwrap(values.first)
    }
    private func order(_ id: DocumentID, _ ditto: Ditto) async throws -> Order {
        let result = try await ditto.store.execute(
            query: "SELECT * FROM pos_orders_v2 WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": id.id, "locationId": id.locationId])
        let values: [Order] = result.decodeOrSkip()
        return try XCTUnwrap(values.first)
    }
    private func expect<P: Publisher>(_ publisher: P, _ predicate: @escaping (P.Output) -> Bool, action: () -> Void)
        async where P.Failure == Never
    {
        let ready = expectation(description: "POS observed catalog deletion")
        let subscription = publisher.filter(predicate).prefix(1).sink { _ in ready.fulfill() }
        defer { subscription.cancel() }
        action()
        await fulfillment(of: [ready], timeout: 5)
    }
}
