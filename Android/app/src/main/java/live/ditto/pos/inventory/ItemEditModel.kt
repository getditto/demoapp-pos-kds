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
    private val mutableState = MutableStateFlow(ItemFormState(ItemFormDraft(item), kind = ItemFormKind.EDIT))
    val state = mutableState.asStateFlow()

    fun update(transform: (ItemFormDraft) -> ItemFormDraft) {
        if (!state.value.isSubmitting && !state.value.isFinished) mutableState.value = state.value.copy(draft = transform(state.value.draft))
    }
    fun cancel() {
        if (!state.value.isSubmitting) mutableState.value = state.value.copy(isFinished = true)
    }

    suspend fun submit(): Boolean {
        val current = state.value
        if (current.isSubmitting || current.isFinished || current.draft.id != id || currentLocation() != id.locationId) return false
        mutableState.value = current.copy(attemptedSave = true)
        val draft = current.draft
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
