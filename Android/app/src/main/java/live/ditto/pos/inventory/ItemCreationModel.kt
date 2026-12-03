package live.ditto.pos.inventory

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.data.SaleItemMetadata
import live.ditto.pos.core.data.images.PreparedPhoto
import java.text.DecimalFormatSymbols
import java.util.UUID

data class NewItemDraft(
    val id: DocumentID,
    val name: String = "",
    val price: String = "",
    val quantity: String = "0",
    val photo: PreparedPhoto? = null
) {
    fun withPriceInput(text: String): NewItemDraft =
        if (ItemPriceInput.acceptsInput(text)) copy(price = text) else this

    fun withQuantityInput(text: String): NewItemDraft =
        if (QuantityEdit(id, quantity).acceptsInput(text)) copy(quantity = text) else this

    val nameError: String? get() = if (name.trim().isEmpty()) "Enter an item name." else null
    val priceError: String? get() = if (ItemPriceInput.cents(price) == null) "Enter a USD price of 0 or more, with up to two decimal places." else null
    val quantityError: String? get() = QuantityEdit(id, quantity).error
    val payload: SaleItemCreation? get() {
        if (nameError != null) return null
        val cents = ItemPriceInput.cents(price) ?: return null
        val count = QuantityEdit(id, quantity).value ?: return null
        return SaleItemCreation(SaleItemMetadata(id, name.trim(), Price(cents)), count)
    }
}

object ItemPriceInput {
    private val currentDecimalSeparator: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator
    private val decimalInput = Regex("[0-9]*(\\.[0-9]{0,2})?")
    private val maximumCents = Long.MAX_VALUE.toBigDecimal()

    fun acceptsInput(text: String, decimalSeparator: Char = currentDecimalSeparator): Boolean =
        decimalInput.matches(text.replace(decimalSeparator, '.'))

    fun cents(text: String, decimalSeparator: Char = currentDecimalSeparator): Long? {
        val dollars = text.replace(decimalSeparator, '.').toBigDecimalOrNull() ?: return null
        val cents = dollars * 100.toBigDecimal()
        return cents.takeIf { it.signum() >= 0 && it <= maximumCents }?.toLong()
    }
}

data class ItemCreationState(val draft: NewItemDraft, val attemptedSave: Boolean = false, val isSubmitting: Boolean = false, val isFinished: Boolean = false)

class ItemCreationModel(
    locationId: String,
    private val currentLocation: () -> String?,
    private val create: suspend (SaleItemCreation, PreparedPhoto?) -> Unit
) {
    private val mutableState = MutableStateFlow(ItemCreationState(NewItemDraft(DocumentID(UUID.randomUUID().toString(), locationId))))
    val state = mutableState.asStateFlow()

    fun update(transform: (NewItemDraft) -> NewItemDraft) {
        if (!state.value.isSubmitting && !state.value.isFinished) mutableState.value = state.value.copy(draft = transform(state.value.draft))
    }

    fun cancel() {
        if (!state.value.isSubmitting) mutableState.value = state.value.copy(isFinished = true)
    }

    suspend fun submit(): Boolean {
        val current = state.value
        if (current.isSubmitting || current.isFinished || currentLocation() != current.draft.id.locationId) return false
        mutableState.value = current.copy(attemptedSave = true)
        val payload = current.draft.payload ?: return false
        mutableState.value = state.value.copy(isSubmitting = true)
        try {
            create(payload, current.draft.photo)
            mutableState.value = state.value.copy(isFinished = true)
            return true
        } finally {
            mutableState.value = state.value.copy(isSubmitting = false)
        }
    }
}
