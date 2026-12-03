package live.ditto.pos.core.presentation.images

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.ditto.kotlin.DittoStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import live.ditto.pos.core.data.DocumentID
import live.ditto.pos.core.data.images.PhotoPreparation
import live.ditto.ui.AppIcon
import live.ditto.ui.AppLayout
import live.ditto.ui.AppPhoto
import live.ditto.ui.AppSurface
import live.ditto.ui.AppSurfaceStyle
import live.ditto.ui.R
import java.io.File

@Composable
fun ItemPhotoInput(draft: ItemPhotoDraft, store: DittoStore? = null, owner: DocumentID? = null, onChange: (ItemPhotoDraft) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<PhotoCandidate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val photo = draft.selected
    val reference = draft.reference
    val preview = remember(photo) { photo?.let { BitmapFactory.decodeByteArray(it.data, 0, it.data.size).asImageBitmap() } }

    fun load(uri: Uri, cameraFile: File? = null) {
        scope.launch {
            try {
                candidate = withContext(Dispatchers.IO) {
                    val data = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
                    PhotoCandidate(data, PhotoPreparation.preview(data))
                }
                error = null
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (failure: Exception) {
                error = "This photo could not be opened. Choose another image."
            } finally {
                cameraFile?.delete()
            }
        }
    }

    fun cameraUnavailable(file: File) {
        file.delete()
        cameraPath = null
        error = "Camera is unavailable. Choose a photo or browse files instead."
    }

    val library = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) load(uri) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(uri) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        cameraPath?.let { path ->
            val file = File(path)
            if (success) load(FileProvider.getUriForFile(context, "${context.packageName}.photos", file), file) else file.delete()
        }
        cameraPath = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
        AppSurface(style = AppSurfaceStyle.OUTLINED) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppLayout.mediumGap)) {
                if (reference != null && store != null && owner != null) {
                    ProductPhoto(reference, owner, store, Modifier.size(AppLayout.emptyIconSize))
                } else {
                    AppPhoto(preview, Modifier.size(AppLayout.emptyIconSize))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppLayout.smallGap)) {
                    Text("Photo (optional)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!draft.hasPhoto) Text("No photo", style = MaterialTheme.typography.bodyMedium)
                }
                Box {
                    IconButton(onClick = { menu = true }) { AppIcon(if (!draft.hasPhoto) R.drawable.phosphor_plus else R.drawable.phosphor_pencil_simple, description = if (!draft.hasPhoto) "Add photo" else "Change photo") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Take photo") }, leadingIcon = { AppIcon(R.drawable.phosphor_camera) }, onClick = {
                            menu = false
                            val directory = File(context.cacheDir, "item-photos").apply { mkdirs() }
                            val file = File.createTempFile("capture-", ".jpg", directory)
                            cameraPath = file.path
                            try {
                                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.photos", file))
                            } catch (unavailable: ActivityNotFoundException) {
                                cameraUnavailable(file)
                            } catch (denied: SecurityException) {
                                cameraUnavailable(file)
                            }
                        })
                        DropdownMenuItem(text = { Text("Choose photo") }, leadingIcon = { AppIcon(R.drawable.phosphor_image) }, onClick = {
                            menu = false
                            library.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        DropdownMenuItem(text = { Text("Browse files") }, leadingIcon = { AppIcon(R.drawable.phosphor_folder_open) }, onClick = {
                            menu = false
                            files.launch(arrayOf("image/*"))
                        })
                    }
                }
                if (draft.hasPhoto) IconButton(onClick = { onChange(draft.remove()) }) { AppIcon(R.drawable.phosphor_trash, description = "Remove photo") }
            }
        }
        if (error != null) Text(requireNotNull(error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    candidate?.let { selected ->
        PhotoCropScreen(selected, onUse = {
            onChange(draft.select(it))
            candidate = null
        }, onCancel = { candidate = null })
    }
}
