package live.ditto.pos.pos.presentation.uimodel

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import live.ditto.pos.core.data.SaleItem
import live.ditto.pos.core.data.images.PhotoReference
import live.ditto.ui.AppLayout

data class SaleItemUiModel(
    val id: String,
    val label: String,
    val priceLabel: String = "$0.00",
    val locationId: String = "",
    val image: PhotoReference? = null,
    val quantity: Long = 0,
    val enabled: Boolean = true
) {
    val opacity: Float get() = if (quantity > 0) 1f else AppLayout.DISABLED_OPACITY
    val availabilityColor: Color
        @Composable get() = if (quantity > 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    val availability: String get() = if (quantity > 0) "$quantity available" else "Out of stock ($quantity available)"

    companion object {
        fun from(saleItem: SaleItem): SaleItemUiModel = SaleItemUiModel(
            id = saleItem.documentId.id,
            label = saleItem.name,
            priceLabel = saleItem.price.formatted(),
            locationId = saleItem.documentId.locationId,
            image = saleItem.image,
            quantity = saleItem.quantity
        )
    }
}
