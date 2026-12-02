package live.ditto.pos.core.data

import android.graphics.Color
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ditto.kotlin.DittoTransaction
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
import live.ditto.pos.core.data.images.PhotoAttachments
import live.ditto.pos.core.data.images.PhotoPreparation
import live.ditto.pos.core.data.images.PhotoTestImages
import live.ditto.pos.core.data.orders.CartCommands
import live.ditto.pos.core.data.orders.CartReservations
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.pos.CartSession
import live.ditto.pos.pos.POSViewModel
import live.ditto.pos.pos.PosUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartReservationStoreTest {
    @Test
    fun cartCounterAndFrozenPhotoCommitAndRollbackTogetherAndPaymentDoesNotDeductAgain() = runBlocking {
        TestDitto.withInstance {
            val catalog = catalog()
            val orders = repository()
            val id = DocumentID("coffee", "A")
            val photo = PhotoPreparation.prepare(PhotoTestImages.png(Color.RED))
            catalog.create(SaleItemCreation(SaleItemMetadata(id, "Recorded", Price(100)), 2), photo)
            val foreign = id.copy(locationId = "B")
            catalog.create(SaleItemCreation(SaleItemMetadata(foreign, "Foreign", Price(200)), 7))
            var order = Order.new("A")
            orders.upsert(order)
            suspend fun readItem(itemId: DocumentID): SaleItem = ditto.store.execute(
                "SELECT * FROM COLLECTION sale_items_v2 (image ATTACHMENT) WHERE _id.id = :id AND _id.locationId = :locationId",
                mapOf("id" to itemId.id, "locationId" to itemId.locationId)
            ) { it.decode<SaleItem>().single() }
            val replacement = PhotoPreparation.prepare(PhotoTestImages.png(Color.BLUE))
            val replacementAttachment = PhotoAttachments.importPhoto(replacement.data, replacement.mimeType, ditto.store)
            val item = readItem(id)
            for (count in 1..2) {
                orders.apply(requireNotNull(CartReservations.adding(readItem(id), order)))
                order = read(order.documentId)
                assertEquals((2 - count).toLong(), readItem(id).quantity)
                assertEquals(1, order.cart.size)
                assertEquals(count, order.cart.values.single().qty)
                assertEquals(item.image, order.cart.values.single().image)
                if (count == 1) {
                    catalog.updateMetadata(SaleItemMetadata(id, "Updated", Price(250)))
                    PhotoAttachments.replace(replacementAttachment, id, ditto.store)
                }
            }
            assertEquals("Recorded", order.cart.values.single().name)
            assertEquals(100, order.cart.values.single().price.amount)
            val zero = readItem(id)
            assertTrue(CartReservations.canPay(order, listOf(zero)))
            assertNull(CartReservations.adding(zero, order))
            val decrease = requireNotNull(CartReservations.decreasing(order.cart.keys.single(), order, listOf(zero)))
            val statements = CartCommands.statements(decrease)
            ditto.store.transaction { transaction ->
                for (statement in statements) transaction.execute(statement.query, statement.arguments)
                DittoTransaction.Result.Rollback
            }
            assertEquals(order, read(order.documentId))
            assertEquals(0L, readItem(id).quantity)
            orders.apply(decrease)
            order = read(order.documentId)
            assertEquals(1L, readItem(id).quantity)
            assertEquals(1, order.cart.values.single().qty)
            val statusBeforeClear = order.statusLog
            orders.apply(requireNotNull(CartReservations.clearing(order)))
            order = read(order.documentId)
            val clearedStock = readItem(id)
            assertTrue(order.cart.isEmpty())
            assertEquals(statusBeforeClear, order.statusLog)
            assertEquals(2L, clearedStock.quantity)
            orders.apply(requireNotNull(CartReservations.adding(clearedStock, order)))
            order = read(order.documentId)
            assertEquals(PhotoAttachments.reference(replacementAttachment), order.cart.values.single().image)
            assertEquals("Updated", order.cart.values.single().name)
            assertEquals(250, order.cart.values.single().price.amount)
            orders.addPayment(Payment(PaymentType.CASH, order.total), "cash", order.documentId)
            val paid = read(order.documentId)
            assertTrue(paid.isPaid)
            assertEquals(1L, readItem(id).quantity)
            assertEquals(PhotoAttachments.reference(replacementAttachment), paid.cart.values.single().image)
            assertEquals(7L, readItem(foreign).quantity)
        }
    }

    @Test
    fun posReactsToStockAndDeletionAndResumesPresentSelectionWithoutRecreatingIt() = runBlocking {
        TestDitto.withInstance {
            settings.setLocationId("A")
            val orders = repository(locationIds = settings.locationIdFlow())
            val catalog = catalog(settings.locationIdFlow())
            var order = Order.new("A")
            for ((name, quantity) in listOf("missing" to 2L, "positive" to 4L, "zero" to 0L, "negative" to -1L)) {
                val id = DocumentID(name, "A")
                catalog.create(SaleItemCreation(SaleItemMetadata(id, name, Price(0)), maxOf(0, quantity)))
                if (quantity < 0) catalog.increment(quantity, id)
                order = order.copy(cart = order.cart + (name to CartLineItem(name, name, Price(0), 2)))
            }
            orders.upsert(order)
            settings.setSelectedCart(order.documentId)
            var creates = 0
            val session = CartSession(settings::selectedCart, settings::setSelectedCart) {
                creates++
                orders.upsert(it)
            }
            val owner = object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
            val provider = ViewModelProvider.create(owner, viewModelFactory { initializer { POSViewModel(settings, orders, catalog, session) } })
            val pos = provider[POSViewModel::class]
            val states = Channel<PosUiState>(Channel.UNLIMITED)
            suspend fun await(predicate: (PosUiState) -> Boolean): PosUiState = withTimeout(5000) { states.receiveAsFlow().first(predicate) }
            try {
                coroutineScope {
                    var collection = launch(Dispatchers.Main) { pos.uiState.collect { states.send(it) } }
                    try {
                        val initial = await { !it.isLoading && it.orderItems.size == 4 }
                        assertEquals(0, creates)
                        assertFalse(initial.canCheckout)
                        withContext(Dispatchers.Main) { pos.submitPayment() }
                        assertTrue(read(order.documentId).payments.isEmpty())
                        catalog.restart(0, DocumentID("negative", "A"))
                        await { it.canCheckout }
                        ditto.store.execute("DELETE FROM sale_items_v2 WHERE _id.id = :id AND _id.locationId = :locationId", mapOf("id" to "missing", "locationId" to "A"))
                        await { it.orderItems.size == 3 && !it.isBusy }
                        val preserved = read(order.documentId)
                        assertEquals(setOf("positive", "zero", "negative"), preserved.cart.keys)
                        val stock = catalog.observeLocationSaleItems("A").first()
                        assertEquals(mapOf("positive" to 4L, "zero" to 0L, "negative" to 0L), stock.associate { it.name to it.quantity })
                        collection.cancelAndJoin()
                        withTimeout(5000) { while (ditto.store.observers.isNotEmpty()) kotlinx.coroutines.yield() }
                        collection = launch(Dispatchers.Main) { pos.uiState.collect { states.send(it) } }
                        await { it.currentOrderId == order.documentId.id && it.orderItems.size == 3 && !it.isBusy }
                        assertEquals(0, creates)
                        withContext(Dispatchers.Main) { pos.submitPayment() }
                        await { it.currentOrderId.isNotEmpty() && it.currentOrderId != order.documentId.id && it.orderItems.isEmpty() }
                        assertEquals(1, creates)
                        val paid = read(order.documentId)
                        assertTrue(paid.isPaid)
                        assertEquals(preserved.cart, paid.cart)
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
}
