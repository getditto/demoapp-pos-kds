package live.ditto.pos.core.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import live.ditto.pos.core.data.images.PhotoEdit
import live.ditto.pos.core.data.images.PhotoReference

@Serializable
data class SaleItem(
    @SerialName("_id") val documentId: DocumentID,
    val name: String,
    val price: Price,
    val quantity: Long,
    val image: PhotoReference? = null
) {
    val metadata: SaleItemMetadata get() = SaleItemMetadata(documentId, name, price)

    companion object {
        const val COLLECTION_NAME = "sale_items_v2"
    }
}

data class SaleItemMetadata(
    val documentId: DocumentID,
    val name: String,
    val price: Price
)

data class SaleItemCreation(val metadata: SaleItemMetadata, val initialQuantity: Long)

data class SaleItemEdit(val metadata: SaleItemMetadata, val quantity: Long? = null, val photo: PhotoEdit = PhotoEdit.Keep)
