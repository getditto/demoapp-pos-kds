package live.ditto.pos.core.data.orders

import live.ditto.pos.core.data.CartLineItem
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.OrderStatus
import live.ditto.pos.core.data.SaleItem

data class CartChange(
    val orderId: DocumentID,
    val updatedLines: Map<String, CartLineItem> = emptyMap(),
    val removedLines: List<String> = emptyList(),
    val stockDeltas: Map<DocumentID, Long> = emptyMap(),
    val status: OrderStatus? = null
)

object CartReservations {
    fun adding(item: SaleItem, order: Order): CartChange? {
        if (order.isPaid || item.documentId.locationId != order.documentId.locationId || item.quantity <= 0) return null
        // Catalog edits must not change an open cart's captured price or photo.
        val existing = order.cart.entries.filter { it.value.saleItemId == item.documentId.id }.minByOrNull { it.value.createdAt }
        val key = existing?.key ?: CartLineItem.newLineItemId()
        val line = existing?.value ?: CartLineItem.from(item).copy(qty = 0)
        return CartChange(order.documentId, updatedLines = mapOf(key to line.copy(qty = line.qty + 1)), stockDeltas = mapOf(item.documentId to -1L), status = OrderStatus.IN_PROCESS)
    }

    fun decreasing(lineId: String, order: Order, catalog: List<SaleItem>, removeLine: Boolean = false): CartChange? {
        if (order.isPaid) return null
        val line = order.cart[lineId] ?: return null
        val returned = if (removeLine) line.qty else 1L
        val remaining = line.qty - returned
        val id = DocumentID(line.saleItemId, order.documentId.locationId)
        // Deleting a product also discards its reservations, so stale lines carry no stock credit.
        val deltas = if (catalog.any { it.documentId == id }) mapOf(id to returned) else emptyMap()
        return CartChange(order.documentId, updatedLines = if (remaining > 0) mapOf(lineId to line.copy(qty = remaining)) else emptyMap(), removedLines = if (remaining > 0) emptyList() else listOf(lineId), stockDeltas = deltas)
    }

    fun clearing(order: Order, cancel: Boolean = false): CartChange? {
        if (order.isPaid || order.cart.isEmpty()) return null
        // Several recorded lines can share a product; clearing must return all of their units.
        val deltas = order.cart.values.groupBy { DocumentID(it.saleItemId, order.documentId.locationId) }.mapValues { (_, lines) -> lines.sumOf { it.qty } }
        return CartChange(order.documentId, removedLines = order.cart.keys.toList(), stockDeltas = deltas, status = if (cancel) OrderStatus.CANCELED else null)
    }

    fun removingDeletedItems(order: Order, catalog: List<SaleItem>?): CartChange? {
        // Until the first local result arrives, missing catalog data says nothing about deletion.
        if (order.isPaid || catalog == null) return null
        val ids = catalog.map { it.documentId }.toSet()
        val removed = order.cart.filterValues { DocumentID(it.saleItemId, order.documentId.locationId) !in ids }.keys.toList()
        if (removed.isEmpty()) return null
        return CartChange(order.documentId, removedLines = removed)
    }

    fun shortage(line: CartLineItem, orderId: DocumentID, catalog: List<SaleItem>): String? {
        val item = catalog.firstOrNull { it.documentId == DocumentID(line.saleItemId, orderId.locationId) } ?: return null
        return if (item.quantity < 0) "Out of stock (${item.quantity} available). Remove items or update inventory to continue." else null
    }

    // This cart already holds its units, so reserving the last one still permits payment at zero stock.
    fun canPay(order: Order, catalog: List<SaleItem>): Boolean = !order.isPaid &&
        order.cart.isNotEmpty() &&
        order.cart.values.all { line ->
            catalog.any { it.documentId == DocumentID(line.saleItemId, order.documentId.locationId) && it.quantity >= 0 }
        }
}
