package live.ditto.pos.core.data.orders

import live.ditto.pos.core.data.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KitchenOrdersTest {
    @Test
    fun `only active kitchen stages can advance`() {
        assertEquals(OrderStatus.PROCESSED, KitchenOrders.nextStatus(OrderStatus.IN_PROCESS))
        assertEquals(OrderStatus.DELIVERED, KitchenOrders.nextStatus(OrderStatus.PROCESSED))
        for (status in listOf(OrderStatus.OPEN, OrderStatus.DELIVERED, OrderStatus.CANCELED)) {
            assertNull(KitchenOrders.nextStatus(status))
        }
    }
}
