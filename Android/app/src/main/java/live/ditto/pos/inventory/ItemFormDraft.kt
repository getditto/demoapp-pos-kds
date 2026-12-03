package live.ditto.pos.inventory

import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.data.SaleItemMetadata
import live.ditto.pos.core.presentation.images.ItemPhotoDraft
import java.text.DecimalFormatSymbols

data class ItemFormDraft(
    val id: DocumentID,
    val name: String = "",
    val price: String = "",
    val quantity: String = "0",
    val photo: ItemPhotoDraft = ItemPhotoDraft(),
    val quantityWasEdited: Boolean = false
) {
    constructor(item: SaleItem) : this(item.documentId, item.name, ItemPriceInput.text(item.price), item.quantity.toString(), ItemPhotoDraft(original = item.image))

    fun hasChanges(original: ItemFormDraft): Boolean =
        metadata != original.metadata || quantityWasEdited || photo.selected != null || (photo.isRemoved && original.photo.original != null)

    fun withPriceInput(text: String): ItemFormDraft =
        if (ItemPriceInput.acceptsInput(text)) copy(price = text) else this

    fun withQuantityInput(text: String): ItemFormDraft =
        if (text != quantity && QuantityEdit(id, quantity).acceptsInput(text)) copy(quantity = text, quantityWasEdited = true) else this

    val metadata: SaleItemMetadata? get() {
        if (nameError != null) return null
        return ItemPriceInput.cents(price)?.let { SaleItemMetadata(id, name.trim(), Price(it)) }
    }
    val nameError: String? get() = if (name.trim().isEmpty()) "Enter an item name." else null
    val priceError: String? get() = if (ItemPriceInput.cents(price) == null) "Enter a USD price of 0 or more, with up to two decimal places." else null
    val quantityError: String? get() = QuantityEdit(id, quantity).error
    val payload: SaleItemCreation? get() {
        val metadata = metadata ?: return null
        val count = QuantityEdit(id, quantity).value ?: return null
        return SaleItemCreation(metadata, count)
    }
}

object ItemPriceInput {
    private val currentDecimalSeparator: Char get() = DecimalFormatSymbols.getInstance().decimalSeparator
    private val decimalInput = Regex("[0-9]*(\\.[0-9]{0,2})?")
    private val maximumCents = Long.MAX_VALUE.toBigDecimal()

    fun text(price: Price): String = "${price.amount / 100}${currentDecimalSeparator}${(price.amount % 100).toString().padStart(2, '0')}"

    fun acceptsInput(text: String, decimalSeparator: Char = currentDecimalSeparator): Boolean =
        decimalInput.matches(text.replace(decimalSeparator, '.'))

    fun cents(text: String, decimalSeparator: Char = currentDecimalSeparator): Long? {
        val dollars = text.replace(decimalSeparator, '.').toBigDecimalOrNull() ?: return null
        val cents = dollars * 100.toBigDecimal()
        return cents.takeIf { it.signum() >= 0 && it <= maximumCents }?.toLong()
    }
}

data class ItemFormState(val draft: ItemFormDraft, val kind: ItemFormKind = ItemFormKind.CREATE, val showValidation: Boolean = false, val isSubmitting: Boolean = false, val isFinished: Boolean = false) {
    val presentation: ItemFormPresentation get() = ItemFormPresentation(draft, kind, showValidation, isSubmitting)
}
