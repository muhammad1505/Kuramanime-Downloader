package com.kuramanime.downloader.ui.components

import androidx.annotation.StringRes
import com.kuramanime.downloader.R
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.data.local.model.SubscriptionMode
import com.kuramanime.downloader.data.preferences.ThemeMode

@StringRes
fun DownloadStatus.labelRes(): Int = when (this) {
    DownloadStatus.PENDING -> R.string.download_status_pending
    DownloadStatus.DOWNLOADING -> R.string.download_status_downloading
    DownloadStatus.PAUSED -> R.string.download_status_paused
    DownloadStatus.COMPLETED -> R.string.download_status_completed
    DownloadStatus.FAILED -> R.string.download_status_failed
    DownloadStatus.CANCELLED -> R.string.download_status_cancelled
}

@StringRes
fun SubscriptionMode.labelRes(): Int = when (this) {
    SubscriptionMode.AUTO -> R.string.subscription_mode_auto
    SubscriptionMode.NOTIFY -> R.string.subscription_mode_notify
    SubscriptionMode.OFF -> R.string.subscription_mode_off
}

@StringRes
fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.LIGHT -> R.string.settings_theme_light
}
