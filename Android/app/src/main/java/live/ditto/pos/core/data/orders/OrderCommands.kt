package live.ditto.pos.core.data.orders

import com.ditto.kotlin.DittoStore
import com.ditto.kotlin.DittoTransaction
import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.OrderStatus
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.SaleItem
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

    suspend fun apply(change: CartChange, store: DittoStore) {
        val id = change.orderId
        val assignments = mutableListOf<String>()
        val arguments = mutableMapOf<String, Any>("id" to id.id, "locationId" to id.locationId)
        change.updatedLines.entries.forEachIndexed { index, (lineId, line) ->
            val parameter = "line$index"
            assignments += "cart.${quoteDqlIdentifier(lineId)} = deserialize_json(:$parameter)"
            arguments[parameter] = line.dittoJsonString()
        }
        change.status?.let { status ->
            val (timestamp, value) = StatusLogDerivation.entry(status)
            assignments += "status_log.${quoteDqlIdentifier(timestamp)} = :status"
            arguments["status"] = value
        }
        val removedPaths = change.removedLines.joinToString(", ") { "cart.${quoteDqlIdentifier(it)}" }
        if (assignments.isEmpty() && removedPaths.isEmpty()) return
        val setClause = if (assignments.isEmpty()) "" else "SET ${assignments.joinToString(",\n    ")}"
        val unsetClause = if (removedPaths.isEmpty()) "" else "UNSET $removedPaths"
        val orderQuery = """
            UPDATE ${photoCollection(change.updatedLines)}
            $setClause
            $unsetClause
            WHERE _id.id = :id AND _id.locationId = :locationId
        """.trimIndent()
        val stockDeltas = change.stockDeltas.filterValues { it != 0L }
        if (stockDeltas.isEmpty()) {
            store.execute(orderQuery, arguments)
            return
        }
        // Stock and cart edits must become visible together on this device.
        // https://docs.ditto.live/sdk/latest/crud/transactions
        store.transaction { transaction ->
            transaction.execute(orderQuery, arguments)
            for ((itemId, delta) in stockDeltas) {
                transaction.execute(
                    """
                    UPDATE ${SaleItem.COLLECTION_NAME}
                    APPLY quantity INCREMENT BY :delta
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """.trimIndent(),
                    mapOf("delta" to delta, "id" to itemId.id, "locationId" to itemId.locationId)
                )
            }
            DittoTransaction.Result.Commit()
        }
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
}
