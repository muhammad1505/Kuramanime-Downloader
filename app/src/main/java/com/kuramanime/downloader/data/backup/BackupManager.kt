package com.kuramanime.downloader.data.backup

import android.content.Context
import android.net.Uri
import com.kuramanime.downloader.BuildConfig
import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.model.SubscriptionMode
import com.kuramanime.downloader.data.preferences.SettingsRepository
import com.kuramanime.downloader.data.preferences.SettingsSanitizer
import com.kuramanime.downloader.data.preferences.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Mencadangkan data yang tidak bisa dibangun ulang sendiri: daftar langganan dan
 * preferensi. Berkas video, antrean unduhan, dan riwayat sengaja tidak ikut
 * karena ukurannya besar dan sudah ada di penyimpanan pengguna.
 */
class BackupManager(
    private val context: Context,
    private val subscriptionDao: SubscriptionDao,
    private val settingsRepository: SettingsRepository
) {
    data class Summary(
        val subscriptions: Int,
        val settingsRestored: Boolean = false
    )

    suspend fun export(uri: Uri): Summary {
        val settings = settingsRepository.settings.first()
        val subscriptions = subscriptionDao.getAll()

        val json = JSONObject().apply {
            put(FIELD_APP, APP_NAME)
            put(FIELD_VERSION, BuildConfig.VERSION_NAME)
            put(FIELD_EXPORTED_AT, System.currentTimeMillis())
            put(
                FIELD_SETTINGS,
                JSONObject().apply {
                    put("themeMode", settings.themeMode.name)
                    put("defaultQuality", settings.defaultQuality ?: JSONObject.NULL)
                    put("defaultSource", settings.defaultSource ?: JSONObject.NULL)
                    put("maxConnections", settings.maxConnections)
                    put("notificationsEnabled", settings.notificationsEnabled)
                    put("subscriptionIntervalHours", settings.subscriptionIntervalHours)
                }
            )
            put(
                FIELD_SUBSCRIPTIONS,
                JSONArray().apply {
                    subscriptions.forEach { subscription ->
                        put(
                            JSONObject().apply {
                                put("animeTitle", subscription.animeTitle)
                                put("animeUrl", subscription.animeUrl)
                                put("posterUrl", subscription.posterUrl ?: JSONObject.NULL)
                                put("lastEpisode", subscription.lastEpisode)
                                put("quality", subscription.quality ?: JSONObject.NULL)
                                put("source", subscription.source ?: JSONObject.NULL)
                                put("mode", subscription.mode.name)
                                put("maxNewEpisodes", subscription.maxNewEpisodes)
                                put("enabled", subscription.enabled)
                                put("createdAt", subscription.createdAt)
                            }
                        )
                    }
                }
            )
        }

        write(uri, json.toString(2))
        return Summary(subscriptions = subscriptions.size)
    }

    suspend fun import(uri: Uri): Summary {
        val root = try {
            JSONObject(read(uri))
        } catch (error: JSONException) {
            throw IOException("Berkas backup tidak dikenali.", error)
        }
        val appName = root.optString(FIELD_APP)
        if (appName.isNotBlank() && appName != APP_NAME) {
            throw IOException("Berkas backup berasal dari aplikasi lain.")
        }

        var restored = 0
        val items = root.optJSONArray(FIELD_SUBSCRIPTIONS)
        for (index in 0 until (items?.length() ?: 0)) {
            val item = items?.optJSONObject(index) ?: continue
            val animeUrl = item.optString("animeUrl").trim()
            val animeTitle = item.optString("animeTitle").trim()
            if (animeUrl.isBlank() || animeTitle.isBlank()) {
                continue
            }
            subscriptionDao.upsert(
                SubscriptionEntity(
                    animeTitle = animeTitle,
                    animeUrl = animeUrl,
                    posterUrl = optionText(item, "posterUrl"),
                    lastEpisode = item.optDouble("lastEpisode", 0.0)
                        .takeIf { it.isFinite() && it >= 0.0 }
                        ?: 0.0,
                    quality = optionText(item, "quality"),
                    source = optionText(item, "source"),
                    mode = SubscriptionMode.entries
                        .firstOrNull { it.name == item.optString("mode") }
                        ?: SubscriptionMode.AUTO,
                    maxNewEpisodes = item.optInt("maxNewEpisodes", 0).coerceAtLeast(0),
                    enabled = item.optBoolean("enabled", true),
                    createdAt = item.optLong("createdAt", System.currentTimeMillis())
                        .takeIf { it > 0L }
                        ?: System.currentTimeMillis()
                )
            )
            restored++
        }

        val settings = root.optJSONObject(FIELD_SETTINGS)
        if (settings != null) {
            ThemeMode.entries
                .firstOrNull { it.name == settings.optString("themeMode") }
                ?.let { settingsRepository.setThemeMode(it) }
            if (settings.has("defaultQuality")) {
                settingsRepository.setDefaultQuality(optionText(settings, "defaultQuality"))
            }
            if (settings.has("defaultSource")) {
                settingsRepository.setDefaultSource(optionText(settings, "defaultSource"))
            }
            if (settings.has("maxConnections")) {
                settingsRepository.setMaxConnections(
                    settings.optInt("maxConnections", SettingsSanitizer.DEFAULT_CONNECTIONS)
                )
            }
            if (settings.has("notificationsEnabled")) {
                settingsRepository.setNotificationsEnabled(
                    settings.optBoolean("notificationsEnabled", true)
                )
            }
            if (settings.has("subscriptionIntervalHours")) {
                settingsRepository.setSubscriptionIntervalHours(
                    settings.optInt(
                        "subscriptionIntervalHours",
                        SettingsSanitizer.DEFAULT_INTERVAL_HOURS
                    )
                )
            }
        }

        return Summary(subscriptions = restored, settingsRestored = settings != null)
    }

    private fun optionText(json: JSONObject, key: String): String? =
        if (json.isNull(key)) null else json.optString(key).trim().takeIf { it.isNotEmpty() }

    private fun write(uri: Uri, text: String) {
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Berkas backup tidak dapat ditulis.")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    private fun read(uri: Uri): String {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Berkas backup tidak dapat dibaca.")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private companion object {
        const val APP_NAME = "Kuramanime Downloader"
        const val FIELD_APP = "app"
        const val FIELD_VERSION = "version"
        const val FIELD_EXPORTED_AT = "exportedAt"
        const val FIELD_SETTINGS = "settings"
        const val FIELD_SUBSCRIPTIONS = "subscriptions"
    }
}
