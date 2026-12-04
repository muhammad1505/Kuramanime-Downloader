package com.kuramanime.downloader.ui.screens.player

import android.content.Context

/**
 * Aturan pemutar yang diingat antar episode. Tanpa ini, kecepatan, rasio, dan
 * ukuran subtitle kembali ke bawaan setiap kali pengguna membuka video baru.
 */
internal class PlayerPreferences(context: Context) {
    private val preferences =
        context.getSharedPreferences("player_preferences", Context.MODE_PRIVATE)

    var speed: Float
        get() = preferences.getFloat(KEY_SPEED, 1f).coerceIn(MIN_SPEED, MAX_SPEED)
        set(value) = preferences.edit().putFloat(KEY_SPEED, value).apply()

    var aspectMode: String
        get() = preferences.getString(KEY_ASPECT, ASPECT_FIT).orEmpty()
        set(value) = preferences.edit().putString(KEY_ASPECT, value).apply()

    var subtitleSize: Float
        get() = preferences.getFloat(KEY_SUBTITLE_SIZE, 1f)
            .coerceIn(MIN_SUBTITLE_SIZE, MAX_SUBTITLE_SIZE)
        set(value) = preferences.edit().putFloat(KEY_SUBTITLE_SIZE, value).apply()

    var subtitleSyncMs: Long
        get() = preferences.getLong(KEY_SUBTITLE_SYNC, 0L)
            .coerceIn(-MAX_SUBTITLE_SYNC, MAX_SUBTITLE_SYNC)
        set(value) = preferences.edit().putLong(KEY_SUBTITLE_SYNC, value).apply()

    /** Jarak subtitle dari bawah layar dalam dp; makin besar makin naik. */
    var subtitleOffsetDp: Int
        get() = preferences.getInt(KEY_SUBTITLE_OFFSET, DEFAULT_SUBTITLE_OFFSET)
            .coerceIn(0, MAX_SUBTITLE_OFFSET)
        set(value) = preferences.edit()
            .putInt(KEY_SUBTITLE_OFFSET, value.coerceIn(0, MAX_SUBTITLE_OFFSET))
            .apply()

    private companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 2f
        const val MIN_SUBTITLE_SIZE = 0.6f
        const val MAX_SUBTITLE_SIZE = 2.5f
        const val MAX_SUBTITLE_SYNC = 5_000L
        const val DEFAULT_SUBTITLE_OFFSET = 40
        const val MAX_SUBTITLE_OFFSET = 220
        const val ASPECT_FIT = "Fit"
        const val KEY_SPEED = "speed"
        const val KEY_ASPECT = "aspect"
        const val KEY_SUBTITLE_SIZE = "subtitle_size"
        const val KEY_SUBTITLE_SYNC = "subtitle_sync"
        const val KEY_SUBTITLE_OFFSET = "subtitle_offset"
    }
}
