package com.kuramanime.downloader.data.smartstorage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private val Context.smartStorageDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smart_storage"
)

/** Satu berkas lokal yang sudah selesai ditonton dan menunggu pembersihan. */
data class WatchedFile(
    val uri: String,
    val title: String,
    val sizeBytes: Long,
    val watchedAt: Long,
    /** Baris unduhan yang terkait, 0 bila berkas hanya ditemukan di folder. */
    val downloadId: Long = 0L
)

/**
 * Menyimpan penanda "sudah ditonton" untuk berkas video lokal.
 *
 * Penanda hanya dipakai Smart Storage. Berkas tidak dihapus saat ditandai;
 * pembersihan menunggu masa tenggang di Pengaturan dan tetap memeriksa ukuran
 * berkas sebelum menghapus.
 */
class WatchedFileStore(context: Context) {
    private val dataStore = context.applicationContext.smartStorageDataStore
    private val mutex = Mutex()

    suspend fun all(): List<WatchedFile> = mutex.withLock { read() }

    suspend fun put(file: WatchedFile) = mutex.withLock {
        val entries = read().toMutableList()
        entries.removeAll { it.uri == file.uri }
        entries += file
        write(entries)
    }

    suspend fun remove(uri: String) = mutex.withLock {
        val entries = read().filterNot { it.uri == uri }
        write(entries)
    }

    private suspend fun read(): List<WatchedFile> {
        val raw = dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .first()[KEY] ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val uri = item.optString("uri")
                    if (uri.isBlank()) continue
                    add(
                        WatchedFile(
                            uri = uri,
                            title = item.optString("title"),
                            sizeBytes = item.optLong("size"),
                            watchedAt = item.optLong("watchedAt"),
                            downloadId = item.optLong("downloadId")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun write(entries: List<WatchedFile>) {
        val trimmed = entries.sortedByDescending { it.watchedAt }.take(MAX_ENTRIES)
        val array = JSONArray()
        trimmed.forEach { entry ->
            array.put(
                JSONObject()
                    .put("uri", entry.uri)
                    .put("title", entry.title)
                    .put("size", entry.sizeBytes)
                    .put("watchedAt", entry.watchedAt)
                    .put("downloadId", entry.downloadId)
            )
        }
        dataStore.edit { preferences -> preferences[KEY] = array.toString() }
    }

    private companion object {
        val KEY = stringPreferencesKey("watched_files")
        const val MAX_ENTRIES = 200
    }
}
