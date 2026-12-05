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

private val Context.playbackSourceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "playback_source"
)

/** Sumber putar terakhir untuk satu halaman episode. */
data class PlaybackSource(
    val url: String,
    val quality: String,
    val mirror: String
)

/**
 * Mengingat mirror yang dipakai terakhir untuk tiap episode.
 *
 * Melanjutkan tontonan dari Riwayat/Lanjut Ditonton tidak perlu membuka ulang
 * halaman tautan: URL mirror yang tersimpan dipakai langsung, lalu
 * [com.kuramanime.downloader.data.remote.MediaResolver] mengubahnya menjadi
 * berkas media. Hanya episode yang pernah diputar yang punya entri.
 */
class PlaybackSourceStore(context: Context) {
    private val dataStore = context.applicationContext.playbackSourceDataStore
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun source(episodeUrl: String): PlaybackSource? {
        if (episodeUrl.isBlank()) return null
        val raw = dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .first()[keyOf(episodeUrl)]
            ?: return null
        val parts = raw.split(SEPARATOR)
        if (parts.size != 4) return null
        val url = parts[0]
        if (url.isBlank()) return null
        return PlaybackSource(
            url = url,
            quality = parts[1],
            mirror = parts[2]
        )
    }

    fun saveAsync(episodeUrl: String, url: String, quality: String, mirror: String) {
        if (episodeUrl.isBlank() || url.isBlank()) return
        writes.launch { runCatching { save(episodeUrl, url, quality, mirror) } }
    }

    private suspend fun save(episodeUrl: String, url: String, quality: String, mirror: String) {
        dataStore.edit { preferences ->
            preferences[keyOf(episodeUrl)] =
                listOf(
                    url.replace(SEPARATOR, " "),
                    quality.replace(SEPARATOR, " "),
                    mirror.replace(SEPARATOR, " "),
                    System.currentTimeMillis().toString()
                ).joinToString(SEPARATOR.toString())
            prune(preferences)
        }
    }

    private fun prune(preferences: androidx.datastore.preferences.core.MutablePreferences) {
        val entries = preferences.asMap()
            .filterKeys { it.name.startsWith(KEY_PREFIX) }
            .mapNotNull { (preferenceKey, value) ->
                val timestamp = (value as? String)
                    ?.split(SEPARATOR)
                    ?.getOrNull(3)
                    ?.toLongOrNull()
                    ?: return@mapNotNull null
                stringPreferencesKey(preferenceKey.name) to timestamp
            }
        if (entries.size <= MAX_ENTRIES) return
        entries.sortedBy { it.second }
            .take(entries.size - MAX_ENTRIES)
            .forEach { (preferenceKey, _) -> preferences.remove(preferenceKey) }
    }

    private fun keyOf(episodeUrl: String): Preferences.Key<String> {
        val digest = MessageDigest.getInstance("SHA-256").digest(episodeUrl.toByteArray())
        val suffix = digest.take(HASH_BYTES).joinToString("") { "%02x".format(it) }
        return stringPreferencesKey("$KEY_PREFIX$suffix")
    }

    private companion object {
        const val KEY_PREFIX = "source_"
        const val HASH_BYTES = 9
        const val MAX_ENTRIES = 100
        const val SEPARATOR = '\u0000'
    }
}
