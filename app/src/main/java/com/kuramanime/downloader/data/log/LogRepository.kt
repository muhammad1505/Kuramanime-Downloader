package com.kuramanime.downloader.data.log

import android.content.Context
import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LogRepository(
    private val context: Context,
    private val logger: FileLogger
) {
    val logFilePath: String
        get() = logger.filePath

    suspend fun readLastLines(limit: Int = 200): List<String> =
        logger.readLastLines(limit)

    /** Menulis [lines] ke berkas tujuan Storage Access Framework. */
    suspend fun export(uri: Uri, lines: List<String>): Int = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Berkas tujuan tidak bisa dibuka.")
        stream.bufferedWriter().use { writer ->
            lines.forEach { line ->
                writer.append(line)
                writer.newLine()
            }
        }
        lines.size
    }

    suspend fun clear() {
        logger.archiveAndClear()
    }
}
