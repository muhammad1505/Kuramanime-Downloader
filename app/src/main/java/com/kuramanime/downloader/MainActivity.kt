package com.kuramanime.downloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kuramanime.downloader.data.preferences.AppSettings
import com.kuramanime.downloader.data.preferences.resolveDark
import com.kuramanime.downloader.ui.KuramaApp
import com.kuramanime.downloader.ui.SplashScreen
import com.kuramanime.downloader.ui.navigation.EpisodeTarget
import com.kuramanime.downloader.ui.screens.player.PlayerPip
import com.kuramanime.downloader.ui.theme.KuramaTheme
import kotlinx.coroutines.delay

private const val SPLASH_DURATION_MS = 1_100L

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val storagePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Episode dari notifikasi yang belum dibuka; dibersihkan setelah dipakai. */
    private val pendingEpisode = mutableStateOf<EpisodeTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermission()
        requestLegacyStoragePermission()
        pendingEpisode.value = intent.episodeTarget()

        val container = (application as KuramaApplication).container

        setContent {
            val settings by container.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val darkTheme = settings.themeMode.resolveDark(isSystemInDarkTheme())

            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }

            var showSplash by rememberSaveable { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(SPLASH_DURATION_MS)
                showSplash = false
            }

            KuramaTheme(darkTheme = darkTheme) {
                Crossfade(targetState = showSplash) { splash ->
                    if (splash) {
                        SplashScreen()
                    } else {
                        KuramaApp(
                            container = container,
                            pendingEpisode = pendingEpisode.value,
                            onPendingEpisodeHandled = {
                                pendingEpisode.value = null
                                // Ekstra dibersihkan supaya perputaran layar
                                // tidak membuka ulang episode yang sama.
                                intent.removeExtra(EXTRA_EPISODE_URL)
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.episodeTarget()?.let { pendingEpisode.value = it }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PlayerPip.inPip = isInPictureInPictureMode
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /**
     * Android 8–9 masih menulis ke folder publik `Download/Kuramanime`, jadi
     * izin tulis lama perlu diminta saat aplikasi dibuka. Android 10 ke atas
     * memakai MediaStore dan tidak membutuhkan izin ini.
     */
    private fun requestLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) {
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    companion object {
        const val EXTRA_EPISODE_URL = "com.kuramanime.downloader.episode_url"
        const val EXTRA_EPISODE_TITLE = "com.kuramanime.downloader.episode_title"
        const val EXTRA_EPISODE_NUMBER = "com.kuramanime.downloader.episode_number"
        const val EXTRA_EPISODE_POSTER = "com.kuramanime.downloader.episode_poster"
    }
}

/** Ekstra episode dari notifikasi; null bila intent bukan dari notifikasi. */
private fun Intent.episodeTarget(): EpisodeTarget? {
    val url = getStringExtra(MainActivity.EXTRA_EPISODE_URL)
        ?.takeIf { it.isNotBlank() }
        ?: return null
    return EpisodeTarget(
        episodeUrl = url,
        animeTitle = getStringExtra(MainActivity.EXTRA_EPISODE_TITLE).orEmpty(),
        episodeNumber = getIntExtra(MainActivity.EXTRA_EPISODE_NUMBER, 0),
        posterUrl = getStringExtra(MainActivity.EXTRA_EPISODE_POSTER)
            ?.takeIf { it.isNotBlank() }
    )
}
