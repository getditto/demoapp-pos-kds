import Combine
import DittoSwift
import XCTest

@MainActor final class OrderStoreRegressionTests: XCTestCase {
    func testLocalEvictionIncludesMidnightAndUnpaidOrdersButRetainsLaterRecords() async throws {
        try await TestDitto.withInstance { ditto in
            let midnight = try DittoWireDate.date(from: "2026-04-01T00:00:00.000Z")
            let template = try OrderFixture.load()
            for (id, date) in [
                ("older", midnight.addingTimeInterval(-1)), ("midnight", midnight),
                ("after", midnight.addingTimeInterval(0.001)),
            ] {
                let order = Order(
                    documentId: DocumentID(id: id, locationId: "42"), cart: template.cart, payments: [:],
                    statusLog: template.statusLog, createdAt: date)
                try await insert(order, into: ditto)
            }
            var calendar = Calendar(identifier: .gregorian)
            calendar.timeZone = TimeZone(secondsFromGMT: 0)!
            let suite = "OrderEvictionTests.\(UUID().uuidString)"
            let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
            defer { defaults.removePersistentDomain(forName: suite) }
            let now = midnight.addingTimeInterval(12 * 60 * 60)
            let repository = OrdersRepository(
                ditto: ditto, locationPublisher: Just<String?>(nil).eraseToAnyPublisher(), now: { now }, defaults: defaults, calendar: calendar)
            try await repository.runEvictionIfDue()
            let result = try await ditto.store.execute(
                query: "SELECT * FROM pos_orders_v2 WHERE _id.locationId = :locationId", arguments: ["locationId": "42"])
            let remaining: [Order] = try result.decode()
            XCTAssertEqual(remaining.map(\.documentId.id), ["after"])
            XCTAssertEqual(defaults.double(forKey: "v2.lastEvictionAt"), now.timeIntervalSince1970)
        }
    }

    private func insert(_ order: Order, into ditto: Ditto) async throws {
        _ = try await ditto.store.execute(
            query: "INSERT INTO pos_orders_v2 DOCUMENTS (deserialize_json(:json))",
            arguments: ["json": try order.dittoJSONString()])
    }

}
