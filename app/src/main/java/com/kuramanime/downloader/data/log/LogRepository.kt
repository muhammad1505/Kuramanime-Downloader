package com.kuramanime.downloader.data.log

class LogRepository(private val logger: FileLogger) {
    val logFilePath: String
        get() = logger.filePath

    suspend fun readLastLines(limit: Int = 200): List<String> =
        logger.readLastLines(limit)

    suspend fun clear() {
        logger.archiveAndClear()
    }
}
