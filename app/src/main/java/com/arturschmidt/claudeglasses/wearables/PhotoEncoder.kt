package com.arturschmidt.claudeglasses.wearables

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns a glasses photo into something the Messages API accepts.
 *
 * The glasses deliver HEIC (the SDK's photo types are HEIC and BITMAP), and the API takes only
 * JPEG, PNG, GIF and WebP: sent as-is, the request fails with "Could not process image". Android
 * decodes HEIC natively, so this decodes, scales the long edge down to [MAX_EDGE_PX] (the size
 * Claude works with anyway; larger only costs tokens and upload time) and re-encodes as JPEG.
 */
object PhotoEncoder {

  /** JPEG bytes, or null when the data cannot be decoded as an image at all. */
  fun toJpeg(photo: ByteArray): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(photo, 0, photo.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      Log.w(TAG, "Photo is not a decodable image (${photo.size} bytes)")
      return null
    }

    val decoded =
        BitmapFactory.decodeByteArray(
            photo,
            0,
            photo.size,
            BitmapFactory.Options().apply {
              inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
            }) ?: return null

    val scaled = scaleDown(decoded)
    return ByteArrayOutputStream().use { out ->
      scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
      if (scaled !== decoded) scaled.recycle()
      decoded.recycle()
      out.toByteArray()
    }
  }

  /** Largest power-of-two step that keeps the long edge at or above [MAX_EDGE_PX]. */
  private fun sampleSizeFor(width: Int, height: Int): Int {
    var sample = 1
    while (max(width, height) / (sample * 2) >= MAX_EDGE_PX) sample *= 2
    return sample
  }

  private fun scaleDown(bitmap: Bitmap): Bitmap {
    val longEdge = max(bitmap.width, bitmap.height)
    if (longEdge <= MAX_EDGE_PX) return bitmap
    val ratio = MAX_EDGE_PX.toFloat() / longEdge
    return Bitmap.createScaledBitmap(
        bitmap, (bitmap.width * ratio).roundToInt(), (bitmap.height * ratio).roundToInt(), true)
  }

  private const val TAG = "PhotoEncoder"
  private const val MAX_EDGE_PX = 1568
  private const val JPEG_QUALITY = 85
}
