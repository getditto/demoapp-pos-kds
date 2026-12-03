package live.ditto.pos.inventory

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.ui.BrandTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ItemCreationPresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun typingAndKeyboardDoneKeepTheDraftLocalUntilCreate() {
        val writes = mutableListOf<SaleItemCreation>()
        val model = ItemCreationModel("A", { "A" }) { payload, _ -> writes.add(payload) }
        var finished = false
        compose.setContent { BrandTheme { ItemCreationScreen(model, { finished = true }) } }
        compose.onNodeWithContentDescription("Item name").performTextReplacement("  Iced tea  ")
        compose.onNodeWithContentDescription("Price (USD)").performTextReplacement("2.50")
        compose.onNodeWithContentDescription("Initial quantity").performTextReplacement("12")
        compose.onNodeWithContentDescription("Initial quantity").performImeAction()
        compose.runOnIdle {
            assertTrue(writes.isEmpty())
            assertEquals("12", model.state.value.draft.quantity)
        }
        compose.onNodeWithText("CREATE ITEM").performClick()
        compose.waitUntil { finished }
        compose.runOnIdle {
            assertEquals(1, writes.size)
            assertEquals("Iced tea", writes.single().metadata.name)
            assertEquals(250L, writes.single().metadata.price.amount)
            assertEquals(12L, writes.single().initialQuantity)
            assertEquals("A", writes.single().metadata.documentId.locationId)
        }
    }

    @Test
    fun nativeNumericFieldsRejectInvalidReplacementsWithoutWriting() {
        val writes = mutableListOf<SaleItemCreation>()
        val model = ItemCreationModel("A", { "A" }) { payload, _ -> writes.add(payload) }
        model.update { it.copy(name = "Coffee").withPriceInput("2.50").withQuantityInput("12") }
        compose.setContent { BrandTheme { ItemCreationScreen(model, {}) } }
        for (invalid in listOf("-2.50", "2.500", "2.5.0", "letters")) {
            compose.onNodeWithContentDescription("Price (USD)").performTextReplacement(invalid)
            compose.onNodeWithContentDescription("Price (USD)").assertTextEquals("2.50")
        }
        for (invalid in listOf("-1", "1.5", "letters")) {
            compose.onNodeWithContentDescription("Initial quantity").performTextReplacement(invalid)
            compose.onNodeWithContentDescription("Initial quantity").assertTextEquals("12")
        }
        compose.onNodeWithContentDescription("Initial quantity").performTextReplacement("")
        compose.onNodeWithContentDescription("Initial quantity").assertTextEquals("")
        compose.onNodeWithContentDescription("Initial quantity").performTextReplacement("12")
        compose.runOnIdle {
            assertEquals("2.50", model.state.value.draft.price)
            assertEquals("12", model.state.value.draft.quantity)
            assertTrue(writes.isEmpty())
        }
    }
}
