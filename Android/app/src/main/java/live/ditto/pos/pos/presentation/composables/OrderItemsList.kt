package live.ditto.pos.pos.presentation.composables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ditto.kotlin.DittoStore
import live.ditto.pos.core.presentation.images.OrderLinePhoto
import live.ditto.pos.pos.presentation.uimodel.OrderItemUiModel
import live.ditto.ui.AppLayout
import live.ditto.ui.AppPhoto
import live.ditto.ui.AppSurface
import live.ditto.ui.AppSurfaceStyle

@Composable
fun ColumnScope.OrderItemsList(orderItems: List<OrderItemUiModel>, photoStore: DittoStore? = null) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
        items(orderItems) { OrderItem(it, photoStore) }
    }
}

@Composable
fun OrderItem(orderItem: OrderItemUiModel, photoStore: DittoStore? = null) {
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
                Text(orderItem.quantityLabel)
                Text(orderItem.total)
            }
        }
    }
}
