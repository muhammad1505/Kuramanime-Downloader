package com.kuramanime.downloader.downloader

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Menentukan lokasi berkas unduhan. Folder pilihan pengguna (SAF) dipakai
 * bila tersedia; bila tidak, berkas ditulis ke folder khusus aplikasi.
 */
class DownloadStorage(private val context: Context) {

    data class Target(
        val fileUri: String,
        val displayPath: String,
        val existingBytes: Long,
        val isSaf: Boolean
    )

    fun target(folderUri: String?, fileName: String): Target {
        val tree = folderUri
            ?.takeIf { it.startsWith("content://") }
            ?.let(Uri::parse)
        return if (tree != null) safTarget(tree, fileName) else appTarget(fileName)
    }

    /**
     * Ruang kosong pada volume folder tujuan, atau null bila tidak bisa diketahui.
     * SAF tidak menyediakan informasi kapasitas lewat DocumentsContract, jadi
     * pemeriksaan ruang hanya dilakukan untuk folder aplikasi.
     */
    fun availableBytes(folderUri: String?): Long? {
        if (folderUri != null && folderUri.startsWith("content://")) {
            return null
        }
        val path = runCatching { downloadDirectory().absolutePath }.getOrNull() ?: return null
        return runCatching { StatFs(path).availableBytes }.getOrNull()
    }

    fun openForAppend(target: Target): OutputStream =
        if (target.isSaf) {
            openSaf(target, "wa")
        } else {
            FileOutputStream(File(target.fileUri), true)
        }

    fun reset(target: Target): OutputStream =
        if (target.isSaf) {
            openSaf(target, "wt")
        } else {
            FileOutputStream(File(target.fileUri), false)
        }

    fun delete(target: Target) {
        if (target.isSaf) {
            runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(target.fileUri))
            }
        } else {
            runCatching { File(target.fileUri).delete() }
        }
    }

    fun delete(folderUri: String?, fileName: String) {
        if (fileName.isBlank()) {
            return
        }
        runCatching { delete(target(folderUri, fileName)) }
    }

    private fun openSaf(target: Target, mode: String): OutputStream {
        val uri = Uri.parse(target.fileUri)
        return context.contentResolver.openOutputStream(uri, mode)
            ?: throw IOException("Folder unduhan tidak dapat ditulis.")
    }

    private fun downloadDirectory(): File {
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (!directory.exists()) {
            directory.mkdirs()
        }
        return directory
    }

    private fun appTarget(fileName: String): Target {
        val file = File(downloadDirectory(), fileName)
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
}
