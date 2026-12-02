import AppUI
import SwiftUI

struct POSGridViewModel {
    static let minimumCardWidth: CGFloat = 160
    static let imageHeight: CGFloat = 112
    let minimumWidth: CGFloat
    var columns: [GridItem] { [GridItem(.adaptive(minimum: minimumWidth), spacing: AppLayout.mediumGap, alignment: .top)] }

    init(scaledMinimumWidth: CGFloat = Self.minimumCardWidth) {
        minimumWidth = scaledMinimumWidth
    }
}

struct POSPresentation {
    let orderTitle: String
    let itemCount: String
    let cartAction: String
    let canOpenCart: Bool
    let actionsDisabled: Bool
    let total: String
    let payAction: String

    init(order: Order?, itemCount: Int) {
        orderTitle = "Order #\(order?.title ?? "...")"
        self.itemCount = "\(itemCount) \(itemCount == 1 ? "item" : "items")"
        let units = order?.cart.values.reduce(0) { $0 + $1.qty } ?? 0
        total = (order?.total ?? Price(cents: 0)).description
        canOpenCart = units > 0
        cartAction = canOpenCart ? "View cart · \(units) \(units == 1 ? "item" : "items") · \(total)" : "Cart is empty"
        actionsDisabled = !canOpenCart || order?.isPaid == true
        payAction = "\(order?.isPaid == true ? "Paid" : "Pay") \(total)"
    }
}

struct POSCheckoutLayout {
    let totalFont: Font
    init(sizeClass: UserInterfaceSizeClass?) {
        totalFont = sizeClass == .regular ? AppTypography.title : AppTypography.largeNumber
    }
}

struct POSOrderLineViewModel {
    let id: String
    let line: CartLineItem
    let orderID: DocumentID
    var shortage: String? = nil
    var canIncrease = false
    var canEdit = false
    var name: String { line.name }
    var unitPrice: String { "\(line.price.description) each" }
    var quantity: String { "Quantity: \(line.qty)" }
    var total: String { Price(cents: line.price.amount * line.qty).description }
}

struct POSStockPresentation {
    let quantity: Int64
    var availability: String { quantity > 0 ? "\(quantity) available" : "Out of stock (\(quantity) available)" }
    var opacity: Double { quantity > 0 ? 1 : AppLayout.disabledOpacity }
    var availabilityColor: Color { quantity > 0 ? AppColors.secondaryText : AppColors.critical }
}
