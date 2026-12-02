package live.ditto.pos.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ditto.kotlin.DittoStore
import kotlinx.coroutines.launch
import live.ditto.ui.AppButton
import live.ditto.ui.AppLayout
import live.ditto.ui.AppTextButton

@Composable
fun ItemEditScreen(model: ItemEditModel, photoStore: DittoStore, onFinish: () -> Unit, onCancel: (() -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var confirmsDelete by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding().padding(AppLayout.padding), verticalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
        ItemFormFields(state.presentation, { draft -> model.update { draft } }, Modifier.weight(1f), photoStore)
        Row(horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
            if (onCancel != null) AppButton("CANCEL", onCancel, Modifier.weight(1f), enabled = !state.isSubmitting, secondary = true)
            AppButton(state.presentation.action, {
                focus.clearFocus()
                scope.launch { if (model.submit()) onFinish() }
            }, Modifier.weight(1f), enabled = !state.isSubmitting)
        }
        AppTextButton("DELETE ITEM", { confirmsDelete = true }, enabled = !state.isSubmitting, destructive = true)
    }
    if (confirmsDelete) {
        AlertDialog(
            onDismissRequest = { confirmsDelete = false },
            title = { Text("Delete ${model.originalName}?") },
            text = { Text("This item will be removed from this location.") },
            dismissButton = { AppTextButton("CANCEL", { confirmsDelete = false }) },
            confirmButton = { AppTextButton("DELETE ITEM", { scope.launch { if (model.deleteItem()) onFinish() } }, enabled = !state.isSubmitting, destructive = true) }
        )
    }
}
