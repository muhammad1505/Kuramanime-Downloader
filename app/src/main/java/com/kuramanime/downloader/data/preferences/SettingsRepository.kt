package com.kuramanime.downloader.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            AppSettings(
                themeMode = ThemeMode.fromStorage(preferences[Keys.THEME_MODE]),
                downloadFolderUri = preferences[Keys.DOWNLOAD_FOLDER_URI],
                defaultQuality = SettingsSanitizer.normalizeOptionalText(preferences[Keys.DEFAULT_QUALITY]),
                defaultSource = SettingsSanitizer.normalizeOptionalText(preferences[Keys.DEFAULT_SOURCE]),
                maxConnections = SettingsSanitizer.normalizeMaxConnections(preferences[Keys.MAX_CONNECTIONS]),
                notificationsEnabled = preferences[Keys.NOTIFICATIONS_ENABLED] ?: true,
                subscriptionIntervalHours = SettingsSanitizer.normalizeIntervalHours(
                    preferences[Keys.SUBSCRIPTION_INTERVAL_HOURS]
                ),
                lastSubscriptionCheck = preferences[Keys.LAST_SUBSCRIPTION_CHECK] ?: 0L,
                autoUpdateCheck = preferences[Keys.AUTO_UPDATE_CHECK] ?: true,
                lastUpdateCheck = preferences[Keys.LAST_UPDATE_CHECK] ?: 0L,
                lastPromptedUpdateVersion = preferences[Keys.LAST_PROMPTED_UPDATE_VERSION],
                historyRetentionHours = SettingsSanitizer.normalizeHistoryRetentionHours(
                    preferences[Keys.HISTORY_RETENTION_HOURS]
                ),
                smartStorageEnabled = preferences[Keys.SMART_STORAGE_ENABLED] ?: false,
                smartStorageGraceHours = SettingsSanitizer.normalizeSmartGraceHours(
                    preferences[Keys.SMART_STORAGE_GRACE_HOURS]
                )
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { preferences -> preferences[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDownloadFolder(uri: String?) {
        dataStore.edit { preferences ->
            if (uri == null) {
                preferences.remove(Keys.DOWNLOAD_FOLDER_URI)
            } else {
                preferences[Keys.DOWNLOAD_FOLDER_URI] = uri
            }
        }
    }

    suspend fun setDefaultQuality(value: String?) {
        val normalized = SettingsSanitizer.normalizeOptionalText(value)
        dataStore.edit { preferences ->
            if (normalized == null) {
                preferences.remove(Keys.DEFAULT_QUALITY)
            } else {
                preferences[Keys.DEFAULT_QUALITY] = normalized
            }
        }
    }

    suspend fun setDefaultSource(value: String?) {
        val normalized = SettingsSanitizer.normalizeOptionalText(value)
        dataStore.edit { preferences ->
            if (normalized == null) {
                preferences.remove(Keys.DEFAULT_SOURCE)
            } else {
                preferences[Keys.DEFAULT_SOURCE] = normalized
            }
        }
    }

    suspend fun setMaxConnections(value: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.MAX_CONNECTIONS] = SettingsSanitizer.normalizeMaxConnections(value)
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setSubscriptionIntervalHours(value: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.SUBSCRIPTION_INTERVAL_HOURS] =
                SettingsSanitizer.normalizeIntervalHours(value)
        }
    }

    suspend fun setLastSubscriptionCheck(timestamp: Long) {
        dataStore.edit { preferences -> preferences[Keys.LAST_SUBSCRIPTION_CHECK] = timestamp }
    }

    suspend fun setAutoUpdateCheck(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.AUTO_UPDATE_CHECK] = enabled }
    }

    suspend fun setLastUpdateCheck(timestamp: Long) {
        dataStore.edit { preferences -> preferences[Keys.LAST_UPDATE_CHECK] = timestamp }
    }

    suspend fun setLastPromptedUpdateVersion(versionName: String) {
        dataStore.edit { preferences ->
            preferences[Keys.LAST_PROMPTED_UPDATE_VERSION] = versionName
        }
    }

    suspend fun setHistoryRetentionHours(hours: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.HISTORY_RETENTION_HOURS] =
                SettingsSanitizer.normalizeHistoryRetentionHours(hours)
        }
    }

    suspend fun setSmartStorageEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.SMART_STORAGE_ENABLED] = enabled }
    }

    suspend fun setSmartStorageGraceHours(hours: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.SMART_STORAGE_GRACE_HOURS] =
                SettingsSanitizer.normalizeSmartGraceHours(hours)
        }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DOWNLOAD_FOLDER_URI = stringPreferencesKey("download_folder_uri")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_SOURCE = stringPreferencesKey("default_source")
        val MAX_CONNECTIONS = intPreferencesKey("max_connections")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val SUBSCRIPTION_INTERVAL_HOURS = intPreferencesKey("subscription_interval_hours")
        val LAST_SUBSCRIPTION_CHECK = longPreferencesKey("last_subscription_check")
        val AUTO_UPDATE_CHECK = booleanPreferencesKey("auto_update_check")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val LAST_PROMPTED_UPDATE_VERSION = stringPreferencesKey("last_prompted_update_version")
        val HISTORY_RETENTION_HOURS = intPreferencesKey("history_retention_hours")
        val SMART_STORAGE_ENABLED = booleanPreferencesKey("smart_storage_enabled")
        val SMART_STORAGE_GRACE_HOURS = intPreferencesKey("smart_storage_grace_hours")
    }
}
