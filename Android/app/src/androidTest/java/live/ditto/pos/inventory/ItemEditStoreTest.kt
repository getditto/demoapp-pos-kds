package live.ditto.pos.inventory

import android.graphics.Color
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.PaymentType
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.data.SaleItemMetadata
import live.ditto.pos.core.data.TestDitto
import live.ditto.pos.core.data.decode
import live.ditto.pos.core.data.images.PhotoPreparation
import live.ditto.pos.core.data.images.PhotoTestImages
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.pos.CartSession
import live.ditto.pos.pos.POSViewModel
import live.ditto.pos.pos.PosUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemEditStoreTest {
    @Test
    fun metadataAndPhotoEditsKeepConcurrentStockAndFrozenReceiptsWhileExplicitQuantityRestarts() = runBlocking {
        TestDitto.withInstance {
            val catalog = catalog()
            val orders = repository()
            val id = DocumentID("coffee", "A")
            val foreign = id.copy(locationId = "B")
            val metadata = SaleItemMetadata(id, "Coffee", Price(195))
            catalog.create(SaleItemCreation(metadata, 2), PhotoPreparation.prepare(PhotoTestImages.png(Color.RED)))
            catalog.create(SaleItemCreation(SaleItemMetadata(foreign, "Other", Price(250)), 9))
            val original = item(id)
            val recorded = Order.new("A").addingCartLineItem(CartLineItem.from(original), "coffee")
            val paid = recorded.addingPayment(Payment(PaymentType.CASH, recorded.total), "cash")
            orders.upsert(paid)
            val frozen = read(paid.documentId)
            val model = ItemEditModel(original, { "A" }, catalog::edit, catalog::delete)
            model.update { it.copy(name = "Edited", price = "0") }
            catalog.increment(-4, id)
            assertTrue(model.submit())
            val metadataOnly = item(id)
            assertEquals(-2L, metadataOnly.quantity)
            assertEquals("Edited", metadataOnly.name)
            assertEquals(0L, metadataOnly.price.amount)
            assertEquals(original.image, metadataOnly.image)
            val photoModel = ItemEditModel(metadataOnly, { "A" }, catalog::edit, catalog::delete)
            val blue = PhotoPreparation.prepare(PhotoTestImages.png(Color.BLUE))
            photoModel.update { it.copy(photo = it.photo.select(blue)) }
            assertTrue(photoModel.submit())
            val replaced = item(id)
            assertEquals(-2L, replaced.quantity)
            assertNotNull(replaced.image)
            assertNotEquals(original.image, replaced.image)
            val replacementAndQuantity = ItemEditModel(replaced, { "A" }, catalog::edit, catalog::delete)
            val green = PhotoPreparation.prepare(PhotoTestImages.png(Color.GREEN))
            replacementAndQuantity.update { it.copy(quantity = "6", quantityWasEdited = true, photo = it.photo.select(green)) }
            assertTrue(replacementAndQuantity.submit())
            val combined = item(id)
            assertEquals(6L, combined.quantity)
            assertNotEquals(replaced.image, combined.image)
            val absolute = ItemEditModel(combined, { "A" }, catalog::edit, catalog::delete)
            absolute.update { it.copy(quantity = "0", quantityWasEdited = true, photo = it.photo.remove()) }
            catalog.increment(5, id)
            assertEquals("0", absolute.state.value.draft.quantity)
            assertTrue(absolute.canSave)
            assertTrue(ditto.store.observers.isEmpty())
            assertTrue(absolute.submit())
            val withoutPhoto = item(id)
            assertEquals(0L, withoutPhoto.quantity)
            assertNull(withoutPhoto.image)
            assertEquals(frozen, read(paid.documentId))
            assertEquals(9L, item(foreign).quantity)
            assertEquals("Other", item(foreign).name)
        }
    }

    @Test
    fun deletingItemsCleansUnpaidLinesOnPOSReentryWithoutReturningStockOrChangingPaidHistory() = runBlocking {
        TestDitto.withInstance {
            settings.setLocationId("A")
            val catalog = catalog(settings.locationIdFlow())
            val orders = repository(locationIds = settings.locationIdFlow())
            for ((name, location, quantity) in listOf(Triple("coffee", "A", 1L), Triple("tea", "A", 2L), Triple("coffee", "B", 9L))) {
                catalog.create(SaleItemCreation(SaleItemMetadata(DocumentID(name, location), name, Price(195)), quantity))
            }
            val coffee = item(DocumentID("coffee", "A"))
            val tea = item(DocumentID("tea", "A"))
            val cart = Order.new("A").addingCartLineItem(CartLineItem.from(coffee), "coffee").addingCartLineItem(CartLineItem.from(tea, 2), "tea")
            val recorded = Order.new("A").addingCartLineItem(CartLineItem.from(coffee), "coffee")
            val paid = recorded.addingPayment(Payment(PaymentType.CASH, recorded.total), "cash")
            orders.upsert(cart)
            orders.upsert(paid)
            val frozen = read(paid.documentId)
            settings.setSelectedCart(cart.documentId)
            val session = CartSession(settings, orders)
            val owner = object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
            val provider = ViewModelProvider.create(owner, viewModelFactory { initializer { POSViewModel(settings, orders, catalog, session) } })
            val pos = provider[POSViewModel::class]
            val states = Channel<PosUiState>(Channel.UNLIMITED)
            suspend fun await(predicate: (PosUiState) -> Boolean) = withTimeout(5000) { states.receiveAsFlow().first(predicate) }
            try {
                val editor = ItemEditModel(coffee, { "A" }, catalog::edit, catalog::delete)
                assertTrue(editor.deleteItem())
                assertTrue(ditto.store.observers.isEmpty())
                assertEquals(2, read(cart.documentId).cart.size)
                coroutineScope {
                    val collection = launch(Dispatchers.Main) { pos.uiState.collect { states.send(it) } }
                    try {
                        await { it.orderItems.map { line -> line.lineId } == listOf("tea") }
                        assertEquals(2L, item(tea.documentId).quantity)
                        assertEquals(9L, item(DocumentID("coffee", "B")).quantity)
                        assertEquals(frozen, read(paid.documentId))
                        val last = ItemEditModel(tea, { "A" }, catalog::edit, catalog::delete)
                        assertTrue(last.deleteItem())
                        await { !it.isLoading && it.orderItems.isEmpty() && it.saleItems.isEmpty() }
                        ditto.store.execute("SELECT * FROM sale_items_v2 WHERE _id.locationId = :locationId", mapOf("locationId" to "A")) { assertTrue(it.items.isEmpty()) }
                        assertEquals(frozen, read(paid.documentId))
                    } finally {
                        collection.cancelAndJoin()
                    }
                }
            } finally {
                withContext(Dispatchers.Main) { owner.viewModelStore.clear() }
                states.close()
            }
        }
    }

    private suspend fun TestDitto.item(id: DocumentID): SaleItem = ditto.store.execute(
        "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId",
        mapOf("id" to id.id, "locationId" to id.locationId)
    ) { it.decode<SaleItem>().single() }
}
