package live.ditto.pos.pos.presentation.uimodel

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import live.ditto.ui.AppTypography
import live.ditto.ui.AppWindowLayout

class PosLayout(availableWidth: Float) {
    val expanded = AppWindowLayout(availableWidth).expanded
    val totalStyle = if (expanded) AppTypography.styles.titleLarge.copy(fontWeight = FontWeight.Medium) else AppTypography.largeNumber

    companion object {
        private const val MINIMUM_CARD_WIDTH = 160f
        const val ORDER_FRACTION = 0.4f
        val imageHeight = 112.dp
        fun minimumCardWidth(fontScale: Float) = (MINIMUM_CARD_WIDTH * fontScale.coerceAtLeast(1f)).dp
    }
}
