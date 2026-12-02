package live.ditto.pos.inventory

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.SaleItemEdit

class ItemEditModel(
    item: SaleItem,
    private val currentLocation: () -> String?,
    private val save: suspend (SaleItemEdit) -> Unit,
    private val delete: suspend (DocumentID) -> Unit
) {
    val id = item.documentId
    val originalName = item.name
    private val originalDraft = ItemFormDraft(item)
    private val mutableState = MutableStateFlow(ItemFormState(originalDraft, kind = ItemFormKind.EDIT))
    val state = mutableState.asStateFlow()

    val canSave: Boolean get() {
        val current = state.value
        val draft = current.draft
        return !current.isSubmitting &&
            !current.isFinished &&
            draft.id == id &&
            currentLocation() == id.locationId &&
            draft.hasChanges(originalDraft) &&
            draft.metadata != null &&
            (!draft.quantityWasEdited || draft.quantityError == null)
    }

    fun update(transform: (ItemFormDraft) -> ItemFormDraft) {
        if (state.value.isSubmitting || state.value.isFinished) return
        val draft = transform(state.value.draft)
        mutableState.value = state.value.copy(draft = draft, showValidation = draft.hasChanges(originalDraft))
    }
    fun cancel() {
        if (!state.value.isSubmitting) mutableState.value = state.value.copy(isFinished = true)
    }

    suspend fun submit(): Boolean {
        if (!canSave) return false
        val draft = state.value.draft
        val metadata = draft.metadata ?: return false
        val quantity = if (draft.quantityWasEdited) QuantityEdit(id, draft.quantity).value else null
        if (draft.quantityWasEdited && quantity == null) return false
        val edit = SaleItemEdit(metadata, quantity, draft.photo.edit)
        mutableState.value = state.value.copy(isSubmitting = true)
        try {
            save(edit)
            mutableState.value = state.value.copy(isFinished = true)
            return true
        } finally {
            mutableState.value = state.value.copy(isSubmitting = false)
        }
    }

    suspend fun deleteItem(): Boolean {
        if (state.value.isSubmitting || state.value.isFinished || state.value.draft.id != id || currentLocation() != id.locationId) return false
        mutableState.value = state.value.copy(isSubmitting = true)
        try {
            delete(id)
            mutableState.value = state.value.copy(isFinished = true)
            return true
        } finally {
            mutableState.value = state.value.copy(isSubmitting = false)
        }
    }
}
