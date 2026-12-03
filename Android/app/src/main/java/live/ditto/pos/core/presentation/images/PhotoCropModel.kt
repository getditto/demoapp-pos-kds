package live.ditto.pos.core.presentation.images

import live.ditto.pos.core.data.images.SquarePhotoCrop
import kotlin.math.roundToInt

data class PhotoCropModel(val width: Double, val height: Double, val crop: SquarePhotoCrop = SquarePhotoCrop()) {
    val zoomLabel: String get() = "Zoom ${(crop.zoom * 100).roundToInt()}%"
    val canZoomOut: Boolean get() = crop.zoom > 1
    val canZoomIn: Boolean get() = crop.zoom < MAXIMUM_ZOOM

    fun adjusted(panX: Double = 0.0, panY: Double = 0.0, viewport: Double, zoom: Double = 1.0): PhotoCropModel {
        if (width <= 0 || height <= 0 || viewport <= 0 || !panX.isFinite() || !panY.isFinite() || !zoom.isFinite() || zoom <= 0) return this
        val sourceSide = minOf(width, height) / crop.zoom
        val newZoom = (crop.zoom * zoom).coerceIn(1.0, MAXIMUM_ZOOM)
        val halfSide = minOf(width, height) / newZoom / 2
        val centerX = crop.centerX * width - panX / viewport * sourceSide
        val centerY = crop.centerY * height - panY / viewport * sourceSide
        return copy(crop = SquarePhotoCrop(centerX.coerceIn(halfSide, width - halfSide) / width, centerY.coerceIn(halfSide, height - halfSide) / height, newZoom))
    }

    fun imageScale(viewport: Double): Double = viewport / minOf(width, height) * crop.zoom
    fun offsetX(viewport: Double): Double = (0.5 - crop.centerX) * width * imageScale(viewport)
    fun offsetY(viewport: Double): Double = (0.5 - crop.centerY) * height * imageScale(viewport)

    fun imageFrame(viewport: Double): PhotoCropFrame {
        val scale = imageScale(viewport)
        val imageWidth = width * scale
        val imageHeight = height * scale
        return PhotoCropFrame((viewport - imageWidth) / 2 + offsetX(viewport), (viewport - imageHeight) / 2 + offsetY(viewport), imageWidth, imageHeight)
    }

    companion object {
        const val MAXIMUM_ZOOM = 8.0
        const val ZOOM_STEP = 1.25
    }
}

data class PhotoCropFrame(val left: Double, val top: Double, val width: Double, val height: Double)
