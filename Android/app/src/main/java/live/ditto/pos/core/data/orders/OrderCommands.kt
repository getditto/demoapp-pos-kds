package live.ditto.pos.core.data.orders

import com.ditto.kotlin.DittoStore
import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.OrderStatus
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.StatusLogDerivation
import live.ditto.pos.core.data.dittoJsonString
import live.ditto.pos.core.data.quoteDqlIdentifier
import kotlin.time.Clock
import kotlin.time.Instant

object OrderCommands {
    suspend fun upsert(order: Order, store: DittoStore) {
        store.execute(
            """
            INSERT INTO ${photoCollection(order.cart)}
            DOCUMENTS (deserialize_json(:json))
            ON ID CONFLICT DO UPDATE_LOCAL_DIFF
            """.trimIndent(),
            mapOf("json" to order.dittoJsonString())
        )
    }

    private fun photoCollection(lines: Map<String, CartLineItem>): String {
        val photos = lines.mapNotNull { (lineId, line) ->
            if (line.image == null) null else "${quoteDqlIdentifier(lineId)} MAP(image ATTACHMENT)"
        }
        if (photos.isEmpty()) return Order.COLLECTION_NAME
        // Even with strict mode off, DQL needs parent MAPs to declare a nested ATTACHMENT.
        // https://docs.ditto.live/dql/types-and-definitions
        return """
            COLLECTION ${Order.COLLECTION_NAME} (
                cart MAP(
                    ${photos.joinToString(",\n                    ")}
                )
            )
        """.trimIndent()
    }

    suspend fun addPayment(payment: Payment, paymentId: String, id: DocumentID, store: DittoStore) {
        store.execute(
            """
            UPDATE ${Order.COLLECTION_NAME}
            SET payments.${quoteDqlIdentifier(paymentId)} = deserialize_json(:payment)
            WHERE _id.id = :id
                AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("payment" to payment.dittoJsonString(), "id" to id.id, "locationId" to id.locationId)
        )
    }

    suspend fun clearCart(order: Order, store: DittoStore) {
        if (order.cart.isEmpty()) return
        // Map entries need explicit removal; omitting them in an upsert retains them.
        // https://docs.ditto.live/dql/update
        store.execute(
            "UPDATE ${Order.COLLECTION_NAME} UNSET ${order.cartPathsForUnset()} WHERE _id.id = :id AND _id.locationId = :locationId",
            mapOf("id" to order.documentId.id, "locationId" to order.documentId.locationId)
        )
    }

    suspend fun updateStatus(status: OrderStatus, id: DocumentID, store: DittoStore, at: Instant = Clock.System.now()) {
        val (timestamp, value) = StatusLogDerivation.entry(status, at)
        store.execute(
            """
            UPDATE ${Order.COLLECTION_NAME}
            SET status_log.${quoteDqlIdentifier(timestamp)} = :status
            WHERE _id.id = :id
                AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("status" to value, "id" to id.id, "locationId" to id.locationId)
        )
    }
}
