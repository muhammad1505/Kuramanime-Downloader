package com.kuramanime.downloader.downloader

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Menentukan lokasi berkas unduhan.
 *
 * Folder default sekarang berada di penyimpanan publik `Download/Kuramanime`
 * agar mudah dibuka dari pengelola berkas atau galeri. Android 10 ke atas
 * memakai MediaStore (tanpa izin penyimpanan), sedangkan Android 8–9 menulis
 * langsung ke folder publik dengan izin tulis lama. Folder pilihan pengguna
 * (SAF) tetap dipakai bila tersedia.
 */
class DownloadStorage(private val context: Context) {

    data class Target(
        val fileUri: String,
        val displayPath: String,
        val existingBytes: Long,
        val isSaf: Boolean,
        val isMediaStore: Boolean = false
    )

    fun target(folderUri: String?, fileName: String): Target {
        val tree = folderUri
            ?.takeIf { it.startsWith("content://") }
            ?.let(Uri::parse)
        if (tree != null) {
            return safTarget(tree, fileName)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { mediaStoreTarget(fileName) }
                .getOrElse { appTarget(fileName) }
        } else {
            runCatching { legacyTarget(fileName) }
                .getOrElse { appTarget(fileName) }
        }
    }

    /**
     * Ruang kosong pada volume folder tujuan, atau null bila tidak bisa diketahui.
     * SAF tidak menyediakan informasi kapasitas lewat DocumentsContract, jadi
     * pemeriksaan ruang hanya dilakukan untuk folder publik/aplikasi.
     */
    fun availableBytes(folderUri: String?): Long? {
        if (folderUri != null && folderUri.startsWith("content://")) {
            return null
        }
        val path = runCatching { Environment.getExternalStorageDirectory().absolutePath }
            .getOrNull() ?: return null
        return runCatching { StatFs(path).availableBytes }.getOrNull()
    }

    fun openForAppend(target: Target): OutputStream = when {
        target.isSaf -> openSaf(target, "wa")
        target.isMediaStore -> openMediaStore(target, append = true)
        else -> FileOutputStream(File(target.fileUri), true)
    }

    fun reset(target: Target): OutputStream = when {
        target.isSaf -> openSaf(target, "wt")
        target.isMediaStore -> openMediaStore(target, append = false)
        else -> FileOutputStream(File(target.fileUri), false)
    }

    /**
     * Menyelesaikan entri MediaStore (melepas status pending) atau memindai
     * berkas lama supaya langsung muncul di galeri/pengelola berkas.
     */
    fun finish(target: Target) {
        if (target.isMediaStore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            runCatching {
                context.contentResolver.update(Uri.parse(target.fileUri), values, null, null)
            }
            return
        }
        if (!target.isSaf) {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(target.fileUri),
                null,
                null
            )
        }
    }

    fun delete(target: Target) {
        when {
            target.isSaf -> runCatching {
                DocumentsContract.deleteDocument(
                    context.contentResolver,
                    Uri.parse(target.fileUri)
                )
            }
            target.isMediaStore -> runCatching {
                context.contentResolver.delete(Uri.parse(target.fileUri), null, null)
            }
            else -> runCatching { File(target.fileUri).delete() }
        }
    }

    /**
     * URI berkas selesai yang bisa dibuka pemutar. Tidak membuat berkas baru;
     * bila berkas sudah dipindahkan atau dihapus pengguna, hasilnya null.
     */
    fun findFileUri(folderUri: String?, fileName: String): String? {
        if (fileName.isBlank()) {
            return null
        }
        val tree = folderUri
            ?.takeIf { it.startsWith("content://") }
            ?.let(Uri::parse)
        if (tree != null) {
            return runCatching { safFileUri(tree, fileName) }.getOrNull()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            findMediaStoreTarget(fileName)?.let { return it.fileUri }
        } else {
            val public = File(publicDirectory(), fileName)
            if (public.isFile) {
                return Uri.fromFile(public).toString()
            }
        }
        val appFile = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?.let { File(it, fileName) }
        if (appFile?.isFile == true) {
            return Uri.fromFile(appFile).toString()
        }
        return null
    }

    private fun safFileUri(tree: Uri, fileName: String): String? {
        val parentId = DocumentsContract.getTreeDocumentId(tree)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        context.contentResolver.query(
            childrenUri,
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == fileName) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
                        .toString()
                }
            }
        }
        return null
    }

    fun delete(folderUri: String?, fileName: String) {
        if (fileName.isBlank()) {
            return
        }
        if (folderUri != null && folderUri.startsWith("content://")) {
            runCatching { delete(target(folderUri, fileName)) }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val found = findMediaStoreTarget(fileName)
            if (found != null) {
                delete(found)
                return
            }
        }
        // Folder publik dan folder cadangan aplikasi dibersihkan sekaligus;
        // unduhan bisa berpindah ke cadangan saat MediaStore menolak entri.
        runCatching { File(publicDirectory(), fileName).delete() }
        runCatching {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?.let { File(it, fileName).delete() }
        }
    }

    private fun openSaf(target: Target, mode: String): OutputStream {
        val uri = Uri.parse(target.fileUri)
        return context.contentResolver.openOutputStream(uri, mode)
            ?: throw IOException("Folder unduhan tidak dapat ditulis.")
    }

    private fun openMediaStore(target: Target, append: Boolean): OutputStream {
        val uri = Uri.parse(target.fileUri)
        val mode = if (append) "wa" else "wt"
        return context.contentResolver.openOutputStream(uri, mode)
            ?: throw IOException("Berkas unduhan tidak dapat dibuka.")
    }

    private fun publicDirectory(): File =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            DEFAULT_FOLDER_NAME
        )

    private fun legacyTarget(fileName: String): Target {
        val directory = publicDirectory()
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Folder $DEFAULT_DISPLAY_PATH tidak bisa dibuat.")
        }
        if (!directory.canWrite()) {
            throw IOException("Folder $DEFAULT_DISPLAY_PATH tidak bisa ditulis.")
        }
        val file = File(directory, fileName)
        return Target(
            fileUri = file.absolutePath,
            displayPath = "$DEFAULT_DISPLAY_PATH/$fileName",
            existingBytes = if (file.exists()) file.length() else 0L,
            isSaf = false
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun mediaStoreTarget(fileName: String): Target {
        findMediaStoreTarget(fileName)?.let { return it }

        val relativePath = "$DEFAULT_DISPLAY_PATH/"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeTypeOf(fileName))
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            values
        ) ?: throw IOException("MediaStore menolak membuat berkas unduhan.")

        return Target(
            fileUri = uri.toString(),
            displayPath = "$DEFAULT_DISPLAY_PATH/$fileName",
            existingBytes = 0L,
            isSaf = false,
            isMediaStore = true
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun findMediaStoreTarget(fileName: String): Target? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null
        }
        val relativePath = "$DEFAULT_DISPLAY_PATH/"
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.SIZE
        )
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND " +
            "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?)"
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            arrayOf(fileName, relativePath, relativePath.trimEnd('/')),
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                return null
            }
            val id = cursor.getLong(0)
            val queriedSize = if (cursor.isNull(1)) 0L else cursor.getLong(1)
            val uri = ContentUris.withAppendedId(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                id
            )
            // MediaStore kadang belum memperbarui kolom SIZE untuk entri yang
            // masih pending; ukuran nyata dari file descriptor lebih akurat
            // untuk melanjutkan unduhan yang terputus.
            val actualSize = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
            }.getOrNull()?.takeIf { it > 0L }
            return Target(
                fileUri = uri.toString(),
                displayPath = "$DEFAULT_DISPLAY_PATH/$fileName",
                existingBytes = actualSize ?: queriedSize,
                isSaf = false,
                isMediaStore = true
            )
        }
        return null
    }

    private fun appTarget(fileName: String): Target {
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val file = File(directory, fileName)
        return Target(
            fileUri = file.absolutePath,
            displayPath = file.absolutePath,
            existingBytes = if (file.exists()) file.length() else 0L,
            isSaf = false
        )
    }

    private fun safTarget(tree: Uri, fileName: String): Target {
        val resolver = context.contentResolver
        val parentId = DocumentsContract.getTreeDocumentId(tree)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)

        var documentId: String? = null
        var size = 0L
        resolver.query(
            childrenUri,
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == fileName) {
                    documentId = cursor.getString(0)
                    size = if (cursor.isNull(2)) 0L else cursor.getLong(2)
                    break
                }
            }
        }

        val documentUri = documentId?.let { id ->
            DocumentsContract.buildDocumentUriUsingTree(tree, id)
        } ?: DocumentsContract.createDocument(
            resolver,
            tree,
            "application/octet-stream",
            fileName
        ) ?: throw IOException("Nama berkas ditolak oleh folder unduhan.")

        return Target(
            fileUri = documentUri.toString(),
            displayPath = documentUri.toString(),
            existingBytes = size,
            isSaf = true
        )
    }

    private fun mimeTypeOf(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "m4v" -> "video/x-m4v"
            "ts" -> "video/mp2t"
            else -> MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(extension)
                ?: "application/octet-stream"
        }
    }

    companion object {
        const val DEFAULT_FOLDER_NAME = "Kuramanime"
        const val DEFAULT_DISPLAY_PATH = "Download/$DEFAULT_FOLDER_NAME"
    }
}
