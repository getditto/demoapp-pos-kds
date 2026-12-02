package live.ditto.pos.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import live.ditto.pos.core.presentation.images.ItemPhotoInput
import live.ditto.ui.AppButton
import live.ditto.ui.AppField
import live.ditto.ui.AppLayout
import live.ditto.ui.AppTextInput

@Composable
fun ItemCreationScreen(model: ItemCreationModel, onFinish: () -> Unit, onCancel: (() -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val draft = state.draft
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().imePadding().padding(AppLayout.padding), verticalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
            AppField("Item name", error = if (state.attemptedSave) draft.nameError else null) {
                AppTextInput(draft.name, { text -> model.update { it.copy(name = text) } }, Modifier.semantics { contentDescription = "Item name" }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), enabled = !state.isSubmitting)
            }
            AppField("Price (USD)", error = if (state.attemptedSave) draft.priceError else null) {
                AppTextInput(draft.price, { text -> model.update { it.withPriceInput(text) } }, Modifier.semantics { contentDescription = "Price (USD)" }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), enabled = !state.isSubmitting)
            }
            AppField("Initial quantity", error = if (state.attemptedSave) draft.quantityError else null) {
                AppTextInput(draft.quantity, { text -> model.update { it.withQuantityInput(text) } }, Modifier.semantics { contentDescription = "Initial quantity" }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), onDone = { focus.clearFocus() }, enabled = !state.isSubmitting)
            }
            ItemPhotoInput(draft.photo) { photo -> model.update { it.copy(photo = photo) } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
            if (onCancel != null) AppButton("CANCEL", onCancel, Modifier.weight(1f), enabled = !state.isSubmitting, secondary = true)
            AppButton("CREATE ITEM", {
                focus.clearFocus()
                scope.launch { if (model.submit()) onFinish() }
            }, Modifier.weight(1f), enabled = !state.isSubmitting)
        }
    }
}
