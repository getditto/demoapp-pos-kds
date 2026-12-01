package live.ditto.pos.core.data

import com.ditto.kotlin.DittoAttachment
import com.ditto.kotlin.DittoStore

object SaleItemCommands {
    // Stock deltas from different peers must compose.
    // https://docs.ditto.live/dql/types-and-definitions#counter-settable-counter
    const val CREATION_COLLECTION = "COLLECTION ${SaleItem.COLLECTION_NAME} (quantity COUNTER, image ATTACHMENT)"

    suspend fun create(payload: SaleItemCreation, store: DittoStore, image: DittoAttachment? = null) {
        require(payload.initialQuantity >= 0) { "Initial quantity cannot be negative" }
        val metadata = payload.metadata
        val document = mutableMapOf<String, Any>(
            "_id" to mapOf("id" to metadata.documentId.id, "locationId" to metadata.documentId.locationId),
            "name" to metadata.name,
            "price" to mapOf("amount" to metadata.price.amount, "currency" to metadata.price.currency.name.lowercase()),
            "quantity" to payload.initialQuantity
        )
        if (image != null) document["image"] = image
        store.execute(
            "INSERT INTO $CREATION_COLLECTION DOCUMENTS (:item)",
            mapOf("item" to document)
        )
    }

    suspend fun updateMetadata(metadata: SaleItemMetadata, store: DittoStore) {
        store.execute(
            """
                UPDATE ${SaleItem.COLLECTION_NAME} SET name = :name, price = deserialize_json(:price)
                WHERE _id.id = :id AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf(
                "name" to metadata.name,
                "price" to metadata.price.dittoJsonString(),
                "id" to metadata.documentId.id,
                "locationId" to metadata.documentId.locationId
            )
        )
    }

    suspend fun increment(delta: Long, id: DocumentID, store: DittoStore) {
        counter("INCREMENT BY", delta, id, store)
    }

    suspend fun restart(quantity: Long, id: DocumentID, store: DittoStore) {
        require(quantity >= 0) { "Quantity cannot be negative" }
        counter("RESTART WITH", quantity, id, store)
    }

    private suspend fun counter(operation: String, value: Long, id: DocumentID, store: DittoStore) {
        store.execute(
            """
                UPDATE ${SaleItem.COLLECTION_NAME} APPLY quantity $operation :value
                WHERE _id.id = :id AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("value" to value, "id" to id.id, "locationId" to id.locationId)
        )
    }
}
