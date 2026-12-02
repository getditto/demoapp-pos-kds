package live.ditto.pos.core.data.orders

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.OrderStatus
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.PaymentType
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.locations.Location
import live.ditto.pos.locations.LocationSwitchModel
import live.ditto.pos.pos.CartSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Instant

class CartReservationTest {
    @Test
    fun editsReturnGroupedUnitsAndKeepRecordedDetailsWithoutDoubleCountingHeldStock() {
        val id = DocumentID("coffee", "A")
        val item = SaleItem(id, "New name", Price(250), 1)
        val order = Order.new("A").copy(
            cart = mapOf(
                "first" to CartLineItem("coffee", "Recorded", Price(100), 2, Instant.fromEpochMilliseconds(1000)),
                "second" to CartLineItem("coffee", "Later", Price(200), 3, Instant.fromEpochMilliseconds(2000))
            )
        )
        val added = requireNotNull(CartReservations.adding(item, order))
        assertEquals(mapOf(id to -1L), added.stockDeltas)
        assertEquals(3, added.updatedLines["first"]?.qty)
        assertEquals("Recorded", added.updatedLines["first"]?.name)
        assertEquals(100, added.updatedLines["first"]?.price?.amount)
        val decrease = requireNotNull(CartReservations.decreasing("first", order, listOf(item)))
        assertEquals(mapOf(id to 1L), decrease.stockDeltas)
        assertEquals(1, decrease.updatedLines["first"]?.qty)
        val remove = requireNotNull(CartReservations.decreasing("second", order, listOf(item), true))
        assertEquals(listOf("second"), remove.removedLines)
        assertEquals(mapOf(id to 3L), remove.stockDeltas)
        val cancel = requireNotNull(CartReservations.clearing(order, true))
        assertEquals(setOf("first", "second"), cancel.removedLines.toSet())
        assertEquals(mapOf(id to 5L), cancel.stockDeltas)
        assertEquals(OrderStatus.CANCELED, cancel.status)
        val paid = order.addingPayment(Payment(PaymentType.CASH, order.total), "cash")
        assertNull(CartReservations.clearing(paid, true))
        assertNull(CartReservations.decreasing("first", paid, listOf(item)))
        assertNull(CartReservations.adding(item, paid))
    }

    @Test
    fun zeroAvailableAllowsHeldFreeUnitsButNegativeStockBlocksAndRecovers() {
        val id = DocumentID("sample", "A")
        var item = SaleItem(id, "Sample", Price(0), 0)
        val order = Order.new("A").copy(cart = mapOf("line" to CartLineItem.from(item).copy(qty = 2)))
        assertTrue(CartReservations.canPay(order, listOf(item)))
        assertNull(CartReservations.adding(item, order))
        assertNull(CartReservations.shortage(order.cart.getValue("line"), order.documentId, listOf(item)))
        item = item.copy(quantity = -2)
        assertFalse(CartReservations.canPay(order, listOf(item)))
        assertTrue(CartReservations.shortage(order.cart.getValue("line"), order.documentId, listOf(item))!!.contains("-2 available"))
        item = item.copy(quantity = 1)
        assertTrue(CartReservations.canPay(order, listOf(item)))
        assertNotNull(CartReservations.adding(item, order))
        val foreign = item.copy(documentId = id.copy(locationId = "B"), quantity = 20)
        assertNull(CartReservations.adding(foreign, order))
        assertFalse(CartReservations.canPay(order, listOf(foreign)))
    }

    @Test
    fun readyCatalogRemovesOnlyMissingUnpaidLinesWithoutReturningStock() {
        val order = Order.new("A").copy(cart = listOf("missing", "positive", "zero", "negative").associateWith { CartLineItem(it, it, Price(100), 2, Instant.fromEpochMilliseconds(1000)) })
        val catalog = listOf("positive" to 4L, "zero" to 0L, "negative" to -1L).map { (name, count) -> SaleItem(DocumentID(name, "A"), name, Price(100), count) }
        assertNull(CartReservations.removingDeletedItems(order, null))
        val change = requireNotNull(CartReservations.removingDeletedItems(order, catalog))
        assertEquals(listOf("missing"), change.removedLines)
        assertTrue(change.updatedLines.isEmpty())
        assertTrue(change.stockDeltas.isEmpty())
        val paid = order.addingPayment(Payment(PaymentType.CASH, order.total), "cash")
        assertNull(CartReservations.removingDeletedItems(paid, emptyList()))
    }

    @Test
    fun locationConfirmationAwaitsOneReturnBeforeActivationAndFailureLeavesSelectionIntact() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val order = Order.new("A").copy(cart = mapOf("line" to CartLineItem("coffee", "Coffee", Price(100), 3, Instant.fromEpochMilliseconds(1000))))
        val observed = MutableStateFlow<Order?>(order)
        var saved: DocumentID? = order.documentId
        val session = CartSession({ saved }, { saved = it }, { fail("Picker must not create an order") })
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        var failWrite = true
        val model = LocationSwitchModel(session, { id ->
            assertEquals(order.documentId, id)
            observed
        }, { change ->
            assertEquals(mapOf(DocumentID("coffee", "A") to 3L), change.stockDeltas)
            assertEquals(OrderStatus.CANCELED, change.status)
            if (failWrite) error("Injected write failure")
            events += "return"
            started.complete(Unit)
            gate.await()
        }, { "A" }, scope)
        val destination = Location("B", "Destination")
        val activate: (String) -> Unit = { events += "activate-$it" }
        try {
            model.setVisible(true)
            model.request(destination, activate)
            model.dismissConfirmation()
            assertTrue(events.isEmpty())
            assertEquals(order.documentId, saved)
            model.request(destination, activate)
            try {
                model.confirm(destination, activate)
                fail("Failure was swallowed")
            } catch (_: IllegalStateException) { }
            assertEquals(order.documentId, saved)
            assertFalse(session.isBusy.value)
            failWrite = false
            val confirmation = scope.async { model.confirm(destination, activate) }
            withTimeout(5000) { started.await() }
            val duplicate = scope.async { model.confirm(destination, activate) }
            assertEquals(listOf("return"), events)
            assertEquals(order.documentId, saved)
            gate.complete(Unit)
            confirmation.await()
            duplicate.await()
            assertEquals(listOf("return", "activate-B"), events)
            assertNull(saved)
            assertTrue(model.state.value.didSelect)
        } finally {
            gate.complete(Unit)
            model.setVisible(false)
            scope.cancel()
        }
    }

    @Test
    fun locationSelectionSkipsReturnsForSameEmptyAndCompletedCartsAndUsesTheLatestObservedReceipt() = runBlocking {
        for (state in listOf("same", "empty", "paid", "canceled", "paid-while-confirming")) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            var order = Order.new("A")
            if (state != "empty") order = order.copy(cart = mapOf("line" to CartLineItem("coffee", "Coffee", Price(100))))
            if (state == "paid") order = order.addingPayment(Payment(PaymentType.CASH, order.total), "cash")
            if (state == "canceled") order = order.appendingStatus(OrderStatus.CANCELED)
            val observed = MutableStateFlow<Order?>(order)
            val session = CartSession({ order.documentId }, {}, { fail("Picker created an order") })
            var activated = false
            var returns = 0
            val model = LocationSwitchModel(session, { observed }, { returns++ }, { "A" }, scope)
            val destination = Location(if (state == "same") "A" else "B", "Destination")
            val activate: (String) -> Unit = { activated = true }
            try {
                model.setVisible(true)
                model.request(destination, activate)
                if (state == "paid-while-confirming") {
                    assertNotNull(model.state.value.destination)
                    observed.value = order.addingPayment(Payment(PaymentType.CASH, order.total), "cash")
                    model.confirm(destination, activate)
                } else {
                    assertNull(model.state.value.destination)
                }
                assertTrue(state, activated)
                assertEquals(state, 0, returns)
                assertEquals(if (state == "same") order.documentId else null, session.selectedId.value)
            } finally {
                model.setVisible(false)
                scope.cancel()
            }
        }
    }
}
