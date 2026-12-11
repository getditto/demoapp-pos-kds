import Combine
import DittoSwift
import XCTest

@MainActor final class StoreObserverTests: XCTestCase {
    private struct Item: Decodable, Sendable {
        let name: String
        let decodedOnMainThread: Bool

        private enum CodingKeys: CodingKey { case name }

        init(from decoder: Decoder) throws {
            name = try decoder.container(keyedBy: CodingKeys.self).decode(String.self, forKey: .name)
            decodedOnMainThread = Thread.isMainThread
        }
    }

    func testAdapterForwardsBoundQueryAndDecodesInitialAndSubsequentResults() async throws {
        try await TestDitto.withInstance { ditto in
            for (id, location, name) in [("one", "A", "Other location"), ("two", "B", "Initial")] {
                _ = try await ditto.store.execute(
                    query: "INSERT INTO observer_test DOCUMENTS (:item)",
                    arguments: ["item": ["_id": id, "locationId": location, "name": name]])
            }
            let initial = expectation(description: "Decoded initial payload")
            let updated = expectation(description: "Decoded updated payload")
            initial.assertForOverFulfill = false
            updated.assertForOverFulfill = false
            let subscription = ditto.store.observePublisher(
                query: "SELECT * FROM observer_test WHERE locationId = :locationId",
                arguments: ["locationId": "B"], mapTo: Item.self
            ).sink { items in
                    XCTAssertTrue(Thread.isMainThread, "UI delivery must stay on main")
                    XCTAssertTrue(items.allSatisfy { !$0.decodedOnMainThread }, "Decoding must leave main free")
                    let names = items.map(\.name)
                    XCTAssertTrue(names == ["Initial"] || names == ["Updated"], "Unexpected decoded payload: \(names)")
                    if names == ["Initial"] { initial.fulfill() }
                    if names == ["Updated"] { updated.fulfill() }
                }
            defer { subscription.cancel() }
            await fulfillment(of: [initial], timeout: 5)
            _ = try await ditto.store.execute(
                query: "UPDATE observer_test SET name = :name WHERE _id = :id",
                arguments: ["name": "Updated", "id": "two"])
            await fulfillment(of: [updated], timeout: 5)
        }
    }

    func testAdapterWaitsForUISubscriberBeforeAcceptingMoreResults() async throws {
        try await TestDitto.withInstance { ditto in
            let timeout: TimeInterval = 5
            let initialName = "Initial"
            let latestName = "Latest"
            let intermediateUpdateCount = 20
            let initialDeliveryStarted = expectation(description: "UI begins consuming the initial value")
            let writesFinished = DispatchSemaphore(value: 0)
            let latestWriteObserved = expectation(description: "Control observer confirms the final write")
            let latestValueDelivered = expectation(description: "UI receives the latest committed value")
            var receivedNames: [String] = []

            _ = try await ditto.store.execute(
                query: "INSERT INTO observer_test DOCUMENTS (:item)",
                arguments: ["item": ["_id": "busy-ui", "locationId": "A", "name": initialName]])

            let controlObserver = try ditto.store.registerObserver(
                query: "SELECT name FROM observer_test WHERE locationId = :locationId",
                arguments: ["locationId": "A"],
                deliverOn: DispatchQueue(label: "live.ditto.pos.tests.observer-control")
            ) { result in
                for item in result.items {
                    defer { item.dematerialize() }
                    if item.value["name"] as? String == latestName { latestWriteObserved.fulfill() }
                }
            }
            defer { controlObserver.cancel() }

            let subscription = ditto.store.observePublisher(
                query: "SELECT * FROM observer_test WHERE locationId = :locationId",
                arguments: ["locationId": "A"], mapTo: Item.self
            ).sink { items in
                for item in items {
                    receivedNames.append(item.name)
                    if item.name == initialName {
                        initialDeliveryStarted.fulfill()
                        // Hold UI consumption until a separate observer confirms the whole burst.
                        XCTAssertEqual(writesFinished.wait(timeout: .now() + timeout), .success)
                    } else if item.name == latestName {
                        latestValueDelivered.fulfill()
                    }
                }
            }
            defer { subscription.cancel() }

            let backgroundWritesTask = Task.detached {
                defer { writesFinished.signal() }
                guard await XCTWaiter.fulfillment(of: [initialDeliveryStarted], timeout: timeout) == .completed else {
                    XCTFail("UI did not begin consuming the initial result")
                    return
                }
                let names = (1...intermediateUpdateCount).map { "Intermediate \($0)" } + [latestName]
                for name in names {
                    _ = try await ditto.store.execute(
                        query: "UPDATE observer_test SET name = :name WHERE _id = :id",
                        arguments: ["name": name, "id": "busy-ui"])
                }
                let confirmationResult = await XCTWaiter.fulfillment(of: [latestWriteObserved], timeout: timeout)
                XCTAssertEqual(confirmationResult, .completed)
            }
            await fulfillment(of: [latestValueDelivered], timeout: timeout * 2)
            try await backgroundWritesTask.value

            XCTAssertEqual(receivedNames.first, initialName)
            XCTAssertEqual(receivedNames.last, latestName)
            XCTAssertFalse(receivedNames.contains { $0.hasPrefix("Intermediate ") },
                           "The adapter must not queue intermediate results while its UI subscriber is busy")
        }
    }
}
