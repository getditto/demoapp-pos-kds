package live.ditto.pos.core.data.images

import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.Price
import live.ditto.pos.core.data.SaleItemCreation
import live.ditto.pos.core.data.SaleItemMetadata
import live.ditto.pos.core.data.TestDitto
import live.ditto.pos.core.presentation.images.PhotoImageCache
import live.ditto.pos.core.presentation.images.PhotoLoader
import live.ditto.pos.core.presentation.images.ProductPhoto
import live.ditto.pos.pos.presentation.composables.saleitemgrid.SaleItemsGrid
import live.ditto.pos.pos.presentation.uimodel.SaleItemUiModel
import live.ditto.ui.BrandTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

class ProductPhotoTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun catalogPhotoArrivalKeepsCardAndFollowingRowPositions() = runBlocking {
        TestDitto.withInstance {
            val id = DocumentID("burger", "A")
            val repository = catalog()
            repository.create(SaleItemCreation(SaleItemMetadata(id, "Burger", Price(850)), 20))
            repository.create(SaleItemCreation(SaleItemMetadata(DocumentID("pie", "A"), "Pie", Price(450)), 20))
            compose.setContent {
                val items by remember(repository) { repository.observeLocationSaleItems(id.locationId) }.collectAsState(initial = emptyList())
                BrandTheme(darkTheme = false) {
                    Box(Modifier.size(width = 160.dp, height = 420.dp).testTag("catalog")) {
                        SaleItemsGrid(items.map(SaleItemUiModel::from), onSaleItemClicked = {}, photoStore = ditto.store)
                    }
                }
            }
            compose.waitUntil { compose.onAllNodes(androidx.compose.ui.test.hasText("Pie")).fetchSemanticsNodes().isNotEmpty() }
            val initialCard = compose.onNodeWithText("Burger").fetchSemanticsNode().boundsInRoot
            val initialFollowingRow = compose.onNodeWithText("Pie").fetchSemanticsNode().boundsInRoot
            PhotoAttachments.importPhoto(PhotoTestImages.png(Color.RED), "image/png", ditto.store).use { photo ->
                PhotoAttachments.replace(photo, id, ditto.store)
                compose.waitUntil(5_000) {
                    val pixels = compose.onNodeWithTag("product-photo-burger", useUnmergedTree = true).captureToImage().toPixelMap()
                    val pixel = pixels[pixels.width / 2, pixels.height / 2]
                    pixel.red > 0.99f && pixel.green < 0.01f && pixel.blue < 0.01f
                }
                assertEquals(initialCard, compose.onNodeWithText("Burger").fetchSemanticsNode().boundsInRoot)
                assertEquals(initialFollowingRow, compose.onNodeWithText("Pie").fetchSemanticsNode().boundsInRoot)
            }
        }
    }

    @Test
    fun completedAttachmentRendersWithoutAnotherParentUpdate() = runBlocking {
        TestDitto.withInstance {
            val id = DocumentID("coffee", "A")
            val repository = catalog()
            repository.create(SaleItemCreation(SaleItemMetadata(id, "Coffee", Price(199)), 2))
            PhotoAttachments.importPhoto(PhotoTestImages.png(Color.RED, 63, 63), "image/png", ditto.store).use { imported ->
                PhotoAttachments.replace(imported, id, ditto.store)
                val reference = repository.observeLocationSaleItems(id.locationId).first { it.singleOrNull()?.image != null }.single().image
                compose.setContent {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ProductPhoto(reference, id, ditto.store, Modifier.size(56.dp).testTag("photo"))
                    }
                }
                compose.waitUntil(5_000) {
                    val pixels = compose.onNodeWithTag("photo").captureToImage().toPixelMap()
                    val pixel = pixels[pixels.width / 2, pixels.height / 2]
                    pixel.red > 0.99f && pixel.green < 0.01f && pixel.blue < 0.01f
                }
                val pixels = compose.onNodeWithTag("photo").captureToImage().toPixelMap()
                assertEquals(androidx.compose.ui.graphics.Color.Red, pixels[pixels.width / 2, pixels.height / 2])
            }
        }
    }

    @Test
    fun observedCatalogDrivesPhotoViewReplacementReuseRemovalAndVisibility() = runBlocking {
        TestDitto.withInstance {
            val id = DocumentID("coffee", "A")
            val repository = catalog()
            repository.create(SaleItemCreation(SaleItemMetadata(id, "Coffee", Price(199)), 2))
            val requests = CopyOnWriteArrayList<PhotoReference>()
            val canceled = CopyOnWriteArrayList<Int>()
            val observedQuantity = AtomicLong()
            var visible by mutableStateOf(true)
            var owner by mutableStateOf(id)
            compose.setContent {
                val scope = rememberCoroutineScope()
                val loader = remember {
                    PhotoLoader(scope, PhotoImageCache()) { reference ->
                        val index = requests.size
                        requests.add(reference)
                        try {
                            awaitCancellation()
                        } finally {
                            canceled.add(index)
                        }
                    }
                }
                if (visible) {
                    val items by remember(repository) { repository.observeLocationSaleItems(id.locationId) }.collectAsState(initial = emptyList())
                    SideEffect { observedQuantity.set(items.firstOrNull()?.quantity ?: 0) }
                    ProductPhoto(items.firstOrNull()?.image, owner, loader, Modifier.size(40.dp))
                }
            }
            PhotoAttachments.importPhoto(PhotoTestImages.png(Color.RED), "image/png", ditto.store).use { originalAttachment ->
                PhotoAttachments.importPhoto(PhotoTestImages.png(Color.BLUE), "image/png", ditto.store).use { replacementAttachment ->
                    PhotoAttachments.replace(originalAttachment, id, ditto.store)
                    compose.waitUntil { requests.size == 1 }
                    assertEquals(originalAttachment.id, requests.first().id)
                    repository.increment(1, id)
                    compose.waitUntil { observedQuantity.get() == 3L }
                    assertEquals(1, requests.size)
                    PhotoAttachments.replace(replacementAttachment, id, ditto.store)
                    compose.waitUntil { requests.size == 2 }
                    assertEquals(replacementAttachment.id, requests.last().id)
                    assertEquals(listOf(0), canceled.toList())
                    PhotoAttachments.remove(id, ditto.store)
                    compose.waitUntil { canceled.toList() == listOf(0, 1) }
                    PhotoAttachments.replace(originalAttachment, id, ditto.store)
                    compose.waitUntil { requests.size == 3 }
                    compose.runOnIdle { owner = id.copy(locationId = "B") }
                    compose.waitUntil { requests.size == 4 }
                    assertEquals(listOf(0, 1, 2), canceled.toList())
                    compose.runOnIdle { visible = false }
                    compose.waitUntil { canceled.toList() == listOf(0, 1, 2, 3) }
                    compose.runOnIdle { visible = true }
                    compose.waitUntil { requests.size == 5 }
                    compose.runOnIdle { visible = false }
                    compose.waitUntil { canceled.toList() == listOf(0, 1, 2, 3, 4) }
                }
            }
        }
    }
}
