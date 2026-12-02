package live.ditto.pos.inventory

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.SaleItemEdit
import live.ditto.pos.core.data.images.PhotoEdit
import live.ditto.pos.core.data.images.PhotoReference
import live.ditto.pos.core.data.images.PreparedPhoto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ItemEditTest {
    private val id = DocumentID("coffee", "A")
    private fun item(quantity: Long = 2, image: PhotoReference? = null) = SaleItem(id, "Coffee", Price(195), quantity, image)

    @Test
    fun saveRequiresValidChangesAndDisablesAgainWhenMetadataIsReverted() = runBlocking {
        val writes = mutableListOf<SaleItemEdit>()
        val model = ItemEditModel(item(-2), { "A" }, { writes += it }, {})
        assertFalse(model.canSave)
        assertFalse(model.submit())
        model.update { it.copy(name = " ") }
        assertFalse(model.canSave)
        assertNotNull(model.state.value.presentation.nameError)
        model.update { it.copy(name = "Renamed") }
        assertTrue(model.canSave)
        assertNull(model.state.value.presentation.quantityError)
        model.update { it.copy(price = "-1") }
        assertFalse(model.canSave)
        assertNotNull(model.state.value.presentation.priceError)
        model.update { it.copy(price = "0") }
        assertTrue(model.canSave)
        model.update { it.copy(name = "Coffee", price = ItemPriceInput.text(Price(195))) }
        assertFalse(model.canSave)
        assertFalse(model.submit())
        assertTrue(writes.isEmpty())
    }

    @Test
    fun quantityInputRejectsSignsAndFractionsWhileAllowingReceivedNegativeStockToBeErased() = runBlocking {
        var creation = ItemFormDraft(id)
        for (text in listOf("-5", "+5", "1.5", " 2", "1e3", "\uFF15")) {
            creation = creation.withQuantityInput(text)
            assertEquals(text, "0", creation.quantity)
            assertFalse(creation.quantityWasEdited)
        }
        val writes = mutableListOf<SaleItemEdit>()
        val model = ItemEditModel(item(-123), { "A" }, { writes += it }, {})
        model.update { it.withQuantityInput("-124") }
        assertEquals("-123", model.state.value.draft.quantity)
        assertFalse(model.canSave)
        for (text in listOf("-13", "-", "", "9223372036854775808")) {
            model.update { it.withQuantityInput(text) }
            assertEquals(text, model.state.value.draft.quantity)
            assertFalse(model.canSave)
            assertNotNull(model.state.value.presentation.quantityError)
        }
        model.update { it.withQuantityInput("0") }
        assertTrue(model.canSave)
        assertTrue(model.submit())
        assertEquals(0L, writes.single().quantity)
        assertFalse(model.canSave)
    }

    @Test
    fun retypingTheOpeningQuantityIsAnIntentionalRestart() = runBlocking {
        val writes = mutableListOf<SaleItemEdit>()
        val model = ItemEditModel(item(), { "A" }, { writes += it }, {})
        model.update { it.withQuantityInput("2") }
        assertTrue(model.canSave)
        assertTrue(model.submit())
        assertEquals(2L, writes.single().quantity)
    }

    @Test
    fun metadataOnlySaveOmitsUntouchedPositiveAndNegativeQuantities() = runBlocking {
        for (quantity in listOf(2L, -2L)) {
            val writes = mutableListOf<SaleItemEdit>()
            val model = ItemEditModel(item(quantity), { "A" }, { writes += it }, { fail("Unexpected delete") })
            model.update { it.copy(name = "  Free sample  ", price = "0") }
            assertFalse(model.state.value.draft.quantityWasEdited)
            assertTrue(writes.isEmpty())
            assertTrue(model.submit())
            assertEquals(1, writes.size)
            assertEquals(id, writes[0].metadata.documentId)
            assertEquals("Free sample", writes[0].metadata.name)
            assertEquals(0, writes[0].metadata.price.amount)
            assertNull(writes[0].quantity)
            assertNull(model.state.value.presentation.quantityError)
            assertEquals(PhotoEdit.Keep, writes[0].photo)
        }
    }

    @Test
    fun explicitQuantityAndIdentityValidateBeforeAnyWrite() = runBlocking {
        var location = "A"
        val writes = mutableListOf<SaleItemEdit>()
        val model = ItemEditModel(item(-2), { location }, { writes += it }, {})
        for (value in listOf("-2", "", "-1", "1.5", "9223372036854775808")) {
            model.update { it.copy(quantity = value, quantityWasEdited = true) }
            assertFalse(value, model.submit())
            assertNotNull(model.state.value.presentation.quantityError)
        }
        model.update { it.copy(quantity = "0", name = " ") }
        assertFalse(model.submit())
        assertNotNull(model.state.value.presentation.nameError)
        model.update { it.copy(name = "Coffee", price = "-1") }
        assertFalse(model.submit())
        assertNotNull(model.state.value.presentation.priceError)
        model.update { it.copy(price = "0") }
        location = "B"
        assertFalse(model.submit())
        assertFalse(model.deleteItem())
        location = "A"
        val original = model.state.value.draft
        model.update { it.copy(id = id.copy(locationId = "B"), name = "Moved") }
        assertFalse(model.submit())
        assertTrue(writes.isEmpty())
        model.update { original }
        assertTrue(model.submit())
        assertEquals(0L, writes.single().quantity)
        assertEquals(id, writes.single().metadata.documentId)
    }

    @Test
    fun photoReplaceRemoveAndCancelStayLocalUntilSave() = runBlocking {
        val reference = PhotoReference("original", 42uL, emptyMap())
        val prepared = PreparedPhoto(byteArrayOf(1, 2, 3), 1)
        val writes = mutableListOf<SaleItemEdit>()
        fun model() = ItemEditModel(item(image = reference), { "A" }, { writes += it }, {})
        val canceled = model()
        assertEquals(reference, canceled.state.value.draft.photo.reference)
        canceled.update { it.copy(photo = it.photo.select(prepared)) }
        assertNull(canceled.state.value.draft.photo.reference)
        canceled.cancel()
        assertFalse(canceled.submit())
        assertTrue(writes.isEmpty())
        val replacement = model()
        replacement.update { it.copy(photo = it.photo.select(prepared)) }
        assertTrue(replacement.submit())
        assertArrayEquals(prepared.data, (writes[0].photo as PhotoEdit.Replace).photo.data)
        assertNull(writes[0].quantity)
        val removal = model()
        removal.update { it.copy(photo = it.photo.remove()) }
        assertFalse(removal.state.value.draft.photo.hasPhoto)
        assertTrue(removal.submit())
        assertEquals(PhotoEdit.Remove, writes[1].photo)
        val withoutPhoto = ItemEditModel(item(), { "A" }, { writes += it }, {})
        withoutPhoto.update { it.copy(photo = it.photo.select(prepared)) }
        assertTrue(withoutPhoto.canSave)
        withoutPhoto.update { it.copy(photo = it.photo.remove()) }
        assertFalse(withoutPhoto.canSave)
        assertFalse(withoutPhoto.submit())
        assertEquals(2, writes.size)
    }

    @Test
    fun saveAndDeleteShareOneGuardAndFailureRetainsTheDraft() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var failWrite = true
        var saves = 0
        var deletes = 0
        val model = ItemEditModel(item(), { "A" }, {
            if (failWrite) error("Injected write failure")
            saves++
            started.complete(Unit)
            gate.await()
        }, { deletes++ })
        try {
            model.update { it.copy(name = "Draft retained") }
            try {
                model.submit()
                fail("Failure was swallowed")
            } catch (_: IllegalStateException) { }
            assertEquals("Draft retained", model.state.value.draft.name)
            assertFalse(model.state.value.isSubmitting)
            assertFalse(model.state.value.isFinished)
            failWrite = false
            val saving = scope.async { model.submit() }
            withTimeout(5000) { started.await() }
            assertFalse(model.canSave)
            val duplicate = scope.async { model.submit() }
            val deleting = scope.async { model.deleteItem() }
            model.cancel()
            assertFalse(model.state.value.isFinished)
            gate.complete(Unit)
            assertTrue(saving.await())
            assertFalse(duplicate.await())
            assertFalse(deleting.await())
            assertEquals(1, saves)
            assertEquals(0, deletes)
        } finally {
            gate.complete(Unit)
            scope.cancel()
        }
    }
}
