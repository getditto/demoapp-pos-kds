package live.ditto.pos.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import live.ditto.pos.core.data.orders.Order
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class OrderStoreRegressionTest {
    @Test
    fun kitchenObservationFiltersDerivedStatusAndReactsToPeerTransitions() = runBlocking {
        TestDitto.withInstance {
            val template = TestDitto.fixture()
            fun order(id: String, stage: OrderStatus, seconds: Long, paid: Boolean = false) = template.copy(
                documentId = DocumentID(id, "42"),
                payments = if (paid) template.payments else emptyMap(),
                statusLog = mapOf("2026-04-01T12:00:00.000Z" to stage.wireValue),
                createdAt = Instant.fromEpochSeconds(seconds)
            )
            val ready = order("ready-new", OrderStatus.PROCESSED, 20, paid = true).copy(
                statusLog = mapOf("2026-04-01T12:00:00.000Z" to "processed", "2026-04-01T12:00:01.000Z" to "inProcess")
            )
            val delivered = order("delivered", OrderStatus.DELIVERED, 30).copy(
                statusLog = mapOf("2026-04-01T12:00:00.000Z" to "delivered", "2026-04-01T12:00:01.000Z" to "inProcess")
            )
            val canceled = order("canceled", OrderStatus.CANCELED, 40).copy(
                statusLog = mapOf("2026-04-01T12:00:00.000Z" to "canceled", "2026-04-01T12:00:01.000Z" to "processed")
            )
            for (ticket in listOf(
                ready, order("preparing-old", OrderStatus.IN_PROCESS, 11), delivered, order("ready-old", OrderStatus.PROCESSED, 10),
                order("preparing-new-b", OrderStatus.IN_PROCESS, 21), order("preparing-new-a", OrderStatus.IN_PROCESS, 22),
                canceled, order("open", OrderStatus.OPEN, 50),
                order("empty", OrderStatus.IN_PROCESS, 60).copy(cart = emptyMap()),
                order("unknown", OrderStatus.OPEN, 70).copy(statusLog = mapOf("2026-04-01T12:00:00.000Z" to "future-status")),
                order("unstarted", OrderStatus.OPEN, 80).copy(statusLog = emptyMap()),
                template.copy(documentId = DocumentID("preparing-new-a", "other"), createdAt = Instant.fromEpochSeconds(90))
            )) {
                insert(ticket)
            }
            coroutineScope {
                val observed = Channel<List<Order>>(Channel.UNLIMITED)
                val collection = launch { repository().observeKitchenOrders("42").collect { observed.send(it) } }
                try {
                    val initial = withTimeout(5_000) { observed.receive() }
                    assertEquals(listOf("preparing-new-a", "preparing-new-b", "ready-new", "preparing-old", "ready-old"), initial.map { it.documentId.id })
                    assertEquals(listOf(false, false, true, false, false), initial.map { it.isPaid })
                    assertEquals(setOf("42"), initial.map { it.documentId.locationId }.toSet())

                    // Peer-originated writes are local mutations in this offline regression.
                    ditto.store.execute(
                        "UPDATE ${Order.COLLECTION_NAME} SET status_log.`2026-04-01T13:00:00.000Z` = 'processed' WHERE _id.id = :id AND _id.locationId = :locationId",
                        mapOf("id" to "preparing-new-a", "locationId" to "42")
                    )
                    val advanced = withTimeout(5_000) { observed.receive() }
                    assertEquals(listOf("preparing-new-a", "preparing-new-b", "ready-new", "preparing-old", "ready-old"), advanced.map { it.documentId.id })
                    assertEquals(OrderStatus.PROCESSED, advanced.single { it.documentId.id == "preparing-new-a" }.status)

                    ditto.store.execute(
                        "UPDATE ${Order.COLLECTION_NAME} SET status_log.`2026-04-01T13:00:01.000Z` = 'delivered' WHERE _id.id = :id AND _id.locationId = :locationId",
                        mapOf("id" to "ready-new", "locationId" to "42")
                    )
                    assertEquals(listOf("preparing-new-a", "preparing-new-b", "preparing-old", "ready-old"), withTimeout(5_000) { observed.receive() }.map { it.documentId.id })

                    ditto.store.execute(
                        "UPDATE ${Order.COLLECTION_NAME} UNSET cart.`line-1`, cart.`line-2` WHERE _id.id = :id AND _id.locationId = :locationId",
                        mapOf("id" to "preparing-old", "locationId" to "42")
                    )
                    assertEquals(listOf("preparing-new-a", "preparing-new-b", "ready-old"), withTimeout(5_000) { observed.receive() }.map { it.documentId.id })
                } finally {
                    collection.cancelAndJoin()
                    observed.close()
                }
            }
        }
    }

    @Test
    fun upsertInsertsAndUpdatesTheOrderWithoutDuplicatingIt() = runBlocking {
        TestDitto.withInstance {
            val original = TestDitto.fixture()
            val repository = repository()
            repository.upsert(original)
            assertEquals(original, read(original.documentId))

            val updated = original.addingCartLineItem(CartLineItem("item-1", "Burger", Price(1), qty = 3_000_000_000, createdAt = original.createdAt), "line-3")
            repository.upsert(updated)
            assertEquals(updated, read(original.documentId))
            assertEquals(3_000_001_097L, read(original.documentId).totalCents)
        }
    }

    @Test
    fun clearPreservesHistoryAndAnotherLocationWithTheSameOrderId() = runBlocking {
        TestDitto.withInstance {
            val original = TestDitto.fixture()
            val other = original.copy(documentId = original.documentId.copy(locationId = "other"))
            insert(original)
            insert(other)

            repository().clearCart(original)

            assertEquals(original.copy(cart = emptyMap()), read(original.documentId))
            assertEquals(other, read(other.documentId))
        }
    }

    @Test
    fun evictionIncludesMidnightAndUnpaidOrdersAndRecordsTheSuccessfulRun() = runBlocking {
        TestDitto.withInstance {
            val midnight = Instant.parse("2026-04-01T00:00:00.000Z")
            val now = Instant.parse("2026-04-01T12:00:00.000Z")
            val fixture = TestDitto.fixture()
            for ((id, date) in listOf(
                "older" to midnight - 1.seconds,
                "midnight" to midnight,
                "after" to midnight + 1.milliseconds
            )) {
                insert(fixture.copy(documentId = DocumentID(id, "42"), payments = emptyMap(), createdAt = date))
            }

            repository(now).runEvictionIfDue()

            val remaining = ditto.store.execute(
                "SELECT * FROM pos_orders_v2 WHERE _id.locationId = :locationId",
                mapOf("locationId" to "42")
            ) { it.decode<Order>() }
            assertEquals(listOf("after"), remaining.map { it.documentId.id })
            assertEquals(now.toEpochMilliseconds(), preferences.getLong("v2.lastEvictionAt", 0L))
        }
    }

    @Test
    fun observerAdapterIncludesLocallyPresentDatesAndBindsLocationForInitialAndSubsequentOrders() = runBlocking {
        TestDitto.withInstance {
            val original = TestDitto.fixture()
            insert(original)
            val foreign = original.copy(documentId = original.documentId.copy(locationId = "other"))
            insert(foreign)
            val neighbor = original.copy(documentId = DocumentID("midnight", "42"), createdAt = Instant.parse("2026-04-01T00:00:00.000Z"))
            insert(neighbor)
            insert(original.copy(documentId = DocumentID("older", "42"), createdAt = Instant.parse("2026-03-31T23:59:59.999Z")))
            val repository = repository()
            coroutineScope {
                val observedOrders = Channel<List<Order>>(Channel.UNLIMITED)
                val selected = Channel<Order?>(Channel.UNLIMITED)
                val other = Channel<Order?>(Channel.UNLIMITED)
                val adjacent = Channel<Order?>(Channel.UNLIMITED)
                val collection = launch {
                    repository.observeKitchenOrders("42").collect { observedOrders.send(it) }
                }
                val selectedCollection = launch { repository.observeOrder(original.documentId).collect { selected.send(it) } }
                val otherCollection = launch { repository.observeOrder(foreign.documentId).collect { other.send(it) } }
                val adjacentCollection = launch { repository.observeOrder(neighbor.documentId).collect { adjacent.send(it) } }
                try {
                    assertEquals(original, withTimeout(5_000) { selected.receive() })
                    assertEquals(foreign, withTimeout(5_000) { other.receive() })
                    assertEquals(neighbor, withTimeout(5_000) { adjacent.receive() })
                    val initial = withTimeout(5_000) { observedOrders.receive() }
                    assertEquals(setOf(original.documentId.id, "midnight", "older"), initial.map { it.documentId.id }.toSet())
                    assertEquals(setOf("42"), initial.map { it.documentId.locationId }.toSet())
                    val updatedAt = Instant.parse("2026-04-01T13:00:00.123Z")
                    // Simulate a peer update locally, retaining the same live collection.
                    ditto.store.execute(
                        "UPDATE pos_orders_v2 SET createdAt = :date WHERE _id.id = :id AND _id.locationId = :locationId",
                        mapOf("date" to updatedAt.toDittoIsoString(), "id" to original.documentId.id, "locationId" to "42")
                    )
                    val updated = withTimeout(5_000) { observedOrders.receive() }
                    assertEquals(original.copy(createdAt = updatedAt), updated.single { it.documentId == original.documentId })
                    assertEquals(original.copy(createdAt = updatedAt), withTimeout(5_000) { selected.receive() })
                    assertEquals(initial.filter { it.documentId != original.documentId }.toSet(), updated.filter { it.documentId != original.documentId }.toSet())
                    val changedForeign = foreign.addingPayment(Payment(PaymentType.DEBIT, foreign.total), "foreign-payment")
                    repository.upsert(changedForeign)
                    val observedForeign = withTimeout(5_000) { other.receive() }
                    assertEquals(changedForeign.payments.keys, observedForeign?.payments?.keys)
                    assertEquals(foreign.documentId, observedForeign?.documentId)
                    assertEquals(original.copy(createdAt = updatedAt), requireNotNull(repository.findOrder(original.documentId)))
                } finally {
                    collection.cancelAndJoin()
                    selectedCollection.cancelAndJoin()
                    otherCollection.cancelAndJoin()
                    adjacentCollection.cancelAndJoin()
                    observedOrders.close()
                    selected.close()
                    other.close()
                    adjacent.close()
                }
            }
        }
    }
}
