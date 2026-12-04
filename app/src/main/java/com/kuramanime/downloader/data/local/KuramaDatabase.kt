package com.kuramanime.downloader.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 4,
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

        /**
         * Versi 2 menambah kolom `episodeUrl` pada tabel `downloads`. Kolom ini
         * dipakai mesin unduhan untuk mengambil ulang tautan mirror saat mirror
         * yang sedang dipakai gagal.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN episodeUrl TEXT")
            }
        }

        /**
         * Versi 3 menyimpan URL poster pada unduhan. Data lama tetap valid
         * dengan nilai NULL dan kartu memakai thumbnail inisial sebagai
         * cadangan.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN posterUrl TEXT")
            }
        }

        /**
         * Versi 4 menyimpan URL poster pada langganan. Langganan lama tetap
         * valid dengan nilai NULL; poster akan diisi saat pengecekan episode
         * berikutnya atau saat anime dibuka kembali.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN posterUrl TEXT")
            }
        }

        fun create(context: Context): KuramaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                KuramaDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
