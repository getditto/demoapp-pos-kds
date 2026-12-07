package live.ditto.pos.inventory

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.data.images.PreparedPhoto
import java.util.UUID

class ItemCreationModel(
    locationId: String,
    private val currentLocation: () -> String?,
    private val create: suspend (SaleItemCreation, PreparedPhoto?) -> Unit
) {
    private val id = DocumentID(UUID.randomUUID().toString(), locationId)
    private val mutableState = MutableStateFlow(ItemFormState(ItemFormDraft(id)))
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
        mutableState.value = current.copy(showValidation = true)
        val payload = current.draft.payload ?: return false
        mutableState.value = state.value.copy(isSubmitting = true)
        try {
            create(payload, current.draft.photo.selected)
            mutableState.value = state.value.copy(isFinished = true)
            return true
        } finally {
            mutableState.value = state.value.copy(isSubmitting = false)
        }
    }
}
