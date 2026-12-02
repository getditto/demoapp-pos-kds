import XCTest

final class KitchenOrdersTests: XCTestCase {
    func testKitchenAdvancesThroughExistingStagesAndStopsAtTerminalStates() {
        XCTAssertEqual(OrderStatus.inProcess.next, .processed)
        XCTAssertEqual(OrderStatus.processed.next, .delivered)
        XCTAssertNil(OrderStatus.delivered.next)
        XCTAssertNil(OrderStatus.canceled.next)
    }

}
