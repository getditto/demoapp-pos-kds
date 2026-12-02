package live.ditto.pos.core.data.orders

import com.ditto.kotlin.DittoStore
import com.ditto.kotlin.DittoTransaction
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.StatusLogDerivation
import live.ditto.pos.core.data.dittoJsonString
import live.ditto.pos.core.data.quoteDqlIdentifier

object CartCommands {
    data class Statement(val query: String, val arguments: Map<String, Any?>)

    suspend fun apply(change: CartChange, store: DittoStore) {
        val statements = statements(change)
        // Stock and cart edits must become visible together on this device.
        // https://docs.ditto.live/sdk/latest/crud/transactions
        store.transaction { transaction ->
            for (statement in statements) transaction.execute(statement.query, statement.arguments)
            DittoTransaction.Result.Commit()
        }
    }

    fun statements(change: CartChange): List<Statement> {
        val id = change.orderId
        val identity = mapOf("id" to id.id, "locationId" to id.locationId)
        return buildList {
            for ((key, line) in change.updatedLines.toSortedMap()) {
                val path = quoteDqlIdentifier(key)
                add(
                    Statement(
                        """
                    UPDATE ${Order.COLLECTION_NAME}
                    SET cart.$path = deserialize_json(:line)
                    WHERE _id.id = :id AND _id.locationId = :locationId
                        """.trimIndent(),
                        identity + ("line" to line.copy(image = null).dittoJsonString())
                    )
                )
                if (line.image != null) {
                    // Parent MAPs are required to type the nested ATTACHMENT leaf.
                    // https://docs.ditto.live/dql/types-and-definitions
                    add(
                        Statement(
                            """
                        UPDATE COLLECTION ${Order.COLLECTION_NAME} (
                            cart MAP(
                                $path MAP(
                                    image ATTACHMENT
                                )
                            )
                        )
                        SET cart.$path.image = :image
                        WHERE _id.id = :id AND _id.locationId = :locationId
                            """.trimIndent(),
                            identity + ("image" to line.image.token())
                        )
                    )
                }
            }
            if (change.removedLines.isNotEmpty()) {
                val paths = change.removedLines.sorted().joinToString(", ") { "cart.${quoteDqlIdentifier(it)}" }
                add(
                    Statement(
                        """
                    UPDATE ${Order.COLLECTION_NAME} UNSET $paths
                    WHERE _id.id = :id AND _id.locationId = :locationId
                        """.trimIndent(),
                        identity
                    )
                )
            }
            for ((itemId, delta) in change.stockDeltas.entries.sortedBy { it.key.id }) {
                if (delta == 0L) continue
                add(
                    Statement(
                        """
                    UPDATE ${SaleItem.COLLECTION_NAME} APPLY quantity INCREMENT BY :delta
                    WHERE _id.id = :id AND _id.locationId = :locationId
                        """.trimIndent(),
                        mapOf("id" to itemId.id, "locationId" to itemId.locationId, "delta" to delta)
                    )
                )
            }
            if (change.status != null) {
                val (timestamp, status) = StatusLogDerivation.entry(change.status)
                add(
                    Statement(
                        """
                    UPDATE ${Order.COLLECTION_NAME} SET status_log.${quoteDqlIdentifier(timestamp)} = :status
                    WHERE _id.id = :id AND _id.locationId = :locationId
                        """.trimIndent(),
                        identity + ("status" to status)
                    )
                )
            }
        }
    }
}
