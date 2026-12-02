package live.ditto.pos.inventory

import android.graphics.Color
import kotlinx.coroutines.runBlocking
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.TestDitto
import live.ditto.pos.core.data.decodeOrSkip
import live.ditto.pos.core.data.images.PhotoPreparation
import live.ditto.pos.core.data.images.PhotoTestImages
import live.ditto.pos.core.presentation.images.ItemPhotoDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemCreationStoreTest {
    @Test
    fun createPersistsOptionalPhotoAndInitialStockTogetherAtTheFormLocation() = runBlocking {
        TestDitto.withInstance {
            val repository = catalog()
            for (withPhoto in listOf(false, true)) {
                val model = ItemCreationModel("A", { "A" }, repository::create)
                model.update { it.copy(name = if (withPhoto) "Photo item" else "No photo item", price = if (withPhoto) "0" else "30000000.01", quantity = "12", photo = ItemPhotoDraft(selected = if (withPhoto) PhotoPreparation.prepare(PhotoTestImages.png(Color.RED)) else null)) }
                val id = model.state.value.draft.id
                val query = "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId"
                val args = mapOf("id" to id.id, "locationId" to id.locationId)
                assertTrue(ditto.store.execute(query, args) { it.decodeOrSkip<SaleItem>() }.isEmpty())
                assertTrue(model.submit())
                val item = ditto.store.execute(query, args) { it.decodeOrSkip<SaleItem>().single() }
                assertEquals(id, item.documentId)
                assertEquals(12L, item.quantity)
                assertEquals(if (withPhoto) 0L else 3_000_000_001L, item.price.amount)
                assertEquals(withPhoto, item.image != null)
                repository.increment(-2, id)
                val updated = ditto.store.execute(query, args) { it.decodeOrSkip<SaleItem>().single() }
                assertEquals(10L, updated.quantity)
                assertEquals(item.image, updated.image)
            }
        }
    }
}
