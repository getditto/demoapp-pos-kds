package live.ditto.pos.pos.presentation.uimodel

import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Price

data class OrderItemUiModel(
    val name: String,
    val price: String,
    val rawPrice: Double = 0.0,
    val line: CartLineItem? = null,
    val orderId: DocumentID? = null
) {
    val quantityLabel: String get() = "Quantity: ${line?.qty ?: 1}"
    val unitPriceLabel: String get() = "$price each"
    val total: String get() = line?.let { Price(it.price.amount * it.qty).formatted() } ?: price

    companion object {
        fun from(line: CartLineItem, orderId: DocumentID? = null): OrderItemUiModel = OrderItemUiModel(
            name = line.name,
            price = line.price.formatted(),
            rawPrice = line.price.dollars,
            line = line,
            orderId = orderId
        )
    }
}
