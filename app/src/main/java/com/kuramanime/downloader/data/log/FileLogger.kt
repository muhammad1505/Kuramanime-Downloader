package com.kuramanime.downloader.data.log

import android.content.Context
import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class FileLogger(context: Context) {
    private val logDirectory = File(context.filesDir, LOG_DIRECTORY)
    private val activeFile = File(logDirectory, ACTIVE_FILE_NAME)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    val filePath: String
        get() = activeFile.absolutePath

    fun info(tag: String, message: String) {
        write("INFO", tag, message)
    }

    fun warn(tag: String, message: String) {
        write("WARN", tag, message)
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        write("ERROR", tag, message, throwable)
    }

    /**
     * Mencatat crash yang tidak tertangkap sebelum proses aplikasi berhenti.
     * Tanpa ini, laporan pengguna hanya berbunyi "aplikasi berhenti" tanpa
     * jejak penyebab di layar Log.
     */
    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val logger = this
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                // Tulis langsung tanpa antrean agar jejak crash pasti tersimpan
                // sebelum proses aplikasi dihentikan.
                logger.append(
                    "FATAL",
                    "Crash",
                    "Thread ${thread.name} berhenti karena kesalahan tak tertangani." +
                        logger.describe(throwable)
                )
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                throw throwable
            }
        }
    }

    suspend fun readLastLines(limit: Int = 200): List<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!activeFile.exists()) {
                emptyList()
            } else {
                activeFile.readLines().takeLast(limit.coerceAtLeast(1))
            }
        }
    }

    suspend fun archiveAndClear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!logDirectory.exists()) {
                logDirectory.mkdirs()
            }

            if (activeFile.exists() && activeFile.length() > 0L) {
                val archive = File(
                    logDirectory,
                    "arsip-${ARCHIVE_TIMESTAMP_FORMAT.format(LocalDateTime.now())}.log"
                )
                if (!activeFile.renameTo(archive)) {
                    runCatching {
                        activeFile.copyTo(archive, overwrite = true)
                        activeFile.delete()
                    }
                }
            }

            pruneArchives()
        }
    }

    private fun write(
        level: String,
        tag: String,
        message: String,
        throwable: Throwable? = null
    ) {
        val detail = describe(throwable)
        Log.println(priorityFor(level), tag, message + detail)
        scope.launch {
            mutex.withLock {
                runCatching { append(level, tag, message + detail) }
            }
        }
    }

    /** Ringkasan throwable beserta beberapa baris stack trace paling relevan. */
    private fun describe(throwable: Throwable?): String {
        if (throwable == null) {
            return ""
        }
        val header = " | ${throwable.javaClass.name}: ${throwable.message}"
        val trace = throwable.stackTrace
            .take(MAX_STACK_LINES)
            .joinToString("\n") { "    at $it" }
        val cause = throwable.cause
            ?.takeIf { it !== throwable }
            ?.let { "\n  disebabkan oleh ${it.javaClass.name}: ${it.message}" }
            .orEmpty()
        return if (trace.isBlank()) {
            header + cause
        } else {
            "$header$cause\n$trace"
        }
    }

    private fun append(level: String, tag: String, message: String) {
        if (!logDirectory.exists() && !logDirectory.mkdirs()) {
            return
        }
        rotateIfNeeded()
        val timestamp = TIMESTAMP_FORMAT.format(LocalDateTime.now())
        activeFile.appendText("$timestamp [$level] [$tag] $message\n")
    }

    private fun rotateIfNeeded() {
        if (activeFile.length() < MAX_LOG_BYTES) {
            return
        }

        File(logDirectory, "$ACTIVE_FILE_NAME.$MAX_BACKUPS").delete()
        for (index in MAX_BACKUPS - 1 downTo 1) {
            val source = File(logDirectory, "$ACTIVE_FILE_NAME.$index")
            if (source.exists()) {
                source.renameTo(File(logDirectory, "$ACTIVE_FILE_NAME.${index + 1}"))
            }
        }
        activeFile.renameTo(File(logDirectory, "$ACTIVE_FILE_NAME.1"))
    }

    private fun pruneArchives() {
        val archives = logDirectory.listFiles { file ->
            file.isFile && file.name.startsWith("arsip-") && file.name.endsWith(".log")
        }?.sortedByDescending { it.lastModified() }.orEmpty()

        archives.drop(MAX_ARCHIVES).forEach { it.delete() }
    }

    private fun priorityFor(level: String): Int = when (level) {
        "WARN" -> Log.WARN
        "ERROR", "FATAL" -> Log.ERROR
        else -> Log.INFO
    }

    private companion object {
        const val LOG_DIRECTORY = "logs"
        const val ACTIVE_FILE_NAME = "kurama-dl.log"
        const val MAX_LOG_BYTES = 2L * 1024L * 1024L
        const val MAX_BACKUPS = 3
        const val MAX_ARCHIVES = 10
        const val MAX_STACK_LINES = 12

        val TIMESTAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val ARCHIVE_TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
    }
}
