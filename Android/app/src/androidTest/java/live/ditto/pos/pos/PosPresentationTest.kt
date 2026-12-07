package live.ditto.pos.pos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.Price
import live.ditto.pos.pos.presentation.composables.screens.PosContent
import live.ditto.pos.pos.presentation.uimodel.OrderItemUiModel
import live.ditto.pos.pos.presentation.uimodel.SaleItemUiModel
import live.ditto.ui.AppLayout
import live.ditto.ui.BrandTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PosPresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun compactWindowScrollingKeepsTheCartAccessibleWithoutChangingIt() {
        val line = CartLineItem("sample", "Free sample", Price(0), qty = 3)
        val state = PosUiState(
            "order",
            listOf(OrderItemUiModel.from(line)),
            "$0.00",
            List(30) { SaleItemUiModel(it.toString(), "Menu item ${it + 1}") }
        )
        var showingCart by mutableStateOf(false)
        var additions = 0
        compose.setContent {
            BrandTheme {
                Box(Modifier.widthIn(max = (AppLayout.EXPANDED_BREAKPOINT_DP - 1).dp).fillMaxHeight()) {
                    PosContent(state, showingCart, { showingCart = it }, { additions++ }, {}, {})
                }
            }
        }
        val action = compose.onNodeWithTag("view-cart")
        action.assertIsDisplayed()
        compose.onNodeWithTag("menu-grid").performScrollToIndex(15)
        action.assertIsDisplayed()
        compose.onNodeWithTag("menu-grid").performScrollToIndex(29)
        action.assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Free sample quantity").assertIsDisplayed().assertTextEquals("3")
        compose.onNodeWithText("PAY $0.00").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, additions)
            assertEquals(3L, state.units)
        }
    }
}
