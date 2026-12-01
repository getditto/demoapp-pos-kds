import XCTest

final class POSPresentationTests: XCTestCase {
    func testCartActionCountsUnitsAndKeepsAFreeOrderAccessible() {
        var order = Order.new(locationId: "A")
        let empty = POSPresentation(order: order, itemCount: 1)
        XCTAssertFalse(empty.canOpenCart)
        XCTAssertTrue(empty.actionsDisabled)

        order.cart = [
            "sample": CartLineItem(saleItemId: "sample", name: "Free sample", price: Price(cents: 0), qty: 3),
            "water": CartLineItem(saleItemId: "water", name: "Water", price: Price(cents: 0), qty: 2)
        ]
        let filled = POSPresentation(order: order, itemCount: 2)
        XCTAssertTrue(filled.canOpenCart)
        XCTAssertFalse(filled.actionsDisabled)
        XCTAssertEqual(filled.cartAction, "View cart · 5 items · $0.00")
        XCTAssertEqual(filled.payAction, "Pay $0.00")

        order = order.addingPayment(Payment(type: .cash, amount: order.total), paymentId: "cash")
        let paid = POSPresentation(order: order, itemCount: 2)
        XCTAssertTrue(paid.canOpenCart)
        XCTAssertTrue(paid.actionsDisabled)
        XCTAssertEqual(paid.payAction, "Paid $0.00")
    }

    func testCartRowShowsUnitPriceSeparatelyFromMultiUnitTotal() {
        let line = CartLineItem(saleItemId: "coffee", name: "Coffee", price: Price(cents: 195), qty: 3)
        let model = POSOrderLineViewModel(id: "line", line: line, orderID: DocumentID(id: "order", locationId: "A"))
        XCTAssertEqual(model.unitPrice, "$1.95 each")
        XCTAssertEqual(model.quantity, "Quantity: 3")
        XCTAssertEqual(model.total, "$5.85")
    }
}
