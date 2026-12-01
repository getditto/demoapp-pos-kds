package live.ditto.pos.pos.presentation.composables.saleitemgrid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import com.ditto.kotlin.DittoStore
import live.ditto.pos.pos.presentation.uimodel.PosLayout
import live.ditto.pos.pos.presentation.uimodel.SaleItemUiModel
import live.ditto.ui.AppLayout

@Composable
fun SaleItemsGrid(
    saleItems: List<SaleItemUiModel>,
    onSaleItemClicked: (SaleItemUiModel) -> Unit,
    photoStore: DittoStore? = null
) {
    LazyVerticalGrid(
        modifier = Modifier.testTag("menu-grid"),
        columns = GridCells.Adaptive(PosLayout.minimumCardWidth(LocalDensity.current.fontScale)),
        horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap),
        verticalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)
    ) {
        items(saleItems, key = { it.id }) { saleItem ->
            SaleItem(
                saleItemUiModel = saleItem,
                onClick = { onSaleItemClicked(saleItem) },
                photoStore = photoStore
            )
        }
    }
}

@Preview
@Composable
private fun SaleItemsGridPreview() {
    val saleItemsPreviewData = mutableListOf<SaleItemUiModel>().apply {
        repeat(10) {
            add(
                SaleItemUiModel(
                    id = "$it",
                    label = "Burrito #${it + 1}"
                )
            )
        }
    }
    SaleItemsGrid(
        saleItems = saleItemsPreviewData,
        onSaleItemClicked = { }
    )
}
