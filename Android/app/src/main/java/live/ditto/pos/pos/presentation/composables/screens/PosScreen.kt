package live.ditto.pos.pos.presentation.composables.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ditto.kotlin.DittoStore
import live.ditto.pos.pos.CartAction
import live.ditto.pos.pos.POSViewModel
import live.ditto.pos.pos.PosUiState
import live.ditto.pos.pos.presentation.composables.CurrentOrder
import live.ditto.pos.pos.presentation.composables.saleitemgrid.SaleItemsGrid
import live.ditto.pos.pos.presentation.uimodel.PosLayout
import live.ditto.pos.pos.presentation.uimodel.SaleItemUiModel
import live.ditto.ui.AppButton
import live.ditto.ui.AppEmptyState
import live.ditto.ui.AppEmptyStateStyle
import live.ditto.ui.AppLayout
import live.ditto.ui.AppSurface
import live.ditto.ui.R

@Composable
fun PosScreen(showingCart: Boolean = false, onShowCart: (Boolean) -> Unit = {}, viewModel: POSViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
    PosContent(state, showingCart, onShowCart, viewModel::addItemToCart, viewModel::payForOrder, viewModel::clearItems, viewModel.photoStore, viewModel::changeLine)
}

@Composable
fun PosContent(state: PosUiState, showingCart: Boolean, onShowCart: (Boolean) -> Unit, onAdd: (SaleItemUiModel) -> Unit, onPay: () -> Unit, onClear: () -> Unit, photoStore: DittoStore? = null, onCartAction: (String, CartAction) -> Unit = { _, _ -> }) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = PosLayout(maxWidth.value)
        BackHandler(showingCart && !layout.expanded) { onShowCart(false) }
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            layout.expanded -> Row(Modifier.fillMaxSize().padding(horizontal = AppLayout.padding).padding(bottom = AppLayout.padding), horizontalArrangement = Arrangement.spacedBy(AppLayout.expandedPadding)) {
                Menu(state, onAdd, photoStore, Modifier.weight(1f))
                AppSurface(Modifier.fillMaxWidth(PosLayout.ORDER_FRACTION), contentPadding = androidx.compose.foundation.layout.PaddingValues()) {
                    CurrentOrder(state, layout, onPay, onClear, photoStore, onCartAction)
                }
            }
            showingCart -> CurrentOrder(state, layout, onPay, onClear, photoStore, onCartAction)
            else -> Column(Modifier.fillMaxSize().padding(AppLayout.padding), verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
                Menu(state, onAdd, photoStore, Modifier.weight(1f))
                AppButton(state.cartAction, { onShowCart(true) }, Modifier.fillMaxWidth().testTag("view-cart"), enabled = state.canOpenCart)
            }
        }
    }
}

@Composable
private fun Menu(state: PosUiState, onAdd: (SaleItemUiModel) -> Unit, photoStore: DittoStore?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Menu", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(state.itemCountLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.saleItems.isEmpty()) {
            AppEmptyState("No items yet", "Items for this location will appear here.", R.drawable.phosphor_package, style = AppEmptyStateStyle.LARGE)
        } else {
            SaleItemsGrid(state.saleItems, onAdd, photoStore)
        }
    }
}
