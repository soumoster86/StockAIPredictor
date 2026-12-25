package com.soumoster.stockai.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.ceil
import kotlin.math.min

const val PROFILE_NAME_MAX = 40

/** A tidy name, or null when nothing was typed. */
fun profileName(typed: String): String? =
    typed.trim().replace(Regex("\\s+"), " ").take(PROFILE_NAME_MAX).trim().ifEmpty { null }

/** Up to two letters for a profile without a photo. */
fun initials(name: String): String {
    val words = name.split(' ').filter { it.isNotBlank() }
    val picked = if (words.size > 1) listOf(words.first(), words.last()) else words
    // A whole code point, so an emoji or a rarer letter is not cut in half.
    return picked.joinToString("") { it.substring(0, it.offsetByCodePoints(0, 1)).uppercase() }
}

fun greetingAt(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Welcome back"
}

private const val PHOTO_SIZE = 320

/** Turns a chosen picture into the small square JPEG kept as the profile photo. */
fun readProfilePhoto(context: Context, uri: Uri): ByteArray {
    val square = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(context, uri) else decodeLegacy(context, uri)
    // JPEG has no transparency, which would come out black.
    val flat = Bitmap.createBitmap(PHOTO_SIZE, PHOTO_SIZE, Bitmap.Config.ARGB_8888)
    Canvas(flat).apply {
        drawColor(Color.WHITE)
        drawBitmap(square, 0f, 0f, null)
    }
    return ByteArrayOutputStream().also { flat.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

/** Turns the picture the right way up by itself, and never loads it at full size. */
@RequiresApi(Build.VERSION_CODES.P)
private fun decode(context: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val scale = PHOTO_SIZE.toDouble() / min(info.size.width, info.size.height)
        val width = ceil(info.size.width * scale).toInt().coerceAtLeast(PHOTO_SIZE)
        val height = ceil(info.size.height * scale).toInt().coerceAtLeast(PHOTO_SIZE)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize(width, height)
        val left = (width - PHOTO_SIZE) / 2
        val top = (height - PHOTO_SIZE) / 2
        decoder.crop = Rect(left, top, left + PHOTO_SIZE, top + PHOTO_SIZE)
    }

private fun decodeLegacy(context: Context, uri: Uri): Bitmap {
    fun <T> open(block: (InputStream) -> T): T =
        context.contentResolver.openInputStream(uri)?.use(block) ?: throw IOException("No picture")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open { BitmapFactory.decodeStream(it, null, bounds) }
    val options = BitmapFactory.Options().apply {
        inSampleSize = (min(bounds.outWidth, bounds.outHeight) / PHOTO_SIZE).coerceAtLeast(1)
    }
    val bitmap = open { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("Not a picture")
    return ThumbnailUtils.extractThumbnail(bitmap, PHOTO_SIZE, PHOTO_SIZE)
}
