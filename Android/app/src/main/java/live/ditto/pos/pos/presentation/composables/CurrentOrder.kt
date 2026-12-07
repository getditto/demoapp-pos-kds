package live.ditto.pos.pos.presentation.composables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ditto.kotlin.DittoStore
import live.ditto.pos.pos.CartAction
import live.ditto.pos.pos.PosUiState
import live.ditto.pos.pos.presentation.uimodel.PosLayout
import live.ditto.ui.AppEmptyState
import live.ditto.ui.AppEmptyStateStyle
import live.ditto.ui.AppLayout
import live.ditto.ui.R

@Composable
fun CurrentOrder(state: PosUiState, layout: PosLayout, onPay: () -> Unit, onClear: () -> Unit, photoStore: DittoStore? = null, onCartAction: (String, CartAction) -> Unit = { _, _ -> }) {
    Column(Modifier.fillMaxSize().padding(AppLayout.padding), verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
        Text(state.orderTitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.orderItems.isEmpty()) {
            AppEmptyState("Your cart is empty", "Add items from the menu to start an order.", R.drawable.phosphor_shopping_cart, Modifier.weight(1f), AppEmptyStateStyle.LARGE)
        } else {
            OrderItemsList(state.orderItems, photoStore, state.canEdit, onCartAction)
        }
        CheckoutSection(state, layout, onPay, onClear)
    }
}
