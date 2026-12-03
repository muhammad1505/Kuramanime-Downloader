package com.kuramanime.downloader.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.kuramanime.downloader.data.local.dao.AnimeDao
import com.kuramanime.downloader.data.local.dao.DownloadDao
import com.kuramanime.downloader.data.local.dao.EpisodeDao
import com.kuramanime.downloader.data.local.dao.HistoryDao
import com.kuramanime.downloader.data.local.dao.SubscriptionDao
import com.kuramanime.downloader.data.local.dao.WatchProgressDao
import com.kuramanime.downloader.data.local.entity.AnimeEntity
import com.kuramanime.downloader.data.local.entity.DownloadEntity
import com.kuramanime.downloader.data.local.entity.EpisodeEntity
import com.kuramanime.downloader.data.local.entity.HistoryEntity
import com.kuramanime.downloader.data.local.entity.SubscriptionEntity
import com.kuramanime.downloader.data.local.entity.WatchProgressEntity

@Database(
    entities = [
        AnimeEntity::class,
        EpisodeEntity::class,
        SubscriptionEntity::class,
        DownloadEntity::class,
        HistoryEntity::class,
        WatchProgressEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class KuramaDatabase : RoomDatabase() {
    abstract fun animeDao(): AnimeDao

    abstract fun episodeDao(): EpisodeDao

    abstract fun subscriptionDao(): SubscriptionDao

    abstract fun downloadDao(): DownloadDao

    abstract fun historyDao(): HistoryDao

    abstract fun watchProgressDao(): WatchProgressDao

    companion object {
        private const val DATABASE_NAME = "kuramanime.db"

        fun create(context: Context): KuramaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                KuramaDatabase::class.java,
                DATABASE_NAME
            ).build()
    }
}
