package live.ditto.pos.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import live.ditto.ui.AppButton
import live.ditto.ui.AppLayout

@Composable
fun ItemCreationScreen(model: ItemCreationModel, onFinish: () -> Unit, onCancel: (() -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().imePadding().padding(AppLayout.padding), verticalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
        ItemFormFields(state.presentation, { draft -> model.update { draft } }, Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
            if (onCancel != null) AppButton("CANCEL", onCancel, Modifier.weight(1f), enabled = !state.isSubmitting, secondary = true)
            AppButton(state.presentation.action, {
                focus.clearFocus()
                scope.launch { if (model.submit()) onFinish() }
            }, Modifier.weight(1f), enabled = !state.isSubmitting)
        }
    }
}
