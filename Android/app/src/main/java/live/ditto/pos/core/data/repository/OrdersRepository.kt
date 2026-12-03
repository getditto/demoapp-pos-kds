package live.ditto.pos.core.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.ditto.kotlin.Ditto
import com.ditto.kotlin.DittoSyncSubscription
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import live.ditto.ditto_wrapper.DittoManager
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.OrderStatus
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.decode
import live.ditto.pos.core.data.observeAsFlow
import live.ditto.pos.core.data.orders.CartChange
import live.ditto.pos.core.data.orders.CartReservations
import live.ditto.pos.core.data.orders.KitchenOrders
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.core.data.orders.OrderCommands
import live.ditto.pos.core.data.orders.OrderEviction
import live.ditto.pos.core.data.orders.OrdersHistoryQuery
import live.ditto.pos.core.data.toDittoIsoString
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@Singleton
class OrdersRepository internal constructor(
    private val dittoProvider: () -> Ditto,
    locationIds: Flow<String>,
    private val preferences: () -> SharedPreferences,
    private val now: () -> Instant,
    private val timeZone: () -> TimeZone,
    repoScope: CoroutineScope
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        dittoManager: DittoManager,
        locationsRepository: LocationsRepository
    ) : this(
        dittoProvider = dittoManager::requireDitto,
        locationIds = locationsRepository.locationIdFlow(),
        preferences = { context.getSharedPreferences(EVICTION_PREFS, Context.MODE_PRIVATE) },
        now = { Clock.System.now() },
        timeZone = TimeZone::currentSystemDefault,
        repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    private val ditto: Ditto get() = dittoProvider()
    private var subscription: DittoSyncSubscription? = null
    private val subscriptionMutex = Mutex()
    private var activeLocationId: String? = null
    private var subscriptionCutoff = preferences().getLong(LAST_EVICTION_KEY, 0L).let { lastRun ->
        startOfDayIso(if (lastRun > 0) Instant.fromEpochMilliseconds(lastRun) else now())
    }

    init {
        locationIds
            .distinctUntilChanged()
            .onEach { locationId -> setActiveLocation(locationId.takeIf { it.isNotEmpty() }) }
            .launchIn(repoScope)
    }

    private suspend fun setActiveLocation(locationId: String?) = subscriptionMutex.withLock {
        activeLocationId = locationId
        refreshSubscription()
    }

    private fun refreshSubscription() {
        subscription?.close()
        subscription = null
        val locationId = activeLocationId ?: return
        subscription = ditto.sync.registerSubscription(
            """
                    SELECT * FROM ${Order.COLLECTION_NAME}
                    WHERE _id.locationId = :locationId
                        AND createdAt > :TTL
            """.trimIndent(),
            mapOf("locationId" to locationId, "TTL" to subscriptionCutoff)
        )
    }

    fun observeKitchenOrders(locationId: String): Flow<List<Order>> =
        observeOrders(
            query = KitchenOrders.query,
            arguments = mapOf("locationId" to locationId)
        ).map(KitchenOrders::active)

    suspend fun upsert(order: Order) {
        OrderCommands.upsert(order, ditto.store)
    }

    suspend fun addPayment(payment: Payment, paymentId: String, id: DocumentID) {
        OrderCommands.addPayment(payment, paymentId, id, ditto.store)
    }

    suspend fun updateStatus(status: OrderStatus, id: DocumentID) {
        OrderCommands.updateStatus(status, id, ditto.store)
    }

    fun observeHistoryPage(locationId: String, pageIndex: Int): Flow<List<Order>> = observeOrders(
        OrdersHistoryQuery.PAGE,
        mapOf("locationId" to locationId, "offset" to pageIndex * OrdersHistoryQuery.PAGE_SIZE)
    )

    fun observeHistoryCount(locationId: String): Flow<Int> = ditto.store.observeAsFlow<OrdersHistoryQuery.Count>(
        OrdersHistoryQuery.COUNT,
        mapOf("locationId" to locationId)
    ).map { it.firstOrNull()?.total ?: 0 }

    fun observeOrder(id: DocumentID): Flow<Order?> = observeOrders(
        CURRENT_ORDER_QUERY,
        mapOf("id" to id.id, "locationId" to id.locationId)
    ).map { it.firstOrNull() }

    private fun observeOrders(query: String, arguments: Map<String, Any>): Flow<List<Order>> =
        ditto.store.observeAsFlow(query, arguments)

    suspend fun apply(change: CartChange) {
        OrderCommands.apply(change, ditto.store)
    }

    suspend fun runEvictionIfDue(selectedCartId: DocumentID? = null) {
        val prefs = preferences()
        val eviction = OrderEviction(
            now = now,
            timeZone = timeZone(),
            lastRun = { prefs.getLong(LAST_EVICTION_KEY, 0L) },
            recordRun = { prefs.edit().putLong(LAST_EVICTION_KEY, it).apply() },
            evict = { cutoff ->
                subscriptionMutex.withLock {
                    // An active subscription can fetch evicted documents again.
                    // https://docs.ditto.live/sdk/latest/crud/delete#evicting-data
                    subscription?.close()
                    subscription = null
                    try {
                        if (selectedCartId != null) cancelCartBeforeEviction(selectedCartId, cutoff)
                        ditto.store.execute(
                            "EVICT FROM ${Order.COLLECTION_NAME} WHERE createdAt <= :TTL",
                            mapOf("TTL" to cutoff)
                        )
                        subscriptionCutoff = cutoff
                    } finally {
                        refreshSubscription()
                    }
                }
            }
        )
        eviction.runIfDue()
    }

    private suspend fun cancelCartBeforeEviction(id: DocumentID, cutoff: String) {
        // Other devices release their own carts; local copies must not return those units again.
        val order = ditto.store.execute(
            """
            SELECT *
            FROM ${Order.COLLECTION_NAME}
            WHERE _id.id = :id
                AND _id.locationId = :locationId
                AND createdAt <= :cutoff
            """.trimIndent(),
            mapOf("id" to id.id, "locationId" to id.locationId, "cutoff" to cutoff)
        ) { it.decode<Order>().firstOrNull() } ?: return
        CartReservations.clearing(order, cancel = true)?.let { apply(it) }
    }

    private fun startOfDayIso(instant: Instant): String =
        timeZone().let { zone -> instant.toLocalDateTime(zone).date.atStartOfDayIn(zone).toDittoIsoString() }

    companion object {
        private const val CURRENT_ORDER_QUERY = """
            SELECT *
            FROM ${Order.COLLECTION_NAME}
            WHERE _id.id = :id
                AND _id.locationId = :locationId
        """
        private const val EVICTION_PREFS = "ditto_pos_eviction"
        private const val LAST_EVICTION_KEY = "v2.lastEvictionAt"
    }
}
