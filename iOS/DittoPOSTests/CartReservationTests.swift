import Combine
import XCTest

@MainActor final class CartReservationTests: XCTestCase {
    func testEditsReturnGroupedUnitsAndKeepRecordedDetailsWithoutDoubleCountingHeldStock() throws {
        let id = DocumentID(id: "coffee", locationId: "A")
        let item = SaleItem(documentId: id, name: "New name", price: Price(cents: 250), quantity: 1)
        var order = Order.new(locationId: "A")
        order.cart = ["first": CartLineItem(saleItemId: "coffee", name: "Recorded", price: Price(cents: 100), qty: 2, createdAt: Date(timeIntervalSince1970: 1)), "second": CartLineItem(saleItemId: "coffee", name: "Later", price: Price(cents: 200), qty: 3)]
        let added = try XCTUnwrap(CartReservations.adding(item, to: order))
        XCTAssertEqual(added.stockDeltas, [id: -1])
        XCTAssertEqual(added.updatedLines["first"]?.qty, 3)
        XCTAssertEqual(added.updatedLines["first"]?.name, "Recorded")
        XCTAssertEqual(added.updatedLines["first"]?.price.amount, 100)
        let decrease = try XCTUnwrap(CartReservations.decreasing("first", in: order, catalog: [item]))
        XCTAssertEqual(decrease.stockDeltas, [id: 1])
        XCTAssertEqual(decrease.updatedLines["first"]?.qty, 1)
        let remove = try XCTUnwrap(CartReservations.decreasing("second", in: order, catalog: [item], removeLine: true))
        XCTAssertEqual(remove.removedLines, ["second"])
        XCTAssertEqual(remove.stockDeltas, [id: 3])
        let cancel = try XCTUnwrap(CartReservations.clearing(order, cancel: true))
        XCTAssertEqual(Set(cancel.removedLines), ["first", "second"])
        XCTAssertEqual(cancel.stockDeltas, [id: 5])
        XCTAssertEqual(cancel.status, .canceled)
        let paid = order.addingPayment(Payment(type: .cash, amount: order.total), paymentId: "cash")
        XCTAssertNil(CartReservations.clearing(paid, cancel: true))
        XCTAssertNil(CartReservations.decreasing("first", in: paid, catalog: [item]))
        XCTAssertNil(CartReservations.adding(item, to: paid))
    }

    func testZeroAvailableAllowsHeldFreeUnitsButNegativeStockBlocksAndRecovers() throws {
        let id = DocumentID(id: "sample", locationId: "A")
        var item = SaleItem(documentId: id, name: "Sample", price: Price(cents: 0), quantity: 0)
        var order = Order.new(locationId: "A")
        order.cart = ["line": CartLineItem(from: item, qty: 2)]
        XCTAssertTrue(CartReservations.canPay(order, catalog: [item]))
        XCTAssertNil(CartReservations.adding(item, to: order))
        XCTAssertNil(CartReservations.shortage(for: order.cart["line"]!, orderId: order.documentId, catalog: [item]))
        item = SaleItem(documentId: id, name: "Sample", price: Price(cents: 0), quantity: -2)
        XCTAssertFalse(CartReservations.canPay(order, catalog: [item]))
        XCTAssertTrue(CartReservations.shortage(for: order.cart["line"]!, orderId: order.documentId, catalog: [item])?.contains("-2 available") == true)
        item = SaleItem(documentId: id, name: "Sample", price: Price(cents: 0), quantity: 1)
        XCTAssertTrue(CartReservations.canPay(order, catalog: [item]))
        XCTAssertNotNil(CartReservations.adding(item, to: order))
        let foreign = SaleItem(documentId: DocumentID(id: "sample", locationId: "B"), name: "Foreign", price: Price(cents: 0), quantity: 20)
        XCTAssertNil(CartReservations.adding(foreign, to: order))
        XCTAssertFalse(CartReservations.canPay(order, catalog: [foreign]))
    }

    func testReadyCatalogRemovesOnlyMissingUnpaidLinesWithoutReturningStock() throws {
        var order = Order.new(locationId: "A")
        order.cart = Dictionary(uniqueKeysWithValues: ["missing", "positive", "zero", "negative"].map { ($0, CartLineItem(saleItemId: $0, name: $0, price: Price(cents: 100), qty: 2)) })
        let catalog = [("positive", Int64(4)), ("zero", 0), ("negative", -1)].map { SaleItem(documentId: DocumentID(id: $0.0, locationId: "A"), name: $0.0, price: Price(cents: 100), quantity: $0.1) }
        XCTAssertNil(CartReservations.removingDeletedItems(from: order, catalog: nil))
        let change = try XCTUnwrap(CartReservations.removingDeletedItems(from: order, catalog: catalog))
        XCTAssertEqual(change.removedLines, ["missing"])
        XCTAssertTrue(change.updatedLines.isEmpty)
        XCTAssertTrue(change.stockDeltas.isEmpty)
        let paid = order.addingPayment(Payment(type: .cash, amount: order.total), paymentId: "cash")
        XCTAssertNil(CartReservations.removingDeletedItems(from: paid, catalog: []))
    }

    func testLocationConfirmationAwaitsOneReturnBeforeActivationAndFailureLeavesSelectionIntact() async throws {
        enum Failure: Error { case write }
        var order = Order.new(locationId: "A")
        order.cart = ["line": CartLineItem(saleItemId: "coffee", name: "Coffee", price: Price(cents: 100), qty: 3)]
        let observed = CurrentValueSubject<Order?, Never>(order)
        var saved: DocumentID? = order.documentId
        let session = CartSession(savedId: saved, saveSelection: { saved = $0 }, createOrder: { _ in XCTFail("Location picker must not create an order") })
        let started = expectation(description: "Cancel transaction started")
        let gate = AsyncStream<Void>.makeStream()
        defer { gate.continuation.finish() }
        var events: [String] = []
        var fail = true
        let model = LocationSwitchModel(session: session, observe: { id in
            XCTAssertEqual(id, order.documentId)
            return observed.eraseToAnyPublisher()
        }, apply: { change in
            XCTAssertEqual(change.stockDeltas, [DocumentID(id: "coffee", locationId: "A"): 3])
            XCTAssertEqual(change.status, .canceled)
            if fail { throw Failure.write }
            events.append("return")
            started.fulfill()
            for await _ in gate.stream { break }
        }, activeLocation: { "A" }, activate: { events.append("activate-\($0)") })
        let destination = Location(id: "B", name: "Destination")
        model.setVisible(true)
        model.request(destination)
        model.destination = nil
        XCTAssertTrue(events.isEmpty)
        XCTAssertEqual(saved, order.documentId)
        model.request(destination)
        do { try await model.confirm(destination); XCTFail("Injected failure was swallowed") } catch Failure.write { }
        XCTAssertEqual(saved, order.documentId)
        XCTAssertFalse(session.isBusy)
        fail = false
        let confirmation = Task { try await model.confirm(destination) }
        await fulfillment(of: [started], timeout: 5)
        let duplicate = Task { try await model.confirm(destination) }
        await Task.yield()
        XCTAssertEqual(events, ["return"])
        XCTAssertEqual(saved, order.documentId)
        gate.continuation.finish()
        try await confirmation.value
        try await duplicate.value
        XCTAssertEqual(events, ["return", "activate-B"])
        XCTAssertNil(saved)
        XCTAssertTrue(model.didSelect)
        model.setVisible(false)
    }
    func testLocationSelectionSkipsReturnsForSameEmptyAndCompletedCartsAndUsesTheLatestObservedReceipt() async throws {
        for state in ["same", "empty", "paid", "canceled", "paid-while-confirming"] {
            var order = Order.new(locationId: "A")
            if state != "empty" { order.cart["line"] = CartLineItem(saleItemId: "coffee", name: "Coffee", price: Price(cents: 100)) }
            if state == "paid" { order = order.addingPayment(Payment(type: .cash, amount: order.total), paymentId: "cash") }
            if state == "canceled" { order = order.appendingStatus(.canceled) }
            let observed = CurrentValueSubject<Order?, Never>(order)
            let session = CartSession(savedId: order.documentId, saveSelection: { _ in }, createOrder: { _ in XCTFail("Picker created an order") })
            let activated = expectation(description: state)
            var returnCount = 0
            let model = LocationSwitchModel(session: session, observe: { _ in observed.eraseToAnyPublisher() }, apply: { _ in returnCount += 1 }, activeLocation: { "A" }, activate: { _ in activated.fulfill() })
            let destination = Location(id: state == "same" ? "A" : "B", name: "Destination")
            model.setVisible(true)
            model.request(destination)
            if state == "paid-while-confirming" {
                XCTAssertNotNil(model.destination)
                observed.send(order.addingPayment(Payment(type: .cash, amount: order.total), paymentId: "cash"))
                try await model.confirm(destination)
            } else { XCTAssertNil(model.destination) }
            await fulfillment(of: [activated], timeout: 5)
            XCTAssertEqual(returnCount, 0, state)
            XCTAssertEqual(session.selectedId, state == "same" ? order.documentId : nil)
            model.setVisible(false)
        }
    }

}
