package live.ditto.pos.pos.presentation.composables.saleitemgrid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ditto.kotlin.DittoStore
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.presentation.images.ProductPhoto
import live.ditto.pos.pos.presentation.uimodel.PosLayout
import live.ditto.pos.pos.presentation.uimodel.SaleItemUiModel
import live.ditto.ui.AppColors
import live.ditto.ui.AppIcon
import live.ditto.ui.AppLayout
import live.ditto.ui.AppPhoto
import live.ditto.ui.R

@Composable
fun SaleItem(saleItemUiModel: SaleItemUiModel, onClick: () -> Unit, modifier: Modifier = Modifier, photoStore: DittoStore? = null) {
    Card(
        onClick = onClick,
        enabled = saleItemUiModel.enabled,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Add ${saleItemUiModel.label}, ${saleItemUiModel.priceLabel}" },
        shape = RoundedCornerShape(AppLayout.radius),
        border = BorderStroke(AppLayout.borderWidth, AppColors.subtleBorder),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Box(Modifier.alpha(saleItemUiModel.opacity).fillMaxWidth().height(PosLayout.imageHeight).testTag("product-photo-${saleItemUiModel.id}")) {
            if (photoStore != null) {
                ProductPhoto(saleItemUiModel.image, DocumentID(saleItemUiModel.id, saleItemUiModel.locationId), photoStore, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, cornerRadius = 0.dp)
            } else {
                AppPhoto(null, Modifier.fillMaxSize())
            }
        }
        Column(Modifier.fillMaxWidth().padding(AppLayout.mediumGap), verticalArrangement = Arrangement.spacedBy(AppLayout.smallGap)) {
            Text(saleItemUiModel.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(saleItemUiModel.availability, style = MaterialTheme.typography.bodySmall, color = saleItemUiModel.availabilityColor)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
                Text(saleItemUiModel.priceLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Surface(modifier = Modifier.alpha(saleItemUiModel.opacity), color = AppColors.actionFill, contentColor = AppColors.onAction, shape = RoundedCornerShape(AppLayout.buttonRadius)) {
                    Box(Modifier.size(AppLayout.controlHeight), contentAlignment = Alignment.Center) { AppIcon(R.drawable.phosphor_plus, size = AppLayout.secondaryIconSize) }
                }
            }
        }
    }
}
