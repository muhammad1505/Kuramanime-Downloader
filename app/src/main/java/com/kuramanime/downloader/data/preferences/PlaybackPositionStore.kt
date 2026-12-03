package com.kuramanime.downloader.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.playbackDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "playback"
)

/**
 * Menyimpan posisi tontonan terakhir per episode.
 *
 * Entri dibatasi [MAX_ENTRIES]; yang paling lama dibuang lebih dulu. Posisi
 * dianggap selesai (entri dihapus) bila terlalu dekat dengan durasi akhir,
 * supaya episode yang sudah habis diputar mulai dari awal lagi.
 */
class PlaybackPositionStore(context: Context) {
    private val dataStore = context.applicationContext.playbackDataStore
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Posisi tersimpan dalam milidetik, atau 0 bila belum ada. */
    suspend fun positionMs(key: String): Long {
        if (key.isBlank()) {
            return 0L
        }
        val position = storedPosition(key) ?: return 0L
        return if (position >= MIN_RESUME_MS) position else 0L
    }

    suspend fun save(key: String, positionMs: Long, durationMs: Long) {
        if (key.isBlank()) {
            return
        }
        val resumable = durationMs > 0L &&
            positionMs >= MIN_RESUME_MS &&
            durationMs - positionMs > FINISH_MARGIN_MS

        dataStore.edit { preferences ->
            val storageKey = keyOf(key)
            if (!resumable) {
                preferences.remove(storageKey)
                return@edit
            }
            preferences[storageKey] = "$positionMs|$durationMs|${System.currentTimeMillis()}"
            prune(preferences)
        }
    }

    /** Simpan tanpa menunggu, dipakai saat layar ditutup. */
    fun saveAsync(key: String, positionMs: Long, durationMs: Long) {
        if (key.isBlank()) {
            return
        }
        writes.launch { runCatching { save(key, positionMs, durationMs) } }
    }

    private suspend fun storedPosition(key: String): Long? {
        val raw = dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .first()[keyOf(key)]
            ?: return null
        val parts = raw.split('|')
        if (parts.size != 3) {
            return null
        }
        return parts[0].toLongOrNull()
    }

    private fun prune(preferences: androidx.datastore.preferences.core.MutablePreferences) {
        val entries = preferences.asMap()
            .filterKeys { it.name.startsWith(KEY_PREFIX) }
            .mapNotNull { (preferenceKey, value) ->
                val timestamp = (value as? String)
                    ?.split('|')
                    ?.getOrNull(2)
                    ?.toLongOrNull()
                    ?: return@mapNotNull null
                stringPreferencesKey(preferenceKey.name) to timestamp
            }
        if (entries.size <= MAX_ENTRIES) {
            return
        }
        entries.sortedBy { it.second }
            .take(entries.size - MAX_ENTRIES)
            .forEach { (preferenceKey, _) -> preferences.remove(preferenceKey) }
    }

    private fun keyOf(key: String): Preferences.Key<String> {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val suffix = digest.take(HASH_BYTES).joinToString("") { "%02x".format(it) }
        return stringPreferencesKey("$KEY_PREFIX$suffix")
    }

    private companion object {
        const val KEY_PREFIX = "pos_"
        const val HASH_BYTES = 9
        const val MAX_ENTRIES = 100
        const val MIN_RESUME_MS = 5_000L
        const val FINISH_MARGIN_MS = 15_000L
    }
}
