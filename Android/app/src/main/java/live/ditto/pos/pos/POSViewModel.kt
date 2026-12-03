package live.ditto.pos.pos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Payment
import live.ditto.pos.core.data.PaymentType
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.orders.CartChange
import live.ditto.pos.core.data.orders.CartReservations
import live.ditto.pos.core.data.orders.Order
import live.ditto.pos.core.data.repository.OrdersRepository
import live.ditto.pos.core.data.repository.SaleItemsRepository
import live.ditto.pos.pos.presentation.uimodel.OrderItemUiModel
import live.ditto.pos.pos.presentation.uimodel.SaleItemUiModel
import live.ditto.pos.settings.AppSettings
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class POSViewModel @Inject constructor(
    private val appSettings: AppSettings,
    private val ordersRepository: OrdersRepository,
    private val saleItemsRepository: SaleItemsRepository,
    private val session: CartSession
) : ViewModel() {
    val photoStore get() = saleItemsRepository.photoStore
    private var latestOrder: Order? = null
    private var latestSaleItems: List<SaleItem>? = null
    private var latestCatalogLocation: String? = null

    private val currentOrder = appSettings.locationIdFlow().flatMapLatest { location ->
        if (location.isEmpty()) return@flatMapLatest flowOf<Order?>(null)
        flow {
            emit(null)
            session.select(location)
            emitAll(
                session.selectedId.flatMapLatest { id ->
                    if (id?.locationId != location) return@flatMapLatest flowOf<Order?>(null)
                    ordersRepository.observeOrder(id).onEach { order ->
                        if (order == null) session.perform { session.openNewOrder(location) }
                    }
                }
            )
        }
    }.onEach {
        latestOrder = it
        removeDeletedLines()
    }.onCompletion { latestOrder = null }

    private val catalog = appSettings.locationIdFlow().flatMapLatest { location ->
        if (location.isEmpty()) return@flatMapLatest flowOf(location to null)
        saleItemsRepository.observeLocationSaleItems(location).map { location to it as List<SaleItem>? }.onStart { emit(location to null) }
    }.onEach { (location, items) ->
        latestCatalogLocation = location
        latestSaleItems = items
        removeDeletedLines()
    }.onCompletion { latestSaleItems = null }

    val uiState: StateFlow<PosUiState> = combine(currentOrder, catalog, session.isBusy.onEach { if (!it) removeDeletedLines() }) { order, (location, items), busy ->
        if (order == null || items == null || order.documentId.locationId != location) {
            PosUiState("", emptyList(), "$0.00", emptyList(), isLoading = true)
        } else {
            PosUiState(
                currentOrderId = order.documentId.id,
                currentOrderTitle = order.title,
                orderItems = order.cart.entries.sortedBy { it.value.createdAt }.map { (key, line) ->
                    OrderItemUiModel.from(line, order.documentId).copy(lineId = key, shortage = CartReservations.shortage(line, order.documentId, items), canIncrease = !busy && !order.isPaid && items.any { it.documentId == DocumentID(line.saleItemId, location) && it.quantity > 0 })
                },
                orderTotal = order.total.formatted(),
                saleItems = items.map { SaleItemUiModel.from(it).copy(enabled = !busy && !order.isPaid && it.quantity > 0) },
                isPaid = order.isPaid,
                isBusy = busy,
                stockAllowsPayment = CartReservations.canPay(order, items)
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), PosUiState("", emptyList(), "$0.00", emptyList(), isLoading = true))

    fun addItemToCart(item: SaleItemUiModel) = mutate { order ->
        latestSaleItems?.firstOrNull { it.documentId == DocumentID(item.id, item.locationId) }?.let { CartReservations.adding(it, order) }
    }

    fun decreaseLine(lineId: String, remove: Boolean = false) = mutate { CartReservations.decreasing(lineId, it, latestSaleItems.orEmpty(), remove) }
    fun increaseLine(lineId: String) = mutate { order ->
        order.cart[lineId]?.let { line -> latestSaleItems?.firstOrNull { it.documentId == DocumentID(line.saleItemId, order.documentId.locationId) }?.let { CartReservations.adding(it, order) } }
    }
    fun changeLine(lineId: String, action: CartAction) {
        when (action) {
            CartAction.INCREASE -> increaseLine(lineId)
            CartAction.DECREASE -> decreaseLine(lineId)
            CartAction.REMOVE -> decreaseLine(lineId, remove = true)
        }
    }
    fun clearItems() = mutate { CartReservations.clearing(it) }

    fun payForOrder() {
        viewModelScope.launch { submitPayment() }
    }

    suspend fun submitPayment() {
        session.perform {
            val order = latestOrder ?: return@perform
            val items = latestSaleItems ?: return@perform
            if (order.documentId.locationId != latestCatalogLocation || !CartReservations.canPay(order, items)) return@perform
            ordersRepository.addPayment(Payment(type = PaymentType.CASH, amount = order.total), Payment.newPaymentId(), order.documentId)
            session.openNewOrder(order.documentId.locationId)
        }
    }

    private fun mutate(change: (Order) -> CartChange?) {
        viewModelScope.launch {
            session.perform {
                val order = latestOrder ?: return@perform
                if (latestSaleItems == null || order.documentId.locationId != latestCatalogLocation) return@perform
                change(order)?.let { ordersRepository.apply(it) }
            }
        }
    }

    private fun removeDeletedLines() {
        if (session.isBusy.value) return
        val order = latestOrder ?: return
        if (order.documentId.locationId != latestCatalogLocation || CartReservations.removingDeletedItems(order, latestSaleItems) == null) return
        mutate { CartReservations.removingDeletedItems(it, latestSaleItems) }
    }
}

data class PosUiState(
    val currentOrderId: String,
    val orderItems: List<OrderItemUiModel>,
    val orderTotal: String,
    val saleItems: List<SaleItemUiModel>,
    val isLoading: Boolean = false,
    val currentOrderTitle: String = "",
    val isPaid: Boolean = false,
    val isBusy: Boolean = false,
    val stockAllowsPayment: Boolean = true
) {
    val itemCountLabel: String get() = "${saleItems.size} ${if (saleItems.size == 1) "item" else "items"}"
    val units: Long get() = orderItems.sumOf { it.line?.qty ?: 1L }
    val canOpenCart: Boolean get() = units > 0
    val canEdit: Boolean get() = canOpenCart && !isPaid && !isBusy
    val canCheckout: Boolean get() = canEdit && stockAllowsPayment
    val cartAction: String get() = if (canOpenCart) "VIEW CART · $units ${if (units == 1L) "ITEM" else "ITEMS"} · $orderTotal" else "CART IS EMPTY"
    val payAction: String get() = "${if (isPaid) "PAID" else "PAY"} $orderTotal"
    val orderTitle: String get() = "Order #$currentOrderTitle"
}

enum class CartAction { INCREASE, DECREASE, REMOVE }
