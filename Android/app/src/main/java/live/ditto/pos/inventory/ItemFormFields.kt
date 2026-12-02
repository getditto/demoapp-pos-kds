package live.ditto.pos.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.ditto.kotlin.DittoStore
import live.ditto.pos.core.presentation.images.ItemPhotoInput
import live.ditto.ui.AppField
import live.ditto.ui.AppLayout
import live.ditto.ui.AppTextInput

enum class ItemFormKind { CREATE, EDIT }

data class ItemFormPresentation(val draft: ItemFormDraft, val kind: ItemFormKind, val attemptedSave: Boolean, val isSubmitting: Boolean) {
    val title: String get() = if (kind == ItemFormKind.CREATE) "New item" else "Edit item"
    val quantityLabel: String get() = if (kind == ItemFormKind.CREATE) "Initial quantity" else "Quantity"
    val action: String get() = if (kind == ItemFormKind.CREATE) "CREATE ITEM" else "SAVE CHANGES"
    val nameError: String? get() = if (attemptedSave) draft.nameError else null
    val priceError: String? get() = if (attemptedSave) draft.priceError else null
    val quantityError: String? get() = if (attemptedSave && (kind == ItemFormKind.CREATE || draft.quantityWasEdited)) draft.quantityError else null
}

@Composable
fun ItemFormFields(presentation: ItemFormPresentation, onChange: (ItemFormDraft) -> Unit, modifier: Modifier = Modifier, photoStore: DittoStore? = null) {
    val draft = presentation.draft
    val focus = LocalFocusManager.current
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
        AppField("Item name", error = presentation.nameError) {
            AppTextInput(draft.name, { onChange(draft.copy(name = it)) }, Modifier.semantics { contentDescription = "Item name" }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), enabled = !presentation.isSubmitting)
        }
        AppField("Price (USD)", error = presentation.priceError) {
            AppTextInput(draft.price, { onChange(draft.copy(price = it)) }, Modifier.semantics { contentDescription = "Price (USD)" }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), enabled = !presentation.isSubmitting)
        }
        AppField(presentation.quantityLabel, error = presentation.quantityError) {
            AppTextInput(draft.quantity, { onChange(draft.copy(quantity = it, quantityWasEdited = true)) }, Modifier.semantics { contentDescription = presentation.quantityLabel }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), onDone = { focus.clearFocus() }, enabled = !presentation.isSubmitting)
        }
        ItemPhotoInput(draft.photo, photoStore, draft.id) { onChange(draft.copy(photo = it)) }
    }
}
