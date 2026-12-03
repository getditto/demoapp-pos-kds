package live.ditto.pos.core.data.orders

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DittoInstantSerializer
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.OrderStatus
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.StatusLogDerivation
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

@Serializable
data class Order(
    @SerialName("_id") val documentId: DocumentID,
    val cart: Map<String, CartLineItem> = emptyMap(),
    val payments: Map<String, Payment> = emptyMap(),
    @SerialName("status_log") val statusLog: Map<String, String> = emptyMap(),
    @Serializable(with = DittoInstantSerializer::class)
    val createdAt: Instant
) {
    // Order number shown on POS and KDS. Uppercase, so orders created on
    // Android (lowercase UUIDs) and iOS look the same on every device.
    val title: String get() = documentId.id.take(8).uppercase()

    val status: OrderStatus get() = StatusLogDerivation.currentStatus(statusLog)
    val isPaid: Boolean get() = status == OrderStatus.CANCELED || payments.isNotEmpty()

    val sortedLineItems: List<CartLineItem>
        get() = cart.values.sortedBy { it.createdAt }

    val totalCents: Long get() = sortedLineItems.sumOf { it.price.amount * it.qty }
    val total: Price get() = Price(totalCents)

    /** name → quantity, used by KDS summary view. */
    val summary: Map<String, Long>
        get() = sortedLineItems.groupingBy { it.name }.fold(0L) { acc, line -> acc + line.qty }

    fun addingCartLineItem(lineItem: CartLineItem, lineItemId: String): Order {
        val (timestamp, statusValue) = StatusLogDerivation.entry(OrderStatus.IN_PROCESS)
        return copy(
            cart = cart + (lineItemId to (cart[lineItemId]?.copy(qty = lineItem.qty) ?: lineItem)),
            statusLog = statusLog + (timestamp to statusValue)
        )
    }

    fun addingPayment(payment: Payment, paymentId: String): Order =
        copy(payments = payments + (paymentId to payment))

    fun appendingStatus(newStatus: OrderStatus, at: Instant = Clock.System.now()): Order {
        val (timestamp, statusValue) = StatusLogDerivation.entry(newStatus, at = at)
        return copy(statusLog = statusLog + (timestamp to statusValue))
    }

    companion object {
        const val COLLECTION_NAME = "pos_orders_v2"

        fun new(
            locationId: String,
            createdAt: Instant = Clock.System.now(),
            status: OrderStatus = OrderStatus.OPEN
        ): Order {
            val (timestamp, statusValue) = StatusLogDerivation.entry(status, at = createdAt)
            return Order(
                documentId = DocumentID(id = UUID.randomUUID().toString(), locationId = locationId),
                cart = emptyMap(),
                payments = emptyMap(),
                statusLog = mapOf(timestamp to statusValue),
                createdAt = createdAt
            )
        }
    }
}
