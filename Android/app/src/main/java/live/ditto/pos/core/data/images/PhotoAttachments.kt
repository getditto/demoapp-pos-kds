package live.ditto.pos.core.data.images

import com.ditto.kotlin.DittoAttachment
import com.ditto.kotlin.DittoStore
import com.ditto.kotlin.DittoTransaction
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.orders.dqlIdentifier
import java.io.ByteArrayInputStream

object PhotoAttachments {
    suspend fun importPhoto(data: ByteArray, mimeType: String, store: DittoStore): DittoAttachment =
        ByteArrayInputStream(data).use { store.newAttachment(it, mapOf("mime_type" to mimeType)) }

    fun reference(attachment: DittoAttachment): PhotoReference = PhotoReference(
        attachment.id,
        attachment.len,
        attachment.metadata.entries.associate { it.key.string to it.value.string }
    )

    // https://docs.ditto.live/sdk/latest/crud/working-with-attachments
    suspend fun replace(attachment: DittoAttachment, id: DocumentID, store: DittoStore) {
        store.execute(
            """
                UPDATE COLLECTION sale_items (image ATTACHMENT) SET image = :image
                WHERE _id.id = :id AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("image" to attachment, "id" to id.id, "locationId" to id.locationId)
        )
    }

    suspend fun remove(id: DocumentID, store: DittoStore) {
        store.execute(
            """
                UPDATE COLLECTION sale_items (image ATTACHMENT) UNSET image
                WHERE _id.id = :id AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("id" to id.id, "locationId" to id.locationId)
        )
    }

    suspend fun copy(reference: PhotoReference, orderId: DocumentID, lineItemId: String, transaction: DittoTransaction) {
        val line = dqlIdentifier(lineItemId)
        // Even with strict mode off, DQL needs parent MAPs to declare a nested ATTACHMENT.
        // https://docs.ditto.live/dql/types-and-definitions
        transaction.execute(
            """
                UPDATE COLLECTION pos_orders (
                    cart MAP(
                        $line MAP(
                            image ATTACHMENT
                        )
                    )
                )
                SET cart.$line.image = :image
                WHERE _id.id = :id
                    AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("image" to reference.token(), "id" to orderId.id, "locationId" to orderId.locationId)
        )
    }
}
