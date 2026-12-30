package app.astronium.mobile.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Content-addressed JPEG storage for diary photos. Images have their EXIF
 * orientation applied, are downscaled to at most 1600 px and recompressed at
 * JPEG quality 82 before hashing.
 */
object PhotoStore {
    const val MAX_EDGE = 1600
    private const val JPEG_QUALITY = 82

    fun photosDir(context: Context): File =
        File(context.filesDir, "photos").apply { mkdirs() }

    fun photoFile(context: Context, hash: String): File =
        File(photosDir(context), "$hash.jpg")

    fun exists(context: Context, hash: String): Boolean = photoFile(context, hash).exists()

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun importFromUri(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: error("No se pudo abrir la foto.")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            error("El archivo elegido no es una imagen válida.")
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("No se pudo decodificar la foto.")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val longEdge = maxOf(decoded.width, decoded.height)
        var working = decoded
        if (longEdge > MAX_EDGE) {
            val scale = MAX_EDGE.toFloat() / longEdge
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (scaled !== decoded) {
                decoded.recycle()
                working = scaled
            }
        }
        val oriented = applyOrientation(working, orientation)
        if (oriented !== working) {
            working.recycle()
            working = oriented
        }
        val output = ByteArrayOutputStream()
        working.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        working.recycle()
        val bytes = output.toByteArray()
        if (bytes.isEmpty()) error("No se pudo comprimir la foto.")
        val hash = sha256(bytes)
        val target = photoFile(context, hash)
        if (!target.exists()) {
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                temp.delete()
                error("No se pudo guardar la foto.")
            }
        }
        return hash
    }

    internal fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        )
    }

    fun saveBytes(context: Context, expectedHash: String, bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) error("La foto recibida está vacía.")
        val actual = sha256(bytes)
        if (actual != expectedHash) error("El contenido de la foto no coincide con su hash.")
        val target = photoFile(context, expectedHash)
        if (target.exists()) return false
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            temp.delete()
            error("No se pudo guardar la foto recibida.")
        }
        return true
    }
}
