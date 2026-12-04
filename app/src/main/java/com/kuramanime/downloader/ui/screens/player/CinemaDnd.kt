package com.kuramanime.downloader.ui.screens.player

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * Menyalakan filter Jangan Ganggu selama menonton.
 *
 * Android hanya mengizinkan ini lewat akses kebijakan notifikasi yang diberikan
 * pengguna sendiri di pengaturan sistem. Filter yang aktif sebelumnya disimpan
 * dan dipulihkan saat pemutar ditutup atau aplikasi masuk latar belakang. Jika
 * proses berhenti saat DND masih aktif, [restoreIfNeeded] memperbaikinya pada
 * pembukaan aplikasi berikutnya agar ponsel tidak tertinggal dalam mode senyap.
 *
 * Filter yang dipakai adalah "alarm saja": mode prioritas masih meloloskan
 * pesan percakapan, sedangkan alarm tetap berbunyi dan audio media tidak
 * terpengaruh.
 */
internal class CinemaDnd(private val context: Context) {

    private val manager: NotificationManager? =
        context.getSystemService(NotificationManager::class.java)

    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    /**
     * Keinginan pengguna untuk pemutaran berikutnya. Saat pemutar ditutup
     * filter dipulihkan, tetapi preferensi ini membuat DND menyala lagi pada
     * episode berikutnya tanpa perlu diaktifkan manual.
     */
    var wanted: Boolean
        get() = preferences.getBoolean(KEY_WANTED, false)
        set(value) = preferences.edit().putBoolean(KEY_WANTED, value).apply()

    fun hasAccess(): Boolean = manager?.isNotificationPolicyAccessGranted == true

    /** True selama filter yang disimpan [activate] masih aktif. */
    fun isActive(): Boolean {
        if (preferences.getInt(KEY_PREVIOUS_FILTER, NO_FILTER) == NO_FILTER) return false
        val current = runCatching { manager?.currentInterruptionFilter }.getOrNull()
        return current == APPLIED_FILTER
    }

    /** Membuka layar sistem tempat pengguna memberi akses kebijakan notifikasi. */
    fun requestAccess() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { Log.w(TAG, "Pengaturan akses Jangan Ganggu tidak bisa dibuka") }
    }

    /** Mengembalikan true bila Jangan Ganggu sekarang aktif. */
    fun activate(): Boolean {
        val notificationManager = manager ?: return false
        if (!notificationManager.isNotificationPolicyAccessGranted) return false
        if (preferences.getInt(KEY_PREVIOUS_FILTER, NO_FILTER) == NO_FILTER) {
            val current = runCatching { notificationManager.currentInterruptionFilter }
                .getOrDefault(NotificationManager.INTERRUPTION_FILTER_ALL)
            preferences.edit().putInt(KEY_PREVIOUS_FILTER, restorableFilter(current)).apply()
        }
        val activated = runCatching {
            notificationManager.setInterruptionFilter(APPLIED_FILTER)
        }.isSuccess
        if (!activated) preferences.edit().remove(KEY_PREVIOUS_FILTER).apply()
        return activated
    }

    /** Memulihkan filter yang aktif sebelum [activate]. */
    fun release() {
        val stored = preferences.getInt(KEY_PREVIOUS_FILTER, NO_FILTER)
        if (stored == NO_FILTER) return
        val notificationManager = manager ?: return
        // Jika pengguna mengubah DND sendiri saat menonton, jangan timpa.
        val current = runCatching { notificationManager.currentInterruptionFilter }.getOrNull()
        if (current != null && current != APPLIED_FILTER) {
            preferences.edit().remove(KEY_PREVIOUS_FILTER).apply()
            return
        }
        if (!notificationManager.isNotificationPolicyAccessGranted) return
        val restored = runCatching {
            notificationManager.setInterruptionFilter(restorableFilter(stored))
        }.isSuccess
        if (restored) {
            preferences.edit().remove(KEY_PREVIOUS_FILTER).apply()
        } else {
            // Simpan catatan agar pembukaan aplikasi berikutnya bisa mencoba lagi
            // daripada meninggalkan mode prioritas setelah kegagalan sementara.
            Log.w(TAG, "Filter Jangan Ganggu tidak bisa dipulihkan; akan dicoba lagi")
        }
    }

    companion object {
        private const val TAG = "CinemaDnd"
        private const val PREFERENCES = "player_dnd"
        private const val KEY_PREVIOUS_FILTER = "previous_filter"
        private const val KEY_WANTED = "wanted"
        private const val NO_FILTER = -1

        /** Alarm saja memblokir panggilan dan pesan, tetapi alarm tetap berbunyi. */
        private const val APPLIED_FILTER = NotificationManager.INTERRUPTION_FILTER_ALARMS

        /**
         * `INTERRUPTION_FILTER_UNKNOWN` hanya dilaporkan sebelum layanan siap
         * dan tidak bisa dipasang kembali, jadi diperlakukan sebagai "semua".
         */
        private fun restorableFilter(filter: Int): Int =
            if (filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                NotificationManager.INTERRUPTION_FILTER_ALL
            } else {
                filter
            }

        /**
         * Memperbaiki filter yang tertinggal setelah crash atau force-stop.
         * Nilai tersimpan hanya dipakai bila DND masih pada filter yang dipasang
         * aplikasi ini; perubahan manual pengguna selalu menang.
         */
        fun restoreIfNeeded(context: Context) {
            val preferences = context.applicationContext
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val stored = preferences.getInt(KEY_PREVIOUS_FILTER, NO_FILTER)
            if (stored == NO_FILTER) return

            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val current = runCatching { manager.currentInterruptionFilter }.getOrNull()
            if (current != null && current != APPLIED_FILTER) {
                preferences.edit().remove(KEY_PREVIOUS_FILTER).apply()
                return
            }
            if (!manager.isNotificationPolicyAccessGranted) return
            val restored = runCatching {
                manager.setInterruptionFilter(restorableFilter(stored))
            }.isSuccess
            if (restored) {
                preferences.edit().remove(KEY_PREVIOUS_FILTER).apply()
            } else {
                Log.w(TAG, "Filter Jangan Ganggu setelah crash belum bisa dipulihkan")
            }
        }
    }
}
