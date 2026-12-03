package live.ditto.pos.core.data.images

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class SquarePhotoCrop(val centerX: Double = 0.5, val centerY: Double = 0.5, val zoom: Double = 1.0) {
    fun rectangle(width: Int, height: Int): PhotoCropRectangle {
        require(width > 0 && height > 0 && centerX.isFinite() && centerY.isFinite() && zoom.isFinite() && zoom >= 1) { "Invalid crop" }
        val side = floor(min(width, height) / zoom).toInt()
        require(side >= 1) { "Crop is smaller than one pixel" }
        val left = floor((centerX * width - side / 2.0).coerceIn(0.0, (width - side).toDouble())).toInt()
        val top = floor((centerY * height - side / 2.0).coerceIn(0.0, (height - side).toDouble())).toInt()
        return PhotoCropRectangle(left, top, side)
    }
}

data class PhotoCropRectangle(val left: Int, val top: Int, val side: Int)
data class PreparedPhoto(val data: ByteArray, val pixelSize: Int, val mimeType: String = "image/jpeg")

object PhotoPreparation {
    private const val MAXIMUM_PREVIEW_PIXELS = 1024
    private const val MAXIMUM_EXPORT_PIXELS = 512
    private const val MAXIMUM_FILE_BYTES = 200 * 1024
    private val jpegQualities = 90 downTo 10 step 5

    fun preview(data: ByteArray): Bitmap = decode(data) { width, height ->
        min(1.0, MAXIMUM_PREVIEW_PIXELS.toDouble() / max(width, height))
    }

    fun prepare(data: ByteArray, crop: SquarePhotoCrop = SquarePhotoCrop()): PreparedPhoto {
        val image = decode(data) { width, height ->
            crop.rectangle(width, height)
            min(1.0, MAXIMUM_EXPORT_PIXELS * crop.zoom / min(width, height))
        }
        try {
            val cropRectangle = crop.rectangle(image.width, image.height)
            val size = min(MAXIMUM_EXPORT_PIXELS, cropRectangle.side)
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            try {
                val source = Rect(cropRectangle.left, cropRectangle.top, cropRectangle.left + cropRectangle.side, cropRectangle.top + cropRectangle.side)
                val destination = Rect(0, 0, size, size)
                Canvas(output).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(image, source, destination, Paint(Paint.FILTER_BITMAP_FLAG))
                }
                return PreparedPhoto(encodeJpeg(output), size)
            } finally {
                output.recycle()
            }
        } finally {
            image.recycle()
        }
    }

    private fun decode(data: ByteArray, scale: (width: Int, height: Int) -> Double): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data))) { decoder, info, _ ->
            val factor = scale(info.size.width, info.size.height)
            decoder.setTargetSize(max(1, ceil(info.size.width * factor).toInt()), max(1, ceil(info.size.height * factor).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    private fun encodeJpeg(image: Bitmap): ByteArray {
        for (quality in jpegQualities) {
            val output = ByteArrayOutputStream()
            check(image.compress(Bitmap.CompressFormat.JPEG, quality, output)) { "Could not encode image" }
            if (output.size() <= MAXIMUM_FILE_BYTES) return output.toByteArray()
        }
        error("Prepared image exceeds the file size limit")
    }
}
