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
import com.kuramanime.downloader.data.log.FileLogger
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
class DownloadStorage(
    private val context: Context,
    private val logger: FileLogger? = null
) {

    /** Berkas video yang ditemukan langsung di folder pilihan pengguna. */
    data class StorageVideo(
        val uri: String,
        val name: String,
        val sizeBytes: Long
    )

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
     * URI berkas selesai yang bisa dibuka pemutar. Tidak membuat berkas baru.
     *
     * Berkas dicari berlapis: folder yang tersimpan pada catatan unduhan,
     * semua folder yang pernah diberi izin pengguna lewat menu akses
     * penyimpanan, indeks MediaStore, lalu folder publik/aplikasi. Urutan ini
     * penting karena pengguna bisa memindahkan berkas ke folder lain atau
     * memilih folder baru setelah unduhan selesai.
     */
    fun findFileUri(folderUri: String?, fileName: String): String? {
        if (fileName.isBlank()) {
            logger?.warn(TAG, "Pencarian berkas dibatalkan: nama berkas kosong.")
            return null
        }
        val targetName = fileName.trim()
        val tried = mutableListOf<String>()

        folderUri?.takeIf { it.startsWith("content://") }?.let { stored ->
            val tree = runCatching { Uri.parse(stored) }.getOrNull()
            if (tree != null) {
                safFind(tree, targetName)?.let {
                    logger?.info(TAG, "Berkas $targetName ditemukan di folder unduhan.")
                    return it
                }
                tried += "folder unduhan"
            }
        }

        for (tree in persistedTrees()) {
            safFind(tree, targetName)?.let {
                logger?.info(TAG, "Berkas $targetName ditemukan di folder akses penyimpanan.")
                return it
            }
        }
        tried += "folder akses penyimpanan"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            findMediaStoreByName(targetName)?.let {
                logger?.info(TAG, "Berkas $targetName ditemukan lewat MediaStore.")
                return it
            }
            tried += "MediaStore"
        }

        findPublicFile(targetName)?.let {
            logger?.info(TAG, "Berkas $targetName ditemukan di folder publik.")
            return it
        }
        tried += DEFAULT_DISPLAY_PATH

        val appDirectory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (appDirectory != null) {
            findFileInDirectory(appDirectory, targetName, maxDepth = 2)?.let {
                logger?.info(TAG, "Berkas $targetName ditemukan di folder aplikasi.")
                return it
            }
            tried += appDirectory.absolutePath
        }

        logger?.warn(
            TAG,
            "Berkas $targetName tidak ditemukan setelah mencari di: ${tried.joinToString()}."
        )
        return null
    }

    /**
     * Menampilkan berkas video di folder pilihan pengguna. Dipakai menu akses
     * penyimpanan agar berkas yang tidak tercatat di basis data tetap bisa
     * diputar tanpa menebak nama berkasnya.
     */
    fun listVideoFiles(treeUri: String, maxDepth: Int = 2): List<StorageVideo> {
        val tree = runCatching { Uri.parse(treeUri) }.getOrNull()
            ?: return emptyList()
        if (!treeUri.startsWith("content://")) {
            return emptyList()
        }
        return runCatching {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val files = mutableListOf<StorageVideo>()
            collectVideoFiles(tree, rootId, maxDepth.coerceAtLeast(0), files)
            files.sortedWith(
                compareBy<StorageVideo> { it.name.lowercase() }.thenBy { it.name }
            )
        }.onFailure {
            logger?.error(TAG, "Gagal membaca folder penyimpanan.", it)
        }.getOrDefault(emptyList())
    }

    /**
     * Semua berkas video dari lokasi unduhan yang dikenal, menggabungkan folder
     * pilihan pengguna, folder yang izinnya masih tersimpan, MediaStore, folder
     * publik, dan folder aplikasi.
     *
     * Menu Media tidak boleh memaksa pengguna memilih folder ulang hanya untuk
     * melihat berkas: unduhan default (`Download/Kuramanime`) sudah diketahui
     * aplikasi, jadi lokasi itu selalu dipindai. Hasil digabung dan dideduplikasi
     * per nama berkas supaya berkas yang sama tidak muncul dua kali.
     */
    fun scanVideos(folderUri: String?): List<StorageVideo> {
        val merged = LinkedHashMap<String, StorageVideo>()

        fun absorb(videos: List<StorageVideo>) {
            videos.forEach { video ->
                merged.putIfAbsent(video.name.lowercase(), video)
            }
        }

        val trees = buildList {
            folderUri?.takeIf { it.startsWith("content://") }?.let { add(it) }
            persistedTrees().forEach { add(it.toString()) }
        }.distinct()
        trees.forEach { tree ->
            absorb(
                runCatching { listVideoFiles(tree) }
                    .onFailure { logger?.error(TAG, "Gagal memindai folder $tree.", it) }
                    .getOrDefault(emptyList())
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            absorb(
                runCatching { scanMediaStoreVideos() }
                    .onFailure { logger?.error(TAG, "Gagal memindai MediaStore.", it) }
                    .getOrDefault(emptyList())
            )
        }

        absorb(scanPublicVideos())

        val appDirectory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (appDirectory != null) {
            absorb(scanDirectoryVideos(appDirectory, maxDepth = 2))
        }

        logger?.info(TAG, "Pemindaian lokasi penyimpanan: ${merged.size} berkas video.")
        return merged.values.sortedWith(
            compareBy<StorageVideo> { it.name.lowercase() }.thenBy { it.name }
        )
    }

    /**
     * Lokasi aktif yang dipakai untuk menampilkan dan memindai berkas. Selalu ada
     * nilai karena unduhan default `Download/Kuramanime` tidak perlu dipilih dulu.
     */
    fun storageLocation(folderUri: String?): String {
        val custom = folderUri?.takeIf { it.startsWith("content://") }
        if (custom != null) {
            folderLabel(custom)?.let { return it }
        }
        return DEFAULT_DISPLAY_PATH
    }

    /** Folder yang masih diizinkan sistem untuk dibaca aplikasi ini. */
    fun persistedTrees(): List<Uri> = runCatching {
        context.contentResolver.persistedUriPermissions
            .asSequence()
            .filter { it.isReadPermission }
            .map { it.uri }
            .filter { it.scheme == "content" }
            .distinct()
            .toList()
    }.getOrDefault(emptyList())

    /** Label pendek folder untuk ditampilkan di layar Media. */
    fun folderLabel(uri: String?): String? {
        if (uri.isNullOrBlank()) {
            return null
        }
        val parsed = runCatching { Uri.parse(uri) }.getOrNull()
        return parsed?.lastPathSegment?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
            ?: parsed?.lastPathSegment
    }

    private fun findPublicFile(fileName: String): String? {
        val directory = publicDirectory()
        findFileInDirectory(directory, fileName)?.let { return it }
        // Sebagian unduhan lama tersimpan di subfolder per anime.
        val children = directory.listFiles { file -> file.isDirectory }.orEmpty()
        children.forEach { child ->
            findFileInDirectory(child, fileName)?.let { return it }
        }
        return null
    }

    private fun findFileInDirectory(
        directory: File,
        fileName: String,
        maxDepth: Int = 1
    ): String? {
        val direct = File(directory, fileName)
        if (direct.isFile) {
            return Uri.fromFile(direct).toString()
        }
        val match = directory.listFiles { file ->
            file.isFile && file.name.equals(fileName, ignoreCase = true)
        }?.firstOrNull()
        if (match != null) {
            return Uri.fromFile(match).toString()
        }
        if (maxDepth <= 0) {
            return null
        }
        directory.listFiles { file -> file.isDirectory }.orEmpty().forEach { child ->
            findFileInDirectory(child, fileName, maxDepth - 1)?.let { return it }
        }
        return null
    }

    private fun safFind(tree: Uri, fileName: String, maxDepth: Int = 3): String? {
        return runCatching {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            safFindInTree(tree, rootId, fileName, maxDepth)
        }.onFailure {
            logger?.warn(TAG, "Folder penyimpanan tidak bisa dibaca: ${it.message}")
        }.getOrNull()
    }

    private fun safFindInTree(
        tree: Uri,
        documentId: String,
        fileName: String,
        depth: Int
    ): String? {
        val resolver = context.contentResolver
        val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val directories = mutableListOf<String>()
        resolver.query(
            childUri,
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1).orEmpty()
                val mime = cursor.getString(2).orEmpty()
                if (mime == Document.MIME_TYPE_DIR) {
                    directories += id
                } else if (name.equals(fileName, ignoreCase = true)) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                }
            }
        }
        if (depth <= 0) {
            return null
        }
        directories.forEach { id ->
            safFindInTree(tree, id, fileName, depth - 1)?.let { return it }
        }
        return null
    }

    private fun collectVideoFiles(
        tree: Uri,
        documentId: String,
        depth: Int,
        output: MutableList<StorageVideo>
    ) {
        val resolver = context.contentResolver
        val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val directories = mutableListOf<String>()
        resolver.query(
            childUri,
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1).orEmpty()
                val mime = cursor.getString(2).orEmpty()
                val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                if (mime == Document.MIME_TYPE_DIR) {
                    directories += id
                } else if (mime.startsWith("video/") || isVideoName(name)) {
                    output += StorageVideo(
                        uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                        name = name,
                        sizeBytes = size
                    )
                }
            }
        }
        if (depth <= 0) {
            return
        }
        directories.forEach { id ->
            runCatching { collectVideoFiles(tree, id, depth - 1, output) }
        }
    }

    /**
     * Berkas video yang sudah selesai di folder unduhan aplikasi menurut MediaStore.
     * Koleksi `Files` dipakai, bukan `Downloads`, karena `.mkv` diindeks sebagai
     * video sehingga tidak muncul di koleksi Downloads.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun scanMediaStoreVideos(): List<StorageVideo> {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.MIME_TYPE
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val videos = mutableListOf<StorageVideo>()
        context.contentResolver.query(
            collection,
            projection,
            selection,
            arrayOf("$DEFAULT_DISPLAY_PATH/%"),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1).orEmpty()
                if (name.isBlank()) {
                    continue
                }
                val mime = cursor.getString(3).orEmpty()
                if (!mime.startsWith("video/") && !isVideoName(name)) {
                    continue
                }
                val size = if (cursor.isNull(2)) 0L else cursor.getLong(2)
                videos += StorageVideo(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(0)).toString(),
                    name = name,
                    sizeBytes = size
                )
            }
        }
        return videos
    }

    /** Berkas video di `Download/Kuramanime` lewat jalur file langsung. */
    private fun scanPublicVideos(): List<StorageVideo> =
        runCatching { scanDirectoryVideos(publicDirectory(), maxDepth = 2) }
            .onFailure { logger?.warn(TAG, "Folder publik tidak bisa dipindai: ${it.message}") }
            .getOrDefault(emptyList())

    private fun scanDirectoryVideos(directory: File, maxDepth: Int): List<StorageVideo> {
        if (!directory.isDirectory) {
            return emptyList()
        }
        val videos = mutableListOf<StorageVideo>()
        directory.listFiles().orEmpty().forEach { entry ->
            when {
                entry.isDirectory && maxDepth > 0 ->
                    videos += scanDirectoryVideos(entry, maxDepth - 1)

                entry.isFile && isVideoName(entry.name) -> videos += StorageVideo(
                    uri = Uri.fromFile(entry).toString(),
                    name = entry.name,
                    sizeBytes = entry.length()
                )
            }
        }
        return videos
    }

    private fun isVideoName(name: String): Boolean {
        val extension = name.substringAfterLast('.', "").lowercase()
        return extension in VIDEO_EXTENSIONS
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun findMediaStoreByName(fileName: String): String? {
        val collections = listOf(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=?"
        for (collection in collections) {
            runCatching {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    arrayOf(fileName),
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        return ContentUris.withAppendedId(collection, cursor.getLong(0)).toString()
                    }
                }
            }.onFailure {
                logger?.warn(TAG, "MediaStore tidak bisa dibaca: ${it.message}")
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
        private const val TAG = "Media"
        const val DEFAULT_FOLDER_NAME = "Kuramanime"
        const val DEFAULT_DISPLAY_PATH = "Download/$DEFAULT_FOLDER_NAME"

        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "webm", "m4v", "ts", "avi", "mov", "flv", "3gp", "mpg", "mpeg"
        )
    }
}
