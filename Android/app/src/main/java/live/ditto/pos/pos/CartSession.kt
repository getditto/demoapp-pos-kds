package live.ditto.pos.pos

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.core.data.repository.OrdersRepository
import live.ditto.pos.settings.AppSettings
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CartSession internal constructor(
    private val loadSelection: suspend () -> DocumentID?,
    private val saveSelection: suspend (DocumentID?) -> Unit,
    private val createOrder: suspend (Order) -> Unit
) {
    @Inject constructor(settings: AppSettings, orders: OrdersRepository) : this(settings::selectedCart, settings::setSelectedCart, orders::upsert)

    private val selection = MutableStateFlow<DocumentID?>(null)
    val selectedId = selection.asStateFlow()
    private val busy = MutableStateFlow(false)
    val isBusy = busy.asStateFlow()
    private val commandMutex = Mutex()
    private var loaded = false

    suspend fun load() {
        perform { loadIfNeeded() }
    }

    private suspend fun loadIfNeeded() {
        if (!loaded) {
            selection.value = loadSelection()
            loaded = true
        }
    }

    suspend fun select(locationId: String) {
        perform {
            loadIfNeeded()
            if (selectedId.value?.locationId != locationId) openNewOrder(locationId)
        }
    }

    suspend fun openNewOrder(locationId: String) {
        val order = Order.new(locationId)
        createOrder(order)
        saveSelection(order.documentId)
        selection.value = order.documentId
        loaded = true
    }

    suspend fun clearSelection() {
        selection.value = null
        saveSelection(null)
        loaded = true
    }

    suspend fun perform(action: suspend () -> Unit): Boolean {
        // Drop overlapping local actions; replaying them later could affect a newly selected cart.
        if (!commandMutex.tryLock()) return false
        busy.value = true
        try {
            action()
            return true
        } finally {
            busy.value = false
            commandMutex.unlock()
        }
    }
}
