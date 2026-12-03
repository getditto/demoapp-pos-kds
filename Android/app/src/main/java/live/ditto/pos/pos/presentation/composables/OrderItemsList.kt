package live.ditto.pos.pos.presentation.composables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ditto.kotlin.DittoStore
import live.ditto.pos.core.presentation.images.OrderLinePhoto
import live.ditto.pos.pos.CartAction
import live.ditto.pos.pos.presentation.uimodel.OrderItemUiModel
import live.ditto.ui.AppCounter
import live.ditto.ui.AppIcon
import live.ditto.ui.AppLayout
import live.ditto.ui.AppPhoto
import live.ditto.ui.AppSurface
import live.ditto.ui.AppSurfaceStyle
import live.ditto.ui.AppTypography
import live.ditto.ui.R

@Composable
fun ColumnScope.OrderItemsList(orderItems: List<OrderItemUiModel>, photoStore: DittoStore? = null, canEdit: Boolean = false, onCartAction: (String, CartAction) -> Unit = { _, _ -> }) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
        items(orderItems) { OrderItem(it, photoStore, canEdit, onCartAction) }
    }
}

@Composable
fun OrderItem(orderItem: OrderItemUiModel, photoStore: DittoStore? = null, canEdit: Boolean = false, onCartAction: (String, CartAction) -> Unit = { _, _ -> }) {
    AppSurface(style = AppSurfaceStyle.OUTLINED) {
        Column(verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
                if (photoStore != null && orderItem.line != null && orderItem.orderId != null) {
                    OrderLinePhoto(orderItem.line, orderItem.orderId, photoStore, Modifier.size(AppLayout.thumbnailSize))
                } else {
                    AppPhoto(null, Modifier.size(AppLayout.thumbnailSize))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppLayout.smallGap)) {
                    Text(orderItem.name, style = MaterialTheme.typography.bodyLarge)
                    Text(orderItem.unitPriceLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppLayout.gap), verticalAlignment = Alignment.CenterVertically) {
                    AppCounter(canDecrement = canEdit, canIncrement = orderItem.canIncrease, decrement = { onCartAction(orderItem.lineId, CartAction.DECREASE) }, increment = { onCartAction(orderItem.lineId, CartAction.INCREASE) }) {
                        Box(Modifier.widthIn(min = AppLayout.controlHeight).heightIn(min = AppLayout.controlHeight), contentAlignment = Alignment.Center) {
                            Text((orderItem.line?.qty ?: 1).toString(), Modifier.semantics { contentDescription = "${orderItem.name} quantity" }, style = AppTypography.quantity)
                        }
                    }
                    IconButton({ onCartAction(orderItem.lineId, CartAction.REMOVE) }, enabled = canEdit) { AppIcon(R.drawable.phosphor_trash, description = "Remove ${orderItem.name}") }
                }
                Box(Modifier.heightIn(min = AppLayout.controlHeight), contentAlignment = Alignment.CenterEnd) { Text(orderItem.total) }
            }
            orderItem.shortage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}
