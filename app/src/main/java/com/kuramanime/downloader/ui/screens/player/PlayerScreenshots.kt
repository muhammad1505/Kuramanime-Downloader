package com.kuramanime.downloader.ui.screens.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves the frame that is currently visible in the player.
 *
 * Android 10+ writes through MediaStore so the picture appears in the gallery
 * without a storage permission. Android 8-9 still needs the legacy write grant,
 * which the player asks for at the moment the button is pressed.
 */
internal object PlayerScreenshots {

    private const val ALBUM = "Kuramanime Downloader"
    private val unsafeCharacters = Regex("[^\\p{L}\\p{N}._-]+")

    /** Location shown to the user after a successful capture. */
    const val GALLERY_PATH = "Pictures/Kuramanime Downloader"

    fun save(context: Context, bitmap: Bitmap, title: String): Uri? = runCatching {
        val fileName = fileName(title, System.currentTimeMillis())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(context, bitmap, fileName)
        } else {
            saveInPublicPictures(context, bitmap, fileName)
        }
    }.getOrNull()

    internal fun fileName(title: String, timestamp: Long): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(timestamp))
        val cleaned = title
            .replace(unsafeCharacters, "_")
            .trim('_', '.', '-')
            .take(60)
        return "Kuramanime_${cleaned.ifBlank { "episode" }}_$stamp.png"
    }

    private fun saveWithMediaStore(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, GALLERY_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: error("MediaStore menolak membuat entri screenshot")
        try {
            resolver.openOutputStream(uri)?.use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    error("Frame tidak bisa dikompres menjadi PNG")
                }
            } ?: error("MediaStore tidak membuka aliran keluaran")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            if (resolver.update(uri, values, null, null) <= 0) {
                error("MediaStore tidak menyelesaikan entri screenshot")
            }
            return uri
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private fun saveInPublicPictures(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            ALBUM,
        )
        if (!directory.isDirectory && !directory.mkdirs()) {
            error("Folder $GALLERY_PATH tidak bisa dibuat")
        }
        val file = File(directory, fileName)
        FileOutputStream(file).use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                error("Frame tidak bisa dikompres menjadi PNG")
            }
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(file.absolutePath),
            arrayOf("image/png"),
            null,
        )
        return Uri.fromFile(file)
    }
}
