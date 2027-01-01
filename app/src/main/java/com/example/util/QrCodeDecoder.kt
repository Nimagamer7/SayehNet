package com.example.util

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

object QrCodeDecoder {

    private val decodeHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8"
    )

    fun decodeFromImageProxy(imageProxy: ImageProxy): String? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val width = imageProxy.width
        val height = imageProxy.height
        if (width <= 0 || height <= 0) return null

        val yBytes = ByteArray(buffer.remaining())
        buffer.get(yBytes)

        // Strip row padding when rowStride > width so ZXing reads clean luminance rows.
        val packed = if (rowStride == width) {
            yBytes
        } else {
            val out = ByteArray(width * height)
            for (row in 0 until height) {
                val srcOffset = row * rowStride
                val dstOffset = row * width
                val copyLen = minOf(width, yBytes.size - srcOffset)
                if (copyLen > 0) {
                    System.arraycopy(yBytes, srcOffset, out, dstOffset, copyLen)
                }
            }
            out
        }

        val source = PlanarYUVLuminanceSource(
            packed,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )
        return decodeWithFallback(source)
    }

    fun decodeFromUri(context: Context, uri: Uri): String? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
        }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        if (maxDim <= 0) return null

        var sampleSize = 1
        while (maxDim / sampleSize > 1600) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull() ?: return null

        return try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            decodeWithFallback(source)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeWithFallback(source: com.google.zxing.LuminanceSource): String? {
        val reader = MultiFormatReader().apply { setHints(decodeHints) }
        val hybrid = BinaryBitmap(HybridBinarizer(source))
        runCatching { reader.decodeWithState(hybrid).text }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        reader.reset()
        val global = BinaryBitmap(GlobalHistogramBinarizer(source))
        return runCatching { reader.decodeWithState(global).text }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }
}
