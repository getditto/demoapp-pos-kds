package live.ditto.pos.core.presentation.images

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import live.ditto.pos.core.data.images.PhotoPreparation
import live.ditto.pos.core.data.images.PreparedPhoto
import live.ditto.ui.AppButton
import live.ditto.ui.AppIcon
import live.ditto.ui.AppLayout
import live.ditto.ui.AppTextButton
import live.ditto.ui.R
import kotlin.math.roundToInt

data class PhotoCandidate(val data: ByteArray, val preview: Bitmap)

@Composable
fun PhotoCropScreen(candidate: PhotoCandidate, onUse: (PreparedPhoto) -> Unit, onCancel: () -> Unit) {
    var model by remember(candidate) { mutableStateOf(PhotoCropModel(candidate.preview.width.toDouble(), candidate.preview.height.toDouble())) }
    var preparing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = { if (!preparing) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(AppLayout.padding), verticalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
                Text("Crop photo", style = MaterialTheme.typography.titleLarge)
                Text("Drag to reposition. Pinch to zoom.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    val viewport = minOf(constraints.maxWidth, constraints.maxHeight).toDouble()
                    val side = with(LocalDensity.current) { viewport.toFloat().toDp() }
                    Canvas(
                        Modifier.size(side).clipToBounds().pointerInput(candidate, viewport) {
                            detectTransformGestures { _, pan, zoom, _ -> model = model.adjusted(pan.x.toDouble(), pan.y.toDouble(), viewport, zoom.toDouble()) }
                        }
                    ) {
                        val frame = model.imageFrame(viewport)
                        if (frame.width > 0 && frame.height > 0) drawImage(candidate.preview.asImageBitmap(), dstOffset = IntOffset(frame.left.roundToInt(), frame.top.roundToInt()), dstSize = IntSize(frame.width.roundToInt(), frame.height.roundToInt()))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppLayout.padding)) {
                    OutlinedIconButton(onClick = { model = model.adjusted(viewport = 1.0, zoom = 1 / PhotoCropModel.ZOOM_STEP) }, modifier = Modifier.size(AppLayout.controlHeight), enabled = model.canZoomOut && !preparing) { AppIcon(R.drawable.phosphor_minus, description = "Zoom out") }
                    Text(model.zoomLabel, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    OutlinedIconButton(onClick = { model = model.adjusted(viewport = 1.0, zoom = PhotoCropModel.ZOOM_STEP) }, modifier = Modifier.size(AppLayout.controlHeight), enabled = model.canZoomIn && !preparing) { AppIcon(R.drawable.phosphor_plus, description = "Zoom in") }
                }
                AppTextButton("RESET CROP", { model = PhotoCropModel(model.width, model.height) }, Modifier.fillMaxWidth(), enabled = !preparing)
                Text("Square photo", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (error != null) Text(requireNotNull(error), color = MaterialTheme.colorScheme.error)
                AppButton("USE PHOTO", {
                    if (!preparing) {
                        preparing = true
                        val crop = model.crop
                        scope.launch {
                            try {
                                val photo = withContext(Dispatchers.Default) { PhotoPreparation.prepare(candidate.data, crop) }
                                onUse(photo)
                            } catch (canceled: CancellationException) {
                                throw canceled
                            } catch (failure: Exception) {
                                error = "This photo could not be prepared. Try another crop or image."
                            } finally {
                                preparing = false
                            }
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !preparing)
                AppButton("CANCEL", onCancel, Modifier.fillMaxWidth(), enabled = !preparing, secondary = true)
            }
        }
    }
}
