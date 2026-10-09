@file:SuppressLint("ExifInterface") // Platform ExifInterface is fine from API 24; minSdk is 26.

package org.none.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.widget.ImageView
import java.io.File
import kotlin.math.roundToInt

object Images {
    /** Longest side of images stored for buttons. */
    private const val MAX_PX = 1024

    /** Decodes [file] downsampled to at most ~[maxPx] on its longest side, honoring EXIF rotation. */
    fun decode(file: File, maxPx: Int = MAX_PX): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null

        val degrees = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }

    /** Rewrites [file] downscaled and upright, so displaying it later is cheap. Keeps PNG when it has transparency. */
    fun normalize(file: File) {
        val decoded = decode(file) ?: return
        // inSampleSize only halves, so finish the downscale to MAX_PX here.
        val scale = MAX_PX.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale >= 1f) decoded else Bitmap.createScaledBitmap(
            decoded, (decoded.width * scale).roundToInt(), (decoded.height * scale).roundToInt(), true
        )
        val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        file.outputStream().use { bitmap.compress(format, 90, it) }
    }

    fun loadAsset(context: Context, path: String, into: ImageView) {
        into.setImageBitmap(context.assets.open(path).use { BitmapFactory.decodeStream(it) })
    }
}
