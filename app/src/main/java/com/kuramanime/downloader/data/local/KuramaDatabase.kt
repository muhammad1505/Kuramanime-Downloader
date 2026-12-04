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
    version = 6,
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

        /**
         * Versi 5 menyimpan URL poster pada riwayat. Baris lama diisi dari
         * unduhan dengan judul yang sama bila sudah punya poster.
         */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE history ADD COLUMN posterUrl TEXT")
                db.execSQL(
                    "UPDATE history SET posterUrl = (" +
                        "SELECT downloads.posterUrl FROM downloads " +
                        "WHERE downloads.animeTitle = history.animeTitle " +
                        "AND downloads.posterUrl IS NOT NULL " +
                        "AND downloads.posterUrl != '' " +
                        "ORDER BY downloads.createdAt DESC LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
                db.execSQL(
                    "UPDATE history SET posterUrl = (" +
                        "SELECT subscriptions.posterUrl FROM subscriptions " +
                        "WHERE subscriptions.animeTitle = history.animeTitle " +
                        "AND subscriptions.posterUrl IS NOT NULL " +
                        "AND subscriptions.posterUrl != '' LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
                db.execSQL(
                    "UPDATE downloads SET posterUrl = (" +
                        "SELECT subscriptions.posterUrl FROM subscriptions " +
                        "WHERE subscriptions.animeTitle = downloads.animeTitle " +
                        "AND subscriptions.posterUrl IS NOT NULL " +
                        "AND subscriptions.posterUrl != '' LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
                db.execSQL(
                    "UPDATE downloads SET posterUrl = (" +
                        "SELECT anime.coverUrl FROM anime " +
                        "WHERE anime.title = downloads.animeTitle " +
                        "AND anime.coverUrl IS NOT NULL " +
                        "AND anime.coverUrl != '' LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
            }
        }

        /**
         * Versi 6 menyimpan sampul pada posisi tontonan. Baris lama diisi dari
         * unduhan, riwayat, langganan, atau cache anime dengan judul yang sama.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE watch_progress ADD COLUMN posterUrl TEXT")
                db.execSQL(
                    "UPDATE watch_progress SET posterUrl = (" +
                        "SELECT downloads.posterUrl FROM downloads " +
                        "WHERE downloads.animeTitle = watch_progress.animeTitle " +
                        "AND downloads.posterUrl IS NOT NULL " +
                        "AND downloads.posterUrl != '' " +
                        "ORDER BY downloads.createdAt DESC LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
                db.execSQL(
                    "UPDATE watch_progress SET posterUrl = (" +
                        "SELECT history.posterUrl FROM history " +
                        "WHERE history.animeTitle = watch_progress.animeTitle " +
                        "AND history.posterUrl IS NOT NULL " +
                        "AND history.posterUrl != '' " +
                        "ORDER BY history.downloadedAt DESC LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
                db.execSQL(
                    "UPDATE watch_progress SET posterUrl = (" +
                        "SELECT subscriptions.posterUrl FROM subscriptions " +
                        "WHERE subscriptions.animeTitle = watch_progress.animeTitle " +
                        "AND subscriptions.posterUrl IS NOT NULL " +
                        "AND subscriptions.posterUrl != '' LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
                db.execSQL(
                    "UPDATE watch_progress SET posterUrl = (" +
                        "SELECT anime.coverUrl FROM anime " +
                        "WHERE anime.title = watch_progress.animeTitle " +
                        "AND anime.coverUrl IS NOT NULL " +
                        "AND anime.coverUrl != '' LIMIT 1) " +
                        "WHERE posterUrl IS NULL"
                )
            }
        }

        fun create(context: Context): KuramaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                KuramaDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6
                )
                .build()
    }
}
