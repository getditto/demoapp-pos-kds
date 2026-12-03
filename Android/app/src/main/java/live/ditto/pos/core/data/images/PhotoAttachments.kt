package live.ditto.pos.core.data.images

import com.ditto.kotlin.DittoAttachment
import com.ditto.kotlin.DittoStore
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.SaleItem
import java.io.ByteArrayInputStream

object PhotoAttachments {
    sealed interface Change {
        data object Keep : Change
        data object Remove : Change
        data class Replace(val attachment: DittoAttachment) : Change
    }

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
                UPDATE COLLECTION ${SaleItem.COLLECTION_NAME} (image ATTACHMENT) SET image = :image
                WHERE _id.id = :id AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("image" to attachment, "id" to id.id, "locationId" to id.locationId)
        )
    }

    suspend fun remove(id: DocumentID, store: DittoStore) {
        store.execute(
            """
                UPDATE COLLECTION ${SaleItem.COLLECTION_NAME} (image ATTACHMENT) UNSET image
                WHERE _id.id = :id AND _id.locationId = :locationId
            """.trimIndent(),
            mapOf("id" to id.id, "locationId" to id.locationId)
        )
    }
}
