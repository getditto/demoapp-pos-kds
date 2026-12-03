package live.ditto.pos.inventory

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.data.SaleItemMetadata
import live.ditto.pos.core.data.TestDitto
import live.ditto.pos.core.data.decode
import live.ditto.ui.AppLayout
import live.ditto.ui.BrandTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ItemEditPresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun nativeEditEntryAndKeyboardDoneKeepChangesLocalUntilSave() = runBlocking {
        TestDitto.withInstance {
            settings.setLocationId("A")
            val catalog = catalog(settings.locationIdFlow())
            val id = DocumentID("coffee", "A")
            catalog.create(SaleItemCreation(SaleItemMetadata(id, "Coffee", Price(195)), 2))
            val owner = object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
            val model = withContext(Dispatchers.Main) {
                ViewModelProvider.create(owner, viewModelFactory { initializer { InventoryViewModel(settings, catalog) } })[InventoryViewModel::class]
            }
            try {
                compose.setContent { BrandTheme { InventoryScreen(viewModel = model, locationName = "A") } }
                compose.waitUntil(5000) { model.inventory.state.value.items.size == 1 }
                val width = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.screenWidthDp
                if (width >= AppLayout.EXPANDED_BREAKPOINT_DP) {
                    compose.onNodeWithText("EDIT").performClick()
                } else {
                    compose.onNodeWithContentDescription("More actions for Coffee").performClick()
                    compose.onNodeWithText("Edit item").performClick()
                }
                compose.waitUntil(5000) { model.editing.value != null }
                compose.onNodeWithText("SAVE CHANGES").assertIsNotEnabled()
                compose.onNodeWithContentDescription("Price (USD)").performTextReplacement("letters")
                compose.onNodeWithContentDescription("Price (USD)").assertTextEquals("1.95")
                compose.onNodeWithContentDescription("Quantity").performTextReplacement("-1")
                compose.onNodeWithContentDescription("Quantity").assertTextEquals("2")
                compose.onNodeWithText("SAVE CHANGES").assertIsNotEnabled()
                compose.runOnIdle { assertEquals(false, model.editing.value?.state?.value?.draft?.quantityWasEdited) }
                compose.onNodeWithContentDescription("Item name").performTextReplacement(" ")
                compose.onNodeWithText("SAVE CHANGES").assertIsNotEnabled()
                compose.onNodeWithText("Enter an item name.").assertExists()
                compose.onNodeWithContentDescription("Item name").performTextReplacement("Edited")
                compose.onNodeWithText("SAVE CHANGES").assertIsEnabled()
                compose.onNodeWithContentDescription("Price (USD)").performTextReplacement("0")
                compose.onNodeWithContentDescription("Quantity").performTextReplacement("0")
                compose.onNodeWithContentDescription("Quantity").performImeAction()
                suspend fun readItem(): SaleItem = ditto.store.execute(
                    "SELECT * FROM sale_items_v2 WHERE _id.id = :id AND _id.locationId = :locationId",
                    mapOf("id" to id.id, "locationId" to id.locationId)
                ) { it.decode<SaleItem>().single() }
                val draftOnly = readItem()
                assertEquals("Coffee", draftOnly.name)
                assertEquals(2L, draftOnly.quantity)
                compose.onNodeWithText("SAVE CHANGES").performClick()
                compose.waitUntil(5000) { model.editing.value == null && model.inventory.state.value.items.singleOrNull()?.name == "Edited" }
                val saved = readItem()
                assertEquals("Edited", saved.name)
                assertEquals(0L, saved.price.amount)
                assertEquals(0L, saved.quantity)
            } finally {
                withContext(Dispatchers.Main) {
                    model.inventory.setVisible(false)
                    owner.viewModelStore.clear()
                }
            }
        }
    }
}
