package live.ditto.pos.locations

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.locations.Location
import live.ditto.pos.core.data.orders.CartChange
import live.ditto.pos.core.data.orders.CartReservations
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.pos.CartSession

data class LocationSwitchState(val isLoading: Boolean = true, val destination: Location? = null, val didSelect: Boolean = false)

class LocationSwitchModel(
    private val session: CartSession,
    private val observe: (DocumentID) -> Flow<Order?>,
    private val apply: suspend (CartChange) -> Unit,
    private val activeLocation: () -> String?,
    private val scope: CoroutineScope
) {
    private val mutableState = MutableStateFlow(LocationSwitchState())
    val state = mutableState.asStateFlow()
    private var order: Order? = null
    private var visible = false
    private var observation: Job? = null
    private var observedId: DocumentID? = null
    private var initialized = false

    fun setVisible(value: Boolean) {
        if (visible == value) return
        visible = value
        if (!value) {
            observation?.cancel()
            observation = null
            initialized = false
            order = null
        } else {
            scope.launch {
                session.load()
                refresh()
            }
        }
    }

    fun refresh() {
        if (!visible) return
        val id = session.selectedId.value?.takeIf { it.locationId == activeLocation() }
        if (initialized && observedId == id) return
        initialized = true
        observedId = id
        observation?.cancel()
        order = null
        mutableState.value = state.value.copy(isLoading = id != null)
        if (id != null) {
            observation = scope.launch {
                observe(id).collect {
                    order = it
                    mutableState.value = state.value.copy(isLoading = false)
                }
            }
        }
    }

    fun dismissConfirmation() {
        mutableState.value = state.value.copy(destination = null)
    }

    suspend fun request(location: Location, activate: (String) -> Unit) {
        if (state.value.isLoading || state.value.didSelect || session.isBusy.value) return
        val current = order
        if (location.id != activeLocation() && current != null && !current.isPaid && current.cart.isNotEmpty()) {
            mutableState.value = state.value.copy(destination = location)
        } else {
            complete(location, false, activate)
        }
    }

    suspend fun confirm(location: Location, activate: (String) -> Unit) {
        if (state.value.isLoading || state.value.didSelect || session.isBusy.value) return
        complete(location, true, activate)
    }

    private suspend fun complete(location: Location, cancelCart: Boolean, activate: (String) -> Unit) {
        session.perform {
            if (state.value.didSelect) return@perform
            // Release the outgoing cart before location changes replace its query and sync scope.
            if (location.id != activeLocation()) {
                if (cancelCart) order?.takeIf { it.documentId.locationId == activeLocation() }?.let { CartReservations.clearing(it, cancel = true) }?.let { apply(it) }
                session.clearSelection()
            }
            mutableState.value = state.value.copy(destination = null, didSelect = true)
            activate(location.id)
        }
    }
}
