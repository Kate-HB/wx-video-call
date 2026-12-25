package com.forolderr.wxvideo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object AvatarStore {
    private const val SIZE = 512
    private const val DIR = "avatars"

    private fun key(contact: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(contact.toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }

    private fun file(context: Context, contact: String): File =
        File(File(context.filesDir, DIR).apply { mkdirs() }, key(contact) + ".jpg")

    fun has(context: Context, contact: String): Boolean = file(context, contact).isFile

    fun load(context: Context, contact: String): Bitmap? {
        val f = file(context, contact)
        if (!f.isFile) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun save(context: Context, contact: String, uri: Uri): Boolean {
        val decoded = runCatching { decode(context, uri) }.getOrNull() ?: return false
        val square = centerCrop(decoded)
        val scaled = if (square.width == SIZE && square.height == SIZE) square
        else Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        return runCatching {
            FileOutputStream(file(context, contact)).use {
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, it)
            }
        }.isSuccess
    }

    private fun sampleSize(w: Int, h: Int): Int {
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= SIZE * 2) sample *= 2
        return sample
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = sampleSize(bounds.outWidth, bounds.outHeight)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sample)
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        val orientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        return rotate(bmp, orientation)
    }

    private fun rotate(src: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return src
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    private fun centerCrop(src: Bitmap): Bitmap {
        val side = minOf(src.width, src.height)
        if (side == src.width && side == src.height) return src
        return Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
    }
}
