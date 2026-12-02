import Combine
import DittoSwift
import XCTest

@MainActor final class CartReservationStoreTests: XCTestCase {
    func testCartCounterAndFrozenPhotoCommitAndRollbackTogetherAndPaymentDoesNotDeductAgain() async throws {
        try await TestDitto.withInstance { ditto in
            let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let orders = OrdersRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let id = DocumentID(id: "coffee", locationId: "A")
            let photo = try PhotoPreparation.prepare(PhotoTestImages.png(.red))
            try await catalog.create(SaleItemCreation(metadata: SaleItemMetadata(documentId: id, name: "Recorded", price: Price(cents: 100)), initialQuantity: 2), photo: photo)
            let foreign = DocumentID(id: id.id, locationId: "B")
            try await catalog.create(SaleItemCreation(metadata: SaleItemMetadata(documentId: foreign, name: "Foreign", price: Price(cents: 200)), initialQuantity: 7))
            var order = Order.new(locationId: "A")
            try await orders.add(order: order)
            let replacement = try PhotoPreparation.prepare(PhotoTestImages.png(.blue))
            let replacementAttachment = try await PhotoAttachments.importPhoto(replacement.data, mimeType: replacement.mimeType, store: ditto.store)
            let item = try await readItem(id, ditto)
            for count in 1...2 {
                let currentItem = try await readItem(id, ditto)
                try await orders.apply(XCTUnwrap(CartReservations.adding(currentItem, to: order)))
                order = try await readOrder(order.documentId, ditto)
                let remaining = try await readItem(id, ditto)
                XCTAssertEqual(remaining.quantity, Int64(2 - count))
                XCTAssertEqual(order.cart.count, 1)
                XCTAssertEqual(order.cart.values.first?.qty, count)
                XCTAssertEqual(order.cart.values.first?.image, item.image)
                if count == 1 {
                    try await catalog.updateMetadata(SaleItemMetadata(documentId: id, name: "Updated", price: Price(cents: 250)))
                    try await PhotoAttachments.replace(replacementAttachment, for: id, executor: ditto.store)
                }
            }
            XCTAssertEqual(order.cart.values.first?.name, "Recorded")
            XCTAssertEqual(order.cart.values.first?.price.amount, 100)
            let zero = try await readItem(id, ditto)
            XCTAssertTrue(CartReservations.canPay(order, catalog: [zero]))
            XCTAssertNil(CartReservations.adding(zero, to: order))
            let key = try XCTUnwrap(order.cart.keys.first)
            let decrease = try XCTUnwrap(CartReservations.decreasing(key, in: order, catalog: [zero]))
            let statements = try CartCommands.statements(for: decrease)
            try await ditto.store.transaction { transaction in
                for statement in statements { try await transaction.execute(query: statement.query, arguments: statement.arguments) }
                return .rollback
            }
            let afterRollback = try await readOrder(order.documentId, ditto)
            let rollbackStock = try await readItem(id, ditto)
            XCTAssertEqual(afterRollback, order)
            XCTAssertEqual(rollbackStock.quantity, 0)
            try await orders.apply(decrease)
            order = try await readOrder(order.documentId, ditto)
            let returned = try await readItem(id, ditto)
            XCTAssertEqual(returned.quantity, 1)
            XCTAssertEqual(order.cart.values.first?.qty, 1)
            let statusBeforeClear = order.statusLog
            try await orders.apply(XCTUnwrap(CartReservations.clearing(order)))
            order = try await readOrder(order.documentId, ditto)
            let clearedStock = try await readItem(id, ditto)
            XCTAssertTrue(order.cart.isEmpty)
            XCTAssertEqual(order.statusLog, statusBeforeClear)
            XCTAssertEqual(clearedStock.quantity, 2)
            try await orders.apply(XCTUnwrap(CartReservations.adding(clearedStock, to: order)))
            order = try await readOrder(order.documentId, ditto)
            XCTAssertEqual(order.cart.values.first?.image, PhotoAttachments.reference(to: replacementAttachment))
            XCTAssertEqual(order.cart.values.first?.name, "Updated")
            XCTAssertEqual(order.cart.values.first?.price.amount, 250)
            try await orders.addPayment(Payment(type: .cash, amount: order.total), paymentId: "cash", to: order)
            let paid = try await readOrder(order.documentId, ditto)
            let paidStock = try await readItem(id, ditto)
            XCTAssertTrue(paid.isPaid)
            XCTAssertEqual(paidStock.quantity, 1)
            XCTAssertEqual(paid.cart.values.first?.image, PhotoAttachments.reference(to: replacementAttachment))
            let untouched = try await readItem(foreign, ditto)
            XCTAssertEqual(untouched.quantity, 7)
        }
    }

    func testPOSReactsToStockAndDeletionAndResumesPresentSelectionWithoutRecreatingIt() async throws {
        try await TestDitto.withInstance { ditto in
            let location = CurrentValueSubject<String?, Never>("A")
            let orders = OrdersRepository(ditto: ditto, locationPublisher: location.eraseToAnyPublisher())
            let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: location.eraseToAnyPublisher())
            var order = Order.new(locationId: "A")
            for (name, quantity) in [("missing", Int64(2)), ("positive", 4), ("zero", 0), ("negative", -1)] {
                let id = DocumentID(id: name, locationId: "A")
                try await catalog.create(SaleItemCreation(metadata: SaleItemMetadata(documentId: id, name: name, price: Price(cents: 0)), initialQuantity: max(0, quantity)))
                if quantity < 0 { try await catalog.increment(quantity, id: id) }
                order.cart[name] = CartLineItem(saleItemId: name, name: name, price: Price(cents: 0), qty: 2)
            }
            try await orders.add(order: order)
            var creates = 0
            let session = CartSession(savedId: order.documentId, saveSelection: { _ in }, createOrder: { new in creates += 1; try await orders.add(order: new) })
            let pos = POSViewModel(ordersRepository: orders, saleItemsRepository: catalog, session: session, locationPublisher: location.eraseToAnyPublisher(), locationId: { location.value })
            defer { pos.setVisible(false) }
            await expect(pos.$saleItems, { $0.count == 4 }) { pos.setVisible(true) }
            await expect(pos.$currentOrder, { $0?.cart.count == 4 }) { }
            XCTAssertEqual(creates, 0)
            XCTAssertFalse(pos.canPay)
            try await pos.submitPayment()
            let blocked = try await readOrder(order.documentId, ditto)
            XCTAssertTrue(blocked.payments.isEmpty)
            try await catalog.restart(0, id: DocumentID(id: "negative", locationId: "A"))
            await expect(pos.$saleItems, { $0.first { $0.name == "negative" }?.quantity == 0 }) { }
            XCTAssertTrue(pos.canPay)
            _ = try await ditto.store.execute(query: "DELETE FROM sale_items_v2 WHERE _id.id = :id AND _id.locationId = :locationId", arguments: ["id": "missing", "locationId": "A"])
            await expect(pos.$currentOrder, { $0?.cart.count == 3 }) { }
            let preserved = try XCTUnwrap(pos.currentOrder)
            XCTAssertEqual(Set(preserved.cart.keys), ["positive", "zero", "negative"])
            for (name, quantity) in [("positive", Int64(4)), ("zero", 0), ("negative", 0)] {
                let item = try await readItem(DocumentID(id: name, locationId: "A"), ditto)
                XCTAssertEqual(item.quantity, quantity)
            }
            pos.setVisible(false)
            XCTAssertTrue(ditto.store.observers.isEmpty)
            await expect(pos.$currentOrder, { $0 == preserved }) { pos.setVisible(true) }
            XCTAssertEqual(creates, 0)
            try await pos.submitPayment()
            await expect(pos.$currentOrder, { $0?.documentId != order.documentId && $0?.cart.isEmpty == true }) { }
            XCTAssertEqual(creates, 1)
            let paid = try await readOrder(order.documentId, ditto)
            XCTAssertTrue(paid.isPaid)
            XCTAssertEqual(paid.cart, preserved.cart)
        }
    }

    private func readItem(_ id: DocumentID, _ ditto: Ditto) async throws -> SaleItem {
        let result = try await ditto.store.execute(query: "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId", arguments: ["id": id.id, "locationId": id.locationId])
        let items: [SaleItem] = result.decodeOrSkip()
        return try XCTUnwrap(items.first)
    }
    private func readOrder(_ id: DocumentID, _ ditto: Ditto) async throws -> Order {
        let result = try await ditto.store.execute(query: "SELECT * FROM pos_orders_v2 WHERE _id.id = :id AND _id.locationId = :locationId", arguments: ["id": id.id, "locationId": id.locationId])
        let items: [Order] = result.decodeOrSkip()
        return try XCTUnwrap(items.first)
    }
    private func expect<P: Publisher>(_ publisher: P, _ predicate: @escaping (P.Output) -> Bool, action: () -> Void) async where P.Failure == Never {
        let ready = expectation(description: "Observed expected POS state")
        let subscription = publisher.filter(predicate).prefix(1).sink { _ in ready.fulfill() }
        defer { subscription.cancel() }
        action()
        await fulfillment(of: [ready], timeout: 5)
    }
}
