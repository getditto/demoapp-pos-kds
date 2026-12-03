import Combine
import DittoSwift
import XCTest

@MainActor final class CartReservationStoreTests: XCTestCase {
    func testCartChangesPreserveFrozenPhotosAndPaymentDoesNotDeductAgain() async throws {
        try await TestDitto.withInstance { ditto in
            let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let orders = OrdersRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let id = DocumentID(id: "coffee", locationId: "A")
            let photo = try PhotoPreparation.prepare(PhotoTestImages.png(.red))
            try await catalog.create(
                SaleItemCreation(
                    metadata: SaleItemMetadata(documentId: id, name: "Recorded", price: Price(cents: 100)),
                    initialQuantity: 2), photo: photo)
            let foreign = DocumentID(id: id.id, locationId: "B")
            try await catalog.create(
                SaleItemCreation(
                    metadata: SaleItemMetadata(documentId: foreign, name: "Foreign", price: Price(cents: 200)),
                    initialQuantity: 7))
            var order = Order.new(locationId: "A")
            try await orders.add(order: order)
            let replacement = try PhotoPreparation.prepare(PhotoTestImages.png(.blue))
            let replacementAttachment = try await PhotoAttachments.importPhoto(
                replacement.data, mimeType: replacement.mimeType, store: ditto.store)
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
                    try await catalog.updateMetadata(
                        SaleItemMetadata(documentId: id, name: "Updated", price: Price(cents: 250)))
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
                try await catalog.create(
                    SaleItemCreation(
                        metadata: SaleItemMetadata(documentId: id, name: name, price: Price(cents: 0)),
                        initialQuantity: max(0, quantity)))
                if quantity < 0 { try await catalog.increment(quantity, id: id) }
                order.cart[name] = CartLineItem(saleItemId: name, name: name, price: Price(cents: 0), qty: 2)
            }
            try await orders.add(order: order)
            var creates = 0
            let session = CartSession(
                savedId: order.documentId, saveSelection: { _ in },
                createOrder: { new in
                    creates += 1
                    try await orders.add(order: new)
                })
            let pos = POSViewModel(
                ordersRepository: orders, saleItemsRepository: catalog, session: session,
                locationPublisher: location.eraseToAnyPublisher(), locationId: { location.value })
            defer { pos.setVisible(false) }
            await expect(pos.$saleItems, { $0.count == 4 }) { pos.setVisible(true) }
            await expect(pos.$currentOrder, { $0?.cart.count == 4 }) {}
            XCTAssertEqual(creates, 0)
            XCTAssertFalse(pos.canPay)
            try await pos.submitPayment()
            let blocked = try await readOrder(order.documentId, ditto)
            XCTAssertTrue(blocked.payments.isEmpty)
            try await catalog.restart(0, id: DocumentID(id: "negative", locationId: "A"))
            await expect(pos.$saleItems, { $0.first { $0.name == "negative" }?.quantity == 0 }) {}
            XCTAssertTrue(pos.canPay)
            _ = try await ditto.store.execute(
                query: "DELETE FROM sale_items_v2 WHERE _id.id = :id AND _id.locationId = :locationId",
                arguments: ["id": "missing", "locationId": "A"])
            await expect(pos.$currentOrder, { $0?.cart.count == 3 }) {}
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
            await expect(pos.$currentOrder, { $0?.documentId != order.documentId && $0?.cart.isEmpty == true }) {}
            XCTAssertEqual(creates, 1)
            let paid = try await readOrder(order.documentId, ditto)
            XCTAssertTrue(paid.isPaid)
            XCTAssertEqual(paid.cart, preserved.cart)
        }
    }

    func testEvictionReturnsOnlyExpiredSelectedCartReservationsOnce() async throws {
        try await TestDitto.withInstance { ditto in
            let midnight = try DittoWireDate.date(from: "2026-04-01T00:00:00.000Z")
            let day: TimeInterval = 24 * 60 * 60
            var now = midnight.addingTimeInterval(day / 2)
            var calendar = Calendar(identifier: .gregorian)
            calendar.timeZone = TimeZone(secondsFromGMT: 0)!
            let suite = UUID().uuidString
            let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
            defer { defaults.removePersistentDomain(forName: suite) }
            let orders = OrdersRepository(
                ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher(), now: { now }, defaults: defaults,
                calendar: calendar)
            let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
            let itemId = DocumentID(id: "coffee", locationId: "A")
            let foreignId = DocumentID(id: itemId.id, locationId: "B")
            for (id, quantity) in [(itemId, Int64(2)), (foreignId, 9)] {
                try await catalog.create(
                    SaleItemCreation(
                        metadata: SaleItemMetadata(documentId: id, name: "Coffee", price: Price(cents: 100)),
                        initialQuantity: quantity))
            }
            let recorded = CartLineItem(
                saleItemId: itemId.id, name: "Coffee", price: Price(cents: 100), qty: 2, createdAt: midnight)
            var selected = Order.new(locationId: "A", createdAt: midnight)
            selected.cart = [
                "first": recorded,
                "second": CartLineItem(
                    saleItemId: itemId.id, name: "Coffee", price: recorded.price, qty: 3, createdAt: midnight),
                "deleted": CartLineItem(
                    saleItemId: "deleted", name: "Deleted", price: recorded.price, createdAt: midnight),
            ]
            let peer = Order(
                documentId: DocumentID(id: selected.documentId.id, locationId: "B"), cart: ["peer": recorded],
                payments: [:], statusLog: selected.statusLog, createdAt: midnight)
            let other = Order.new(locationId: "A", createdAt: midnight).addingCartLineItem(
                recorded, lineItemId: "other")
            let newer = Order.new(locationId: "A", createdAt: midnight.addingTimeInterval(0.001)).addingCartLineItem(
                recorded, lineItemId: "newer")
            for order in [selected, peer, other, newer] { try await orders.add(order: order) }
            let preservedNewer = try await readOrder(newer.documentId, ditto)

            let selectedId = selected.documentId
            async let firstCleanup: Void = orders.runEvictionIfDue(selectedCartId: selectedId)
            async let secondCleanup: Void = orders.runEvictionIfDue(selectedCartId: selectedId)
            _ = try await (firstCleanup, secondCleanup)
            let returned = try await readItem(itemId, ditto)
            let untouched = try await readItem(foreignId, ditto)
            XCTAssertEqual(returned.quantity, 7)
            XCTAssertEqual(untouched.quantity, 9)
            let remaining = try await ditto.store.execute(query: "SELECT * FROM pos_orders_v2")
            let retained: [Order] = try remaining.decode()
            XCTAssertEqual(retained, [preservedNewer])
            let catalogResult = try await ditto.store.execute(query: "SELECT * FROM sale_items_v2")
            XCTAssertEqual(catalogResult.items.count, 2, "Canceling a deleted product must not recreate it")
            XCTAssertTrue(ditto.store.observers.isEmpty)

            try await orders.runEvictionIfDue(selectedCartId: selected.documentId)
            now = now.addingTimeInterval(day)
            try await orders.runEvictionIfDue(selectedCartId: selected.documentId)
            let repeated = try await readItem(itemId, ditto)
            XCTAssertEqual(repeated.quantity, 7)
        }
    }

    func testEvictionKeepsStockForPaidCanceledMissingNewerAndNotYetDueSelections() async throws {
        for scenario in ["paid", "canceled", "missing", "newer", "not-due", "empty"] {
            try await TestDitto.withInstance { ditto in
                let midnight = try DittoWireDate.date(from: "2026-04-01T00:00:00.000Z")
                let now = midnight.addingTimeInterval(12 * 60 * 60)
                var calendar = Calendar(identifier: .gregorian)
                calendar.timeZone = TimeZone(secondsFromGMT: 0)!
                let suite = UUID().uuidString
                let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
                defer { defaults.removePersistentDomain(forName: suite) }
                if scenario == "not-due" { defaults.set(now.timeIntervalSince1970, forKey: OrderEviction.lastRunKey) }
                let orders = OrdersRepository(
                    ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher(), now: { now }, defaults: defaults,
                    calendar: calendar)
                let catalog = SaleItemsRepository(ditto: ditto, locationPublisher: Just(nil).eraseToAnyPublisher())
                let id = DocumentID(id: "coffee", locationId: "A")
                try await catalog.create(
                    SaleItemCreation(
                        metadata: SaleItemMetadata(documentId: id, name: "Coffee", price: Price(cents: 100)),
                        initialQuantity: 2))
                var selected = Order.new(
                    locationId: "A", createdAt: scenario == "newer" ? midnight.addingTimeInterval(0.001) : midnight)
                if scenario != "empty" {
                    selected = selected.addingCartLineItem(
                        CartLineItem(saleItemId: id.id, name: "Coffee", price: Price(cents: 100)), lineItemId: "line")
                }
                if scenario == "paid" {
                    selected = selected.addingPayment(Payment(type: .cash, amount: selected.total), paymentId: "cash")
                }
                if scenario == "canceled" { selected = selected.appendingStatus(.canceled) }
                if scenario != "missing" { try await orders.add(order: selected) }

                try await orders.runEvictionIfDue(selectedCartId: selected.documentId)
                let unchanged = try await readItem(id, ditto)
                XCTAssertEqual(unchanged.quantity, 2, scenario)
                let result = try await ditto.store.execute(query: "SELECT * FROM pos_orders_v2")
                XCTAssertEqual(result.items.count, ["newer", "not-due"].contains(scenario) ? 1 : 0, scenario)
            }
        }
    }

    private func readItem(_ id: DocumentID, _ ditto: Ditto) async throws -> SaleItem {
        let result = try await ditto.store.execute(
            query:
                "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": id.id, "locationId": id.locationId])
        let items: [SaleItem] = result.decodeOrSkip()
        return try XCTUnwrap(items.first)
    }
    private func readOrder(_ id: DocumentID, _ ditto: Ditto) async throws -> Order {
        let result = try await ditto.store.execute(
            query: "SELECT * FROM pos_orders_v2 WHERE _id.id = :id AND _id.locationId = :locationId",
            arguments: ["id": id.id, "locationId": id.locationId])
        let items: [Order] = result.decodeOrSkip()
        return try XCTUnwrap(items.first)
    }
    private func expect<P: Publisher>(_ publisher: P, _ predicate: @escaping (P.Output) -> Bool, action: () -> Void)
        async where P.Failure == Never
    {
        let ready = expectation(description: "Observed expected POS state")
        let subscription = publisher.filter(predicate).prefix(1).sink { _ in ready.fulfill() }
        defer { subscription.cancel() }
        action()
        await fulfillment(of: [ready], timeout: 5)
    }
}
