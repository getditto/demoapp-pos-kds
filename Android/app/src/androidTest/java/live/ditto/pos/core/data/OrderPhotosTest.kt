package live.ditto.pos.core.data

import android.graphics.Color
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import live.ditto.pos.core.data.images.PhotoAttachments
import live.ditto.pos.core.data.images.PhotoTestImages
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.core.presentation.images.PhotoLoader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderPhotosTest {
    @Test
    fun paymentAndStatusPatchesPreserveOtherMapsPhotosAndLocation() = runBlocking {
        TestDitto.withInstance {
            val data = PhotoTestImages.stockPhoto
            PhotoAttachments.importPhoto(data, "image/png", ditto.store).use { attachment ->
                val fixture = TestDitto.fixture()
                val line = fixture.cart.values.first().copy(image = PhotoAttachments.reference(attachment))
                val order = fixture.copy(cart = mapOf("line`photo" to line, "another-photo" to line, "no-photo" to line.copy(image = null)))
                val other = order.copy(documentId = order.documentId.copy(locationId = "B"))
                val orders = repository()
                orders.upsert(order)
                orders.upsert(other)
                val catalog = catalog()
                val saleId = DocumentID(line.saleItemId, order.documentId.locationId)
                catalog.create(SaleItemCreation(SaleItemMetadata(saleId, line.name, line.price), 1))
                PhotoAttachments.replace(attachment, saleId, ditto.store)
                val payment = Payment(PaymentType.CASH, order.total, createdAt = order.createdAt)
                val date = order.createdAt + kotlin.time.Duration.parse("100s")
                orders.addPayment(payment, "payment`new", order.documentId)
                live.ditto.pos.core.data.orders.OrderCommands.updateStatus(OrderStatus.PROCESSED, order.documentId, ditto.store, date)
                val paid = read(order.documentId)
                assertEquals(order.addingPayment(payment, "payment`new").appendingStatus(OrderStatus.PROCESSED, date), paid)
                assertEquals(other, read(other.documentId))
                ditto.store.execute("DELETE FROM sale_items_v2 WHERE _id.id = :id AND _id.locationId = :locationId", mapOf("id" to saleId.id, "locationId" to saleId.locationId))
                assertEquals(paid, read(order.documentId))
                // Historical lines render from their own references without originalAttachment catalog document.
                kotlinx.coroutines.coroutineScope {
                    val loader = PhotoLoader.from(ditto.store, this)
                    try {
                        loader.update(paid.cart["line`photo"]?.image, paid.documentId)?.join()
                        withTimeout(5_000) { loader.image.first { it != null } }
                        assertArrayEquals(data, attachment.getData())
                    } finally {
                        loader.stop()
                    }
                }
            }
        }
    }

    @Test
    fun captureDoesNotRequireFileAndLaterAvailabilityLoadsTheFrozenReference() = runBlocking {
        TestDitto.withInstance {
            val data = PhotoTestImages.png(Color.RED, width = 31, height = 31)
            PhotoAttachments.importPhoto(data, "image/png", ditto.store).use { attachment ->
                val reference = PhotoAttachments.reference(attachment)
                TestDitto.withInstance {
                    val line = CartLineItem(saleItemId = "coffee", name = "Coffee", price = Price(199), image = reference)
                    val order = Order.new("A").addingCartLineItem(line, "line")
                    repository().upsert(order)
                    val received = read(order.documentId)
                    assertEquals(reference, received.cart["line"]?.image)
                    assertFalse(order.dittoJsonString().contains("imageName"))
                    assertTrue(ditto.store.attachmentFetchers.isEmpty())
                    kotlinx.coroutines.coroutineScope {
                        val loader = PhotoLoader.from(ditto.store, this)
                        try {
                            loader.update(received.cart["line"]?.image, received.documentId)
                            withTimeout(5_000) { while (ditto.store.attachmentFetchers.isEmpty()) kotlinx.coroutines.yield() }
                            assertNull(loader.image.value)
                            PhotoAttachments.importPhoto(data, "image/png", ditto.store).use { local ->
                                assertEquals(reference.id, local.id)
                                withTimeout(5_000) { loader.image.first { it != null } }
                            }
                            assertEquals(received, read(order.documentId))
                        } finally {
                            loader.stop()
                        }
                    }
                }
            }
        }
    }
}
