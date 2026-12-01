package live.ditto.pos.pos

import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.Price
import live.ditto.pos.pos.presentation.uimodel.OrderItemUiModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PosPresentationTest {
    private val originalLocale = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(originalLocale)

    @Test
    fun `cart action counts units and keeps a free order accessible`() {
        Locale.setDefault(Locale.US)
        val empty = PosUiState("order", emptyList(), "$0.00", emptyList())
        assertFalse(empty.canOpenCart)
        assertFalse(empty.canCheckout)
        val lines = listOf(
            CartLineItem("sample", "Free sample", Price(0), qty = 3),
            CartLineItem("water", "Water", Price(0), qty = 2)
        ).map { OrderItemUiModel.from(it) }
        val filled = empty.copy(orderItems = lines)
        assertTrue(filled.canOpenCart)
        assertTrue(filled.canCheckout)
        assertEquals("VIEW CART · 5 ITEMS · $0.00", filled.cartAction)
        assertEquals("PAY $0.00", filled.payAction)
        val paid = filled.copy(isPaid = true)
        assertTrue(paid.canOpenCart)
        assertFalse(paid.canCheckout)
        assertEquals("PAID $0.00", paid.payAction)
    }

    @Test
    fun `cart row shows unit price separately from multi-unit total`() {
        Locale.setDefault(Locale.US)
        val line = CartLineItem("coffee", "Coffee", Price(195), qty = 3)
        val model = OrderItemUiModel.from(line)
        assertEquals("$1.95 each", model.unitPriceLabel)
        assertEquals("Quantity: 3", model.quantityLabel)
        assertEquals("$5.85", model.total)
    }
}
