package com.exory.keyvault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

object IconUtil {
    fun fromUri(ctx: Context, uri: Uri, size: Int = 96): ByteArray? {
        try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= size * 2 && bounds.outHeight / (sample * 2) >= size * 2) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            val side = minOf(bmp.width, bmp.height)
            val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, size, size, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            return out.toByteArray()
        } catch (e: Exception) {
            return null
        }
    }

    fun decode(bytes: ByteArray): ImageBitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}

object FileUtil {
    const val MAX_MB = 5

    fun name(ctx: Context, uri: Uri): String {
        var name = "file"
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) name = n
                }
            }
        } catch (_: Exception) {}
        return name.replace('/', '_').replace('\\', '_')
    }

    fun readBytes(ctx: Context, uri: Uri, max: Int): ByteArray? {
        try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return null
            input.use { s ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = s.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) return null
                }
                return out.toByteArray()
            }
        } catch (e: Exception) {
            return null
        }
    }

    fun read(ctx: Context, uri: Uri): Pair<String, ByteArray>? {
        val data = readBytes(ctx, uri, MAX_MB * 1024 * 1024) ?: return null
        return Pair(name(ctx, uri), data)
    }
}
