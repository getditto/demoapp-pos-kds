package live.ditto.pos.inventory

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.presentation.images.PhotoCropModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemCreationTest {
    @Test
    fun `draft validates exact USD and whole quantity before creating anything`() = runBlocking {
        val writes = mutableListOf<SaleItemCreation>()
        val model = ItemCreationModel("A", { "A" }) { payload, _ -> writes.add(payload) }
        model.update { it.copy(name = "  Free sample  ", price = "0", quantity = "12") }
        assertTrue(writes.isEmpty())
        assertEquals("Free sample", model.state.value.draft.payload?.metadata?.name)
        assertEquals(12L, model.state.value.draft.payload?.initialQuantity)
        model.update { it.withPriceInput("8.50") }
        for (invalid in listOf("-1", "+2", "1.234", "1.230", "1.2.3", "1e2", "NaN", " 2", "8.50\n")) {
            model.update { it.withPriceInput(invalid) }
            assertEquals(invalid, "8.50", model.state.value.draft.price)
            assertEquals(invalid, 850L, model.state.value.draft.payload?.metadata?.price?.amount)
        }
        for (incomplete in listOf("", ".", "92233720368547758.08", "999999999999999999999999")) {
            model.update { it.withPriceInput(incomplete) }
            assertFalse(incomplete, model.submit())
            assertNotNull(incomplete, model.state.value.draft.priceError)
        }
        model.update { it.withPriceInput("0.50") }
        for (invalid in listOf("-1", "1.5", "+2", "1e3", " 2")) {
            model.update { it.withQuantityInput(invalid) }
            assertEquals(invalid, "12", model.state.value.draft.quantity)
        }
        for (incomplete in listOf("", "9223372036854775808")) {
            model.update { it.withQuantityInput(incomplete) }
            assertNull(incomplete, model.state.value.draft.payload)
            assertNotNull(incomplete, model.state.value.draft.quantityError)
        }
        assertTrue(ItemPriceInput.acceptsInput("1,25", ','))
        assertFalse(ItemPriceInput.acceptsInput("1,234", ','))
        assertEquals(Long.MAX_VALUE, ItemPriceInput.cents("92233720368547758.07", '.'))
        assertEquals(125L, ItemPriceInput.cents("1,25", ','))
        for ((input, cents) in listOf("0.01" to 1L, "0.10" to 10L, "8.50" to 850L, ".50" to 50L, "8." to 800L, "8" to 800L, "8.5" to 850L, "21474836.48" to 2_147_483_648L)) {
            assertEquals(cents, ItemPriceInput.cents(input, '.'))
        }
        model.cancel()
        assertTrue(writes.isEmpty())
        assertFalse(model.submit())
    }

    @Test
    fun `submission uses captured location and only writes once while awaiting`() = runBlocking {
        var location = "A"
        val writes = mutableListOf<SaleItemCreation>()
        val wrongLocationModel = ItemCreationModel("A", { location }) { payload, _ -> writes.add(payload) }
        wrongLocationModel.update { it.copy(name = "Coffee", price = "1.95") }
        location = "B"
        assertFalse(wrongLocationModel.submit())
        assertTrue(writes.isEmpty())
        location = "A"
        val gate = CompletableDeferred<Unit>()
        val model = ItemCreationModel("A", { location }) { payload, _ ->
            writes.add(payload)
            gate.await()
        }
        model.update { it.copy(name = "Coffee", price = "1.95", quantity = "0") }
        val saving = launch(start = CoroutineStart.UNDISPATCHED) { assertTrue(model.submit()) }
        val duplicate = async(start = CoroutineStart.UNDISPATCHED) { model.submit() }
        model.cancel()
        assertFalse(model.state.value.isFinished)
        gate.complete(Unit)
        saving.join()
        assertFalse(duplicate.await())
        assertFalse(model.submit())
        assertEquals(1, writes.size)
        assertEquals(model.state.value.draft.id, writes.single().metadata.documentId)
        assertEquals("A", writes.single().metadata.documentId.locationId)
        assertEquals(0L, writes.single().initialQuantity)
    }

    @Test
    fun `crop gestures stay inside the image and match the export rectangle`() {
        var model = PhotoCropModel(400.0, 200.0).adjusted(panX = 50.0, viewport = 200.0)
        assertEquals(0.375, model.crop.centerX, 0.0001)
        assertEquals(live.ditto.pos.core.data.images.PhotoCropRectangle(50, 0, 200), model.crop.rectangle(400, 200))
        assertEquals(50.0, model.offsetX(200.0), 0.0001)
        model = model.adjusted(100_000.0, -100_000.0, 200.0, 2.0)
        assertEquals(live.ditto.pos.core.data.images.PhotoCropRectangle(0, 100, 100), model.crop.rectangle(400, 200))
        model = model.adjusted(viewport = 200.0, zoom = 0.001)
        assertEquals(1.0, model.crop.zoom, 0.0001)
        val crop = model.crop.rectangle(400, 200)
        assertTrue(crop.left >= 0)
        assertTrue(crop.left + crop.side <= 400)
        assertEquals(0, crop.top)
    }
}
