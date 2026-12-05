# AGENTS.md — Kuramanime Downloader

Pedoman kerja untuk seluruh AI coding agent pada proyek ini. Isinya sudah disesuaikan dengan kondisi repository yang sebenarnya, bukan template umum.

---

## 1. Identitas dan tujuan proyek

- Nama aplikasi: **Kuramanime Downloader**.
- Platform: Android native, Kotlin, Jetpack Compose.
- Repositori Android berada di folder `android/` (berisi `gradlew`, `settings.gradle.kts`, dan `.github/workflows/android.yml`).
- Di folder induk (`../`, di luar repo) ada implementasi referensi CLI `kurama-dl.py` beserta `RANGKUMAN-MENU.md`. File itu adalah acuan perilaku scraping dan alur fitur, bukan bagian aplikasi Android.
- Target perangkat: Android kelas menengah dan entry-level. Acuan performa: RAM 4 GB, penyimpanan 64 GB.
- Prioritas: ringan, stabil, responsif, hemat baterai, mudah dirawat.
- Bahasa antarmuka: Indonesia. Semua teks UI wajib melalui `app/src/main/res/values/strings.xml`, jangan hardcode di Composable.

Tujuan: aplikasi pengunduh anime dengan pengelolaan unduhan lengkap dan pemutar video internal, dibangun bertahap.

Jangan mengklaim fitur selesai bila implementasi dan pengujiannya belum benar-benar dilakukan.

---

## 2. Fakta konfigurasi yang harus dipakai (jangan ditebak)

Diambil dari `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, dan wrapper:

| Item | Nilai |
|---|---|
| Namespace / applicationId | `com.kuramanime.downloader` |
| Gradle wrapper | 8.13 |
| AGP | 8.13.2 |
| Kotlin | 2.3.21 |
| KSP | 2.3.15 |
| compileSdk / targetSdk | 36 |
| minSdk | 26 |
| Java / JVM target | 17 |
| Compose BOM | 2026.06.01 |
| Room | 2.8.5 |
| DataStore | 1.3.0 |
| Navigation Compose | 2.9.8 |
| versionCode / versionName | 4 / 0.1.2 |
| Branch CI | `main` |

Build release memakai R8 + resource shrinking (`app/build.gradle.kts`). Debug memakai suffix `applicationIdSuffix ".debug"`.

Dependency yang sudah ada: Core KTX, Lifecycle, Activity Compose, Compose (foundation/ui/material3), Navigation Compose, Room (runtime/ktx/compiler via KSP), DataStore Preferences, OkHttp 4.12.0, Jsoup 1.18.3, Coil 2.7.0 (`coil-compose`), JUnit + coroutines-test.

Catatan dependensi: WorkManager 2.12.0 (pengecekan langganan) dan Media3 1.11.1 (pemutar) sudah terpasang. Jangan menambah pustaka baru tanpa memperbarui `libs.versions.toml` + `app/build.gradle.kts`.

---

## 3. Struktur paket aktual

```
android/app/src/main/java/com/kuramanime/downloader/
├── AppContainer.kt            # wiring dependency manual
├── KuramaApplication.kt
├── MainActivity.kt
├── data/
│   ├── local/                 # Room: KuramaDatabase, dao/, entity/, model/, Converters
│   ├── log/                   # FileLogger, LogRepository
│   ├── preferences/           # AppSettings, SettingsRepository, SettingsSanitizer, ThemeMode
│   └── repository/            # Dashboard, Download, History, Subscription
├── ui/
│   ├── components/            # Common.kt, Labels.kt
│   ├── navigation/            # Destinations.kt
│   ├── screens/<fitur>/       # Screen + ViewModel per fitur
│   ├── theme/
│   └── viewmodel/             # AppViewModelProvider (factory manual)
└── util/                      # Formatters.kt
```

Rencana penambahan (sesuai tahap):
- `data/remote/` berisi HTTP client, scraper, ekstraktor mirror, dan pemuat tautan episode (Tahap 2, aktif).
- `downloader/` berisi `DownloadEngine`, `DownloadStorage`, `DownloadService`, dan `DownloadNotifications` (Tahap 3, aktif).
- `ui/screens/player/` untuk Media3 (Tahap 4, aktif).
- `data/backup/` untuk cadangan JSON langganan dan preferensi (Tahap 5, aktif).
- `work/` berisi `SubscriptionCheckWorker` (WorkManager 2.12.0): pengecekan periodik sesuai `subscription_interval_hours` (pilihan 1/3/6/12/24 jam, bawaan 3) saat aplikasi tertutup, hanya untuk mode Notifikasi karena unduhan dari latar belakang dibatasi Android. `SubscriptionChecker` juga dipanggil saat aplikasi dibuka dan dari tombol periksa manual, dengan batas interval yang sama dan waktu percobaan disimpan di `last_subscription_check`.

Aturan:
- Ikuti pola yang ada: Repository untuk akses data, ViewModel + `StateFlow<UiState>`, factory di `AppViewModelProvider`, dependency dirakit di `AppContainer`.
- Jangan membuat lapisan abstraksi berlebihan atau God Class. Satu file fokus pada satu tanggung jawab.
- Jangan menggandakan util yang sudah ada di `util/` atau `ui/components/`.

---

## 4. Lingkungan kerja dan validasi

Pengguna sering mengoding dari HP Android.

- **Jangan menjalankan Gradle, build, atau unit test secara lokal** kecuali pengguna meminta eksplisit.
- Validasi build dan test dilakukan lewat GitHub Actions (`.github/workflows/android.yml`): `:app:assembleDebug` lalu `:app:testDebugUnitTest`, JDK 17, platform android-36.
- Jangan mengklaim build/test berhasil sebelum workflow pada commit yang sama hijau.
- Pemeriksaan statis boleh dilakukan: `git diff --check`, cek import tidak terpakai, cek TODO/placeholder, cek perubahan file yang tidak relevan.
- Untuk membandingkan perilaku scraping dengan implementasi referensi, skrip Python di folder induk boleh dijalankan dengan `python3` (bukan bagian build Android).
- Semua konfigurasi harus bisa diedit lewat editor teks di HP.

Sebelum mengubah kode:
1. Baca `AGENTS.md` ini.
2. Baca `app/build.gradle.kts` dan `gradle/libs.versions.toml` bila menyentuh dependency/build.
3. Periksa `.github/workflows/android.yml`.
4. Periksa `git status` dan `git log -5` **jika** working copy benar-benar berupa repo Git. Pada working copy yang diberikan ke agent, folder `.git` bisa tidak tersedia; jangan mengarang branch, hash, atau status.
5. Pahami pola layar/ViewModel/Repository yang sudah ada.

`README.md` memuat dokumentasi singkat dan changelog. Setiap rilis wajib punya heading persis `## Rilis <versi>` di sana; job rilis mengambil catatan rilis dari section itu. Jangan mengklaim fitur yang belum selesai.

---

## 5. UI/UX

- Tema utama dark cinematic dengan aksen ungu (`ui/theme/Theme.kt`). Tema terang sudah tersedia.
- Poster memakai Coil (`ui/components/Poster.kt`) dengan User-Agent situs; sediakan latar gradien agar tetap rapi bila gambar gagal dimuat.
- Navigasi memakai `KuramaDestination` dan bottom bar 5 menu sesuai desain: Beranda, Unduhan, Riwayat, Langganan, Pengaturan. Pencarian dibuka dari ikon di app bar Beranda; menu Lainnya dibuka dari Pengaturan. Tab aktif ditentukan dari layar tingkat atas terakhir pada back stack, jadi layar turunan menandai tab asalnya tanpa pemetaan tetap ke Beranda. Setiap ketukan menu bottom bar membuka layar utama tab itu (`popUpTo` ke start + `launchSingleTop`, tanpa `restoreState`); jangan mengaktifkan `restoreState` lagi karena Pengaturan akan terbuka di layar turunan terakhir (mis. Log) setelah berpindah tab.
- Splash singkat di `ui/SplashScreen.kt` (logo, wordmark, tagline, bilah kemajuan) tampil ±1,1 detik dari `MainActivity` sebelum `KuramaApp`; tidak memakai pustaka splash tambahan.
- Layar yang sudah ada: Home, Search, AnimeDetail, EpisodeLinks, Downloads, Subscriptions, More, History, FailedQueue, Stats, Logs, Settings, About.
- Layar yang direncanakan: Pemutar video, Backup & restore.
- Setiap layar wajib punya keadaan: loading, data tersedia, kosong, error, dan retry bila memungkinkan.
- Jangan membuat tombol/menu palsu yang terlihat berfungsi tetapi belum diimplementasikan. Fitur yang belum jadi diberi catatan status (contoh `StageNote`) dan dihapus catatannya saat benar-benar aktif.
- Hindari blur/shadow/gradient berat dan animasi kompleks. Gunakan komponen yang sudah ada di `ui/components/Common.kt` sebelum membuat komponen baru.

---

## 6. Scraping dan ekstraksi (Tahap 2)

- Implementasi di Kotlin, modul terpisah di `data/remote/`: `AnimeScraper`, `MirrorExtractor`, `EpisodeLinkLoader`, dan `KuramaHttpClient`. Pengunduhan berkas ada di `downloader/DownloadEngine`.
- Library jaringan/parsing: Jsoup dan/atau OkHttp, hanya bila memang diperlukan dan sudah ditambahkan ke Gradle.
- Acuan selector dan alur: `../kurama-dl.py` (fungsi `parse_search_results`, `parse_anime_episodes_from_html`, `extract_anime_title`, `parse_episode_page_links`, `resolve_site_base`).
- Hal yang wajib ditangani: judul & URL anime, daftar episode lintas halaman, detail episode, mirror/kualitas, perubahan domain situs, serta error yang bisa dipahami pengguna.
- Jangan mengarang URL, selector, atau hasil scraping. Jangan menganggap semua konten tersedia dari HTML statis; sebagian tombol unduhan dirender JavaScript.
- Jangan menyimpan token/kredensial rahasia di source code, dan jangan melewati autentikasi, CAPTCHA, DRM, atau pembatasan akses.
- Tautan unduhan dinamis: `EpisodeLinkLoader` mengirim POST ke domain dari `#appUrl` halaman, mengulang POST (bukan GET) ketika situs mengalihkan domain, lalu mencoba sekali lagi dengan token baru bila balasan belum berisi tautan. Jangan memakai redirect otomatis OkHttp untuk POST: pada 301/302/303 OkHttp mengubahnya menjadi GET, isi formulir hilang, dan situs membalas halaman "Terjadi kesalahan saat mengambil tautan unduh" sehingga aplikasi menampilkan pesan tautan belum siap. `KuramaHttpClient.postClient` (`followRedirects = false`) yang menangani ini.
- Ketahanan jaringan: layar tautan menampilkan progres bertahap (`EpisodeLoadStage`) dan `EpisodeLinksViewModel` mengulang beberapa putaran dengan jeda sebelum menyimpulkan hasil, dibatasi `withTimeoutOrNull` 90 detik. Kegagalan jaringan/token (`SiteException`) dibedakan dari situs yang memang belum menyiapkan tautan (`LinksNotReadyException`): yang pertama menampilkan layar galat dengan tombol coba lagi, yang kedua menampilkan keadaan kosong dengan tombol coba lagi. Cache tautan `data/remote/EpisodeLinkCache.kt` menyimpan hasil sukses di memori (maksimal 8 episode, berlaku 10 menit, hanya entri yang punya tautan) dan dipakai `AnimeRepository.episodeMirrors`, termasuk oleh fallback mirror pengunduh; kegagalan tidak pernah disimpan, dan batasnya jangan dinaikkan tanpa alasan karena cache hidup selama proses aplikasi.
- Resolver per layanan dipisah agar mudah diperbaiki. `GofileResolver.kt` (port proyek SamehadakuDL) membuat akun tamu `POST https://api.gofile.io/accounts`, mengirim `X-Website-Token` (SHA-256 user-agent + bahasa + token akun + slot 4 jam + salt; salt diekstrak dari `https://gofile.io/js/wt.obf.js`, cadangan `KNOWN_SALTS`), lalu memilih berkas terbesar dan mengembalikan cookie `accountToken`. Acefile memakai `GET /f/<id>` untuk cookie lalu `GET /service/mirror_download/<id>`; mirror kosong berarti unduhan hanya tersedia lewat login.

---

## 7. Download manager (Tahap 3)

Sudah aktif di `downloader/`:

- Antrean dengan batas unduhan paralel mengikuti pengaturan "Koneksi paralel" (default 3, rentang 1–8 di `SettingsSanitizer`).
- Resume lewat HTTP `Range` bila server membalas `206`; bila server menolak (`416`), berkas sementara dihapus dan unduhan dimulai ulang sekali.
- Pause, resume, retry manual, dan batalkan (menghapus berkas sementara) dari layar Unduhan.
- Penyimpanan ke folder khusus aplikasi, atau ke folder pilihan pengguna lewat Storage Access Framework (`folderUri` di DataStore).
- Progres disimpan per 500 ms ke Room; unduhan yang masih `DOWNLOADING` atau `PENDING` saat proses aplikasi mati diubah menjadi `PAUSED` ketika aplikasi dimulai lagi.
- Notifikasi progres memakai foreground service bertipe `dataSync` yang berhenti sendiri saat antrean dan transfer selesai; pembaruan dibatasi satu kali per detik.
- Transfer yang berhenti sebelum `Content-Length` terpenuhi dianggap gagal, bukan selesai.
- Fallback mirror: bila satu tautan gagal, mesin mengambil ulang daftar mirror dari halaman episode (`episodeUrl` di entitas unduhan) lalu mencoba mirror lain dengan kualitas dan ekstensi berkas yang sama, maksimal dua perpindahan per unduhan. Berkas parsial mirror lama dibuang sebelum pindah.
- Cek ruang penyimpanan memakai `Content-Length` respons dan `StatFs` volume folder aplikasi; untuk folder SAF kapasitas tidak bisa dibaca lewat `DocumentsContract`, jadi pemeriksaan dilewati dan kegagalan tulis dilaporkan sebagai error.

Belum diimplementasikan: pengaturan jumlah koneksi per berkas dan pembersihan otomatis berkas sementara. Izin `POST_NOTIFICATIONS` dideklarasikan di manifest dan diminta sekali saat aplikasi dibuka pada Android 13+.

Aturan:
- Jangan membuat service permanen; service hanya hidup selama ada transfer.
- Jangan menghapus file pengguna tanpa tindakan eksplisit. `cancel` menghapus berkas sementara; berkas selesai hanya dihapus bila pengguna menghapusnya sendiri.
- Berkas `.part` belum dipakai; berkas sementara memakai nama tujuan dan diselesaikan saat status menjadi `COMPLETED`.

## 8. Pemutar video (Tahap 4)

`ui/screens/player/PlayerScreen.kt` memakai Media3 ExoPlayer + `PlayerView` (`media3-exoplayer` dan `media3-ui` 1.11.1). Sumbernya tautan mirror episode yang sama dengan unduhan, tetapi lebih dulu diubah menjadi berkas media langsung oleh `data/remote/MediaResolver.kt` (port alur `kurama-dl.py`: kDrive/kTurbo lewat API Kuramadrive, pixeldrain, Google Drive, MediaFire, Dropbox, Gofile, Acefile, Krakenfiles; MEGA ditolak dengan pesan jelas karena terenkripsi AES-CTR), lalu dikirim dengan `Referer`, User-Agent situs, dan header tambahan dari resolver. Sudah ada: autoplay, kontrol bawaan (play/pause/seek), kecepatan 0,5×–2×, layar tetap menyala, jeda saat aplikasi tidak terlihat, pesan gagal berbahasa Indonesia dengan tombol coba ulang, serta resume posisi tontonan per episode (`PlaybackPositionStore`, DataStore `playback`, posisi disimpan tiap 5 detik dan saat layar ditinggalkan; episode yang hampir selesai mulai dari awal). Belum ada: playlist episode, subtitle/audio track, gesture, dan PiP. Player wajib dilepas saat layar ditinggalkan; jangan membundel codec besar. Tombol putar di layar tautan hanya aktif bila `MediaResolver.canPlay(url)` bernilai true (host punya alur resolve, atau tautan langsung ke berkas media); host seperti MEGA dan host tak dikenal dinonaktifkan dengan keterangan singkat supaya pemutar tidak menerima halaman mirror. Daftar `STREAMABLE_HOSTS` harus sejalan dengan cabang `when` di `resolve()`. Urutan baris di layar tautan wajib mengikuti urutan situs (mis. extra 1, 2, 3 lalu host lain); jangan mengurutkan ulang berdasarkan kemampuan putar.

## 9. Database dan penyimpanan

- Room untuk data terstruktur, DataStore untuk preferensi.
- Skema Room saat ini versi 2 (`data/local/KuramaDatabase.kt`, migrasi 1→2 menambah `episodeUrl`). Perubahan skema **wajib** migration; jangan memakai `fallbackToDestructiveMigration`.
- Jangan mengubah nama key DataStore (`theme_mode`, `download_folder_uri`, `default_quality`, `default_source`, `max_connections`, `notifications_enabled`, `subscription_interval_hours`, `last_subscription_check`, dan awalan `pos_` pada store `playback`) atau nama enum tersimpan (`DOWNLOADING`, `COMPLETED`, `FAILED`, status lain, mode langganan) tanpa migration.
- Jangan menyimpan file video ke database.

## 10. Logging dan error

- Gunakan `FileLogger`/`LogRepository` yang sudah ada. Jangan mencatat password, token, cookie, atau data autentikasi.
- Layar Log membaca format `tanggal [LEVEL] [TAG] pesan`; filter kategori wajib memakai pola itu (bukan awal baris). Baris yang terlihat dapat disalin ke papan klip atau diekspor ke berkas `.txt` lewat Storage Access Framework (`LogRepository.export`).
- Jangan menampilkan stack trace ke pengguna. Tampilkan pesan singkat berbahasa Indonesia, sedetail mungkin untuk diagnosa internal.
- Setiap batas jaringan, penyimpanan, dan parsing wajib menangani error (timeout, koneksi gagal, HTTP error, HTML berubah).

## 11. Dependency

Sebelum menambah dependency: pastikan fitur membutuhkannya, cek ukuran dan kompatibilitas dengan versi di atas, cek apakah Android sudah menyediakan fungsi serupa, dan pakai versi stabil.

Jangan mengganti versi Kotlin/AGP/Gradle/SDK/library utama tanpa alasan jelas dan persetujuan pengguna. Jika menambah dependency, jelaskan dampaknya terhadap ukuran APK.

## 12. Performa dan ukuran APK

- R8 dan resource shrinking wajib tetap aktif di release.
- Hindari dependency besar bila bisa dibuat dengan komponen Android.
- Pagination untuk daftar panjang; jangan memuat semua episode/hasil sekaligus tanpa batas.
- Cache harus punya batas dan pembersihan.
- Jangan melakukan pekerjaan berat di main thread (`Dispatchers.IO` untuk jaringan/disk).

## 13. Git dan CI

- Branch CI: `main`. Jangan menebak branch lain.
- Jangan menimpa perubahan pengguna, jangan hapus file yang tidak terkait.
- Sebelum commit: periksa `git diff`, jalankan `git diff --check`, pastikan tidak ada file rahasia.
- Commit dengan pesan bahasa Indonesia yang ringkas. Push/tag hanya bila pengguna meminta.
- Jangan pernah commit: `local.properties`, `*.jks`, `*.keystore`, `keystore.properties`, file secret, `build/`, `.gradle/`, `app/build/`.
- Jika CI gagal: baca log, perbaiki penyebabnya, jangan menghapus test atau mematikan pemeriksaan agar hijau.

## 14. Versi dan release

- `versionCode` harus selalu naik dan tidak boleh dipakai ulang.
- Jangan menaikkan minor/major tanpa persetujuan.
- Release harus signed dengan mekanisme aman; jangan publikasikan APK unsigned sebagai release final.
- Jangan membuat tag release sebelum workflow pada commit yang sama hijau.
- Setelah build release, periksa ukuran APK dan DEX.
- Signing build membaca `keystore.properties` di root repo (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Berkas itu dan `keystore/*.jks` tidak boleh di-commit.
- CI mengisi keempat nilai dari secret `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Jangan pernah menampilkan isi secret di log atau jawaban.
- Tag `v<versi>` menjalankan job rilis: guard `versionName` == tag == heading README, verifikasi signature APK, lalu publikasi `kuramanime-dl-v<versi>.apk` dan `SHA256SUMS`.
- Validasi build signed tanpa tag: `gh workflow run "Android CI" --ref main -f release=true`.
- Tag push melewati job test; pastikan test hijau di `main` untuk commit yang sama sebelum tag.
- Jangan menambahkan `REQUEST_INSTALL_PACKAGES`, pemasang APK di dalam aplikasi, `requestLegacyExternalStorage`, atau `FileProvider` untuk APK pembaruan. Pola itu memicu peringatan Play Protect. Pembaruan hanya membuka halaman rilis resmi di peramban.
- Jangan meminta izin runtime otomatis saat aplikasi atau layar dibuka. Setiap izin diajukan lewat `PermissionPrompt` setelah pengguna menekan tombol, dan penolakan tidak boleh memblokir fitur utama.

## 15. Tahap pengembangan

1. **Tahap 1 — Fondasi: selesai.** Identitas, Gradle, tema, navigasi, Room v1, DataStore, log, 11 layar dasar.
2. **Tahap 2 — Mesin anime: selesai di kode.** Scraper beranda, pencarian, parser daftar episode, metadata detail, ekstraksi mirror, resolver sumber. Menunggu validasi CI.
3. **Tahap 3 — Download manager: selesai di kode.** Antrean, progres, pause/resume/cancel, retry manual, resume Range, folder SAF, notifikasi foreground, cek ruang penyimpanan, dan fallback mirror. Menunggu uji perangkat.
4. **Tahap 4 — Video player Media3: selesai di kode.** Streaming mirror lewat ExoPlayer, kontrol dasar, kecepatan putar, dan penanganan gagal. Resume posisi, subtitle, gesture, dan PiP belum ada. Menunggu uji perangkat.
5. **Tahap 5 — Langganan, notifikasi, statistik, diagnostik, backup/restore.** Selesai di kode; menunggu uji perangkat. Langganan bisa ditambah dari detail anime, dinonaktifkan, dan dihapus. Sudah ada `SubscriptionChecker` (bandingkan episode terbaru situs dengan `lastEpisode`, batas interval sesuai pengaturan, kunci `last_subscription_check`), notifikasi per anime, mode per langganan (Otomatis/Notifikasi/Nonaktif) dengan chip di layar Langganan, batas episode baru per langganan yang bisa diubah dari layar Langganan, dan auto-unduh episode baru untuk mode Otomatis (menghormati `maxNewEpisodes`, `quality`). Backup/restore ada di layar Lainnya: `data/backup/BackupManager.kt` menulis JSON berisi langganan dan preferensi ke berkas pilihan pengguna lewat SAF (`CreateDocument`/`OpenDocument`), lalu memulihkannya dengan upsert per `animeUrl`. Berkas video, antrean unduhan, dan riwayat tidak ikut dicadangkan. WorkManager (`work/SubscriptionCheckWorker.kt`, interval dari pengaturan, jadwal unik bernama `subscription-check`) menjalankan pengecekan saat aplikasi tertutup untuk mode Notifikasi; unduhan otomatis tetap dijalankan saat aplikasi dibuka. Layar Statistik menghitung total ukuran dari riwayat serta sebaran kualitas dan sumber (maksimal tiga baris teratas). Notifikasi episode baru dikirim satu per anime (`SubscriptionUpdate` berisi episode terbaru) dengan ID notifikasi dari `animeUrl.hashCode()`; ketukan membawa extra `MainActivity.EXTRA_EPISODE_*` dan `MainActivity` meneruskannya sebagai `EpisodeTarget` ke `KuramaApp`, yang menaruh tab Langganan di bawah layar tautan agar tombol kembali wajar. Activity memakai `launchMode="singleTop"` + `onNewIntent`, dan ekstra URL dibersihkan setelah dipakai supaya perputaran layar tidak membuka ulang episode.
6. **Tahap 6 — Optimasi ukuran, RAM, baterai, stabilitas jaringan.**
7. **Tahap 7 — Release.**

Setiap tahap harus menghasilkan kode terorganisasi dan tidak merusak fitur sebelumnya. Fitur besar dipecah menjadi bagian yang bisa diperiksa.

## 16. Format laporan pekerjaan

Setelah menyelesaikan tugas, laporkan dengan bahasa Indonesia ringkas:

1. Apa yang dikerjakan.
2. File yang ditambahkan/diubah.
3. Fitur yang sudah berfungsi.
4. Fitur yang masih placeholder.
5. Hasil pemeriksaan statis.
6. Hasil GitHub Actions (jika dijalankan).
7. Masalah yang tersisa.
8. Langkah berikutnya.

Jangan menulis "selesai 100%" tanpa bukti, dan jangan menyebut aplikasi sudah diuji di perangkat bila belum.

---

## Prinsip utama

Kuramanime Downloader harus tetap ringan, profesional, stabil, mudah dikembangkan dari HP, dan menjaga data pengguna. Kualitas, kompatibilitas, dan stabilitas lebih penting daripada menambah banyak fitur dengan terburu-buru.
