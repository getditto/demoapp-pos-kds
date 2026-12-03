package live.ditto.pos.pos.presentation.composables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import live.ditto.pos.pos.PosUiState
import live.ditto.pos.pos.presentation.uimodel.PosLayout
import live.ditto.ui.AppButton
import live.ditto.ui.AppLayout
import live.ditto.ui.AppTextButton

@Composable
fun CheckoutSection(state: PosUiState, layout: PosLayout, onPay: () -> Unit, onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
        FlowRow(Modifier.fillMaxWidth().heightIn(min = AppLayout.contentRowHeight), horizontalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
            Text("Total")
            Text(state.orderTotal, Modifier.weight(1f), style = layout.totalStyle, textAlign = TextAlign.End)
        }
        AppButton(state.payAction, onPay, Modifier.fillMaxWidth(), enabled = state.canCheckout)
        AppTextButton("CLEAR CART", onClear, Modifier.fillMaxWidth(), enabled = state.canCheckout)
    }
}
