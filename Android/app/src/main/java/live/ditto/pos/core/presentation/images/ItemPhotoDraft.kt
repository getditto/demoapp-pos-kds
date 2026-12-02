package live.ditto.pos.core.presentation.images

import live.ditto.pos.core.data.images.PhotoEdit
import live.ditto.pos.core.data.images.PhotoReference
import live.ditto.pos.core.data.images.PreparedPhoto

data class ItemPhotoDraft(val original: PhotoReference? = null, val selected: PreparedPhoto? = null, val isRemoved: Boolean = false) {
    val reference: PhotoReference? get() = if (isRemoved || selected != null) null else original
    val hasPhoto: Boolean get() = selected != null || reference != null
    val edit: PhotoEdit get() = selected?.let { PhotoEdit.Replace(it) } ?: if (isRemoved) PhotoEdit.Remove else PhotoEdit.Keep
    fun select(photo: PreparedPhoto) = copy(selected = photo, isRemoved = false)
    fun remove() = copy(selected = null, isRemoved = true)
}
