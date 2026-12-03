package live.ditto.pos.core.data.images

sealed interface PhotoEdit {
    data object Keep : PhotoEdit
    data object Remove : PhotoEdit
    data class Replace(val photo: PreparedPhoto) : PhotoEdit
}
