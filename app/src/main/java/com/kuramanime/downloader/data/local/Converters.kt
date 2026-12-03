package com.kuramanime.downloader.data.local

import androidx.room.TypeConverter
import com.kuramanime.downloader.data.local.model.DownloadStatus
import com.kuramanime.downloader.data.local.model.SubscriptionMode

class Converters {
    @TypeConverter
    fun downloadStatusToString(value: DownloadStatus): String = value.name

    @TypeConverter
    fun stringToDownloadStatus(value: String): DownloadStatus = DownloadStatus.valueOf(value)

    @TypeConverter
    fun subscriptionModeToString(value: SubscriptionMode): String = value.name

    @TypeConverter
    fun stringToSubscriptionMode(value: String): SubscriptionMode = SubscriptionMode.valueOf(value)
}
