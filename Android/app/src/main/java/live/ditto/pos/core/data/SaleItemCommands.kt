package live.ditto.pos.core.data

import com.ditto.kotlin.DittoAttachment
import com.ditto.kotlin.DittoStore
import com.ditto.kotlin.DittoTransaction
import live.ditto.pos.core.data.images.PhotoAttachments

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
        edit(SaleItemEdit(metadata), PhotoAttachments.Change.Keep, store)
    }

    suspend fun edit(edit: SaleItemEdit, image: PhotoAttachments.Change, store: DittoStore) {
        require(edit.quantity == null || edit.quantity >= 0) { "Quantity cannot be negative" }
        val metadata = edit.metadata
        val id = metadata.documentId
        val price = mapOf("amount" to metadata.price.amount, "currency" to metadata.price.currency.name.lowercase())
        val metadataQuery = """
            UPDATE ${SaleItem.COLLECTION_NAME} SET name = :name, price = :price
            WHERE _id.id = :id AND _id.locationId = :locationId
        """.trimIndent()
        val metadataArguments = mapOf("name" to metadata.name, "price" to price, "id" to id.id, "locationId" to id.locationId)
        if (edit.quantity == null && image == PhotoAttachments.Change.Keep) {
            store.execute(metadataQuery, metadataArguments)
            return
        }
        // Only an intentional quantity edit restarts stock; metadata and photos leave it alone.
        // https://docs.ditto.live/dql/types-and-definitions#counter-settable-counter
        store.transaction { transaction ->
            transaction.execute(metadataQuery, metadataArguments)
            when (image) {
                PhotoAttachments.Change.Keep -> Unit
                PhotoAttachments.Change.Remove -> transaction.execute(
                    """
                    UPDATE COLLECTION ${SaleItem.COLLECTION_NAME} (image ATTACHMENT) UNSET image
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """.trimIndent(),
                    mapOf("id" to id.id, "locationId" to id.locationId)
                )
                is PhotoAttachments.Change.Replace -> transaction.execute(
                    """
                    UPDATE COLLECTION ${SaleItem.COLLECTION_NAME} (image ATTACHMENT) SET image = :image
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """.trimIndent(),
                    mapOf("image" to image.attachment, "id" to id.id, "locationId" to id.locationId)
                )
            }
            if (edit.quantity != null) {
                transaction.execute(
                    """
                    UPDATE ${SaleItem.COLLECTION_NAME} APPLY quantity RESTART WITH :quantity
                    WHERE _id.id = :id AND _id.locationId = :locationId
                    """.trimIndent(),
                    mapOf("quantity" to edit.quantity, "id" to id.id, "locationId" to id.locationId)
                )
            }
            DittoTransaction.Result.Commit()
        }
    }

    suspend fun delete(id: DocumentID, store: DittoStore) {
        store.execute("DELETE FROM ${SaleItem.COLLECTION_NAME} WHERE _id.id = :id AND _id.locationId = :locationId", mapOf("id" to id.id, "locationId" to id.locationId))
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
