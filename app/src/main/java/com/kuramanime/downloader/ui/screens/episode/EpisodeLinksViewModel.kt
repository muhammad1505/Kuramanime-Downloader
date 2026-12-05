package com.kuramanime.downloader.ui.screens.episode

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuramanime.downloader.data.remote.EpisodeLoadStage
import com.kuramanime.downloader.data.remote.EpisodeMirror
import com.kuramanime.downloader.data.remote.LinksNotReadyException
import com.kuramanime.downloader.data.remote.MediaResolver
import com.kuramanime.downloader.data.remote.choosePlayableMirror
import com.kuramanime.downloader.data.repository.AnimeRepository
import com.kuramanime.downloader.data.repository.DownloadRepository
import com.kuramanime.downloader.data.repository.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class EpisodeLinksUiState(
    val isLoading: Boolean = true,
    val stage: EpisodeLoadStage = EpisodeLoadStage.CONNECTING,
    val attempt: Int = 1,
    val totalAttempts: Int = 3,
    val mirrors: List<EpisodeMirror> = emptyList(),
    /** Seluruh jatah waktu pemuatan habis sebelum ada jawaban pasti. */
    val timedOut: Boolean = false,
    val error: String? = null,
    /** Satu kali pakai: mirror yang harus langsung diputar. */
    val autoPlayMirror: EpisodeMirror? = null
)

class EpisodeLinksViewModel(
    private val repository: AnimeRepository,
    private val downloads: DownloadRepository,
    private val resolver: MediaResolver,
    private val animeTitle: String,
    private val episodeNumber: Int,
    private val episodeUrl: String,
    private val posterUrl: String?,
    private val autoPlay: Boolean = false,
    private val preferredQuality: String = "",
    private val preferredMirror: String = ""
) : ViewModel() {
    private val _uiState = MutableStateFlow(EpisodeLinksUiState())
    val uiState: StateFlow<EpisodeLinksUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = EpisodeLinksUiState(
                isLoading = true,
                totalAttempts = TOTAL_ATTEMPTS,
                autoPlayMirror = null
            )

            // Batas waktu total membuat layar tidak berputar selamanya saat
            // jaringan sangat lambat; setiap permintaan tetap punya timeout
            // sendiri di OkHttp.
            val finished = withTimeoutOrNull(TOTAL_TIMEOUT_MS) { attemptLoad() }
            if (finished == null) {
                _uiState.update { it.copy(isLoading = false, timedOut = true) }
            }
        }
    }

    /**
     * Beberapa putaran percobaan. Satu putaran sudah mengulang POST dengan
     * token baru di [com.kuramanime.downloader.data.remote.EpisodeLinkLoader];
     * putaran berikutnya menunggu jeda supaya situs punya waktu menyiapkan
     * tautan atau koneksi pulih.
     */
    private suspend fun attemptLoad() {
        var notReady = false
        var lastError: String? = null

        for (round in 1..TOTAL_ATTEMPTS) {
            _uiState.update {
                it.copy(attempt = round, stage = EpisodeLoadStage.CONNECTING)
            }

            try {
                val mirrors = repository.episodeMirrors(episodeUrl) { stage ->
                    _uiState.update { current -> current.copy(stage = stage) }
                }
                if (mirrors.any { it.url != null }) {
                    if (autoPlay) {
                        // Pilih server sebelum daftar tampil agar pengguna tidak
                        // sempat menekan mirror lain saat pemilihan berjalan.
                        val chosen = choosePlayableMirror(
                            mirrors = mirrors,
                            preferredQuality = preferredQuality,
                            preferredMirror = preferredMirror,
                            canPlay = resolver::canPlay,
                            latencyOf = resolver::latencyMs
                        )
                        _uiState.update {
                            it.copy(
                                // Tetap tampilkan layar memuat sampai pemutar
                                // dibuka agar daftar tautan tidak berkedip.
                                isLoading = chosen == null,
                                mirrors = mirrors,
                                error = null,
                                autoPlayMirror = chosen
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(isLoading = false, mirrors = mirrors, error = null)
                        }
                    }
                    return
                }
                notReady = true
                lastError = null
            } catch (error: CancellationException) {
                throw error
            } catch (error: LinksNotReadyException) {
                notReady = true
                lastError = null
            } catch (error: Exception) {
                notReady = false
                lastError = error.message ?: GENERIC_ERROR
            }

            if (round < TOTAL_ATTEMPTS) {
                _uiState.update { it.copy(stage = EpisodeLoadStage.RETRY) }
                delay(ROUND_DELAY_MS * round)
            }
        }

        _uiState.update {
            it.copy(isLoading = false, error = if (notReady) null else lastError)
        }
    }

    /** Dipanggil layar setelah mirror otomatis diserahkan ke pemutar. */
    fun consumeAutoPlay() {
        _uiState.update { it.copy(autoPlayMirror = null) }
    }

    fun download(mirror: EpisodeMirror) {
        val url = mirror.url ?: return
        viewModelScope.launch {
            runCatching {
                downloads.enqueue(
                    DownloadRequest(
                        animeTitle = animeTitle,
                        episode = episodeNumber.toDouble(),
                        quality = mirror.quality,
                        source = mirror.label,
                        url = url,
                        episodeUrl = episodeUrl,
                        posterUrl = posterUrl
                    )
                )
            }
        }
    }

    private companion object {
        const val TOTAL_ATTEMPTS = 3
        const val ROUND_DELAY_MS = 1_200L
        const val TOTAL_TIMEOUT_MS = 90_000L
        const val GENERIC_ERROR = "Gagal memuat tautan unduhan episode."
    }
}
