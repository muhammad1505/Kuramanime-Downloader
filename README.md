# Kuramanime Downloader

Aplikasi Android native (Kotlin + Jetpack Compose) untuk mencari anime,
mengunduh episode, dan memutarnya langsung di dalam aplikasi.

- Namespace / applicationId: `com.kuramanime.downloader`
- minSdk 26, compileSdk/targetSdk 36, JDK 17
- Repo Android ada di folder `android/`; workflow CI `.github/workflows/android.yml`

## Fitur

- Beranda, pencarian, detail anime, dan daftar episode lintas halaman.
- Unduhan dengan antrean, jeda/lanjut, retry, resume HTTP `Range`, folder
  pilihan pengguna, dan notifikasi progres.
- Pemutar Media3 dengan pilihan kualitas/mirror, kecepatan putar, resume posisi
  tontonan, serta episode berikutnya langsung diputar dari server dan kualitas
  yang sama (server lain dipakai bila sumber pertama gagal).
- Langganan anime dengan notifikasi episode baru dan auto-unduh.
- Riwayat, statistik, log, backup/restore langganan dan preferensi.
- Pembersihan riwayat unduhan selesai (opsional) dan Smart Storage untuk video
  yang sudah ditonton (default nonaktif).
- Pemeriksaan pembaruan lewat GitHub Releases; APK diunduh dari halaman rilis resmi di peramban.

## Build lokal

```bash
cd android
./gradlew :app:assembleDebug        # APK debug
./gradlew :app:testDebugUnitTest    # unit test
```

Build release memerlukan `keystore.properties` di `android/` (tidak pernah
di-commit):

```properties
storeFile=keystore/release.jks
storePassword=...
keyAlias=kuramanime
keyPassword=...
```

Tanpa berkas itu `:app:assembleRelease` tetap berjalan tetapi menghasilkan APK
unsigned, dan job rilis di CI akan menolak mengunggahnya.

## Secret rilis di GitHub

Isi lewat `gh secret set <nama>` atau Settings → Secrets and variables →
Actions. Nilai secret tidak boleh ditulis di repo, log, atau dokumentasi.

| Secret | Isi |
| --- | --- |
| `KEYSTORE_BASE64` | Isi biner `release.jks` yang di-encode base64 satu baris |
| `KEYSTORE_PASSWORD` | Password keystore |
| `KEY_ALIAS` | Alias kunci (default `kuramanime`) |
| `KEY_PASSWORD` | Password kunci |

Keystore asli wajib disimpan di tempat aman di luar repo. Kunci yang hilang
tidak bisa dibuat ulang: pengguna tidak akan bisa memasang pembaruan di atas
versi lama.

## Alur rilis

1. Naikkan `versionCode` (selalu bertambah) dan `versionName` (patch) di
   `app/build.gradle.kts`.
2. Tambahkan heading `## Rilis <versi>` di README ini. Catatan rilis di GitHub
   diambil dari section tersebut.
3. Commit dan push ke `main`, lalu tunggu job **Build debug dan unit test**
   hijau.
4. Validasi build signed tanpa tag:
   `gh workflow run "Android CI" --ref main -f release=true`, lalu tunggu job
   **Build release bertanda tangan** hijau.
5. Buat tag `v<versi>` dan push. Job rilis memeriksa `versionName` = tag =
   heading README, memverifikasi signature APK, lalu membuat GitHub Release
   berisi `kuramanime-dl-v<versi>.apk` dan `SHA256SUMS`.
6. Unduh artefak, jalankan `sha256sum -c SHA256SUMS`, lalu uji APK di perangkat.

Artefak release: `kuramanime-dl-v<versi>.apk` + `SHA256SUMS`. APK unsigned tidak
pernah dipublikasikan.

## Struktur singkat

```
android/app/src/main/java/com/kuramanime/downloader/
├── data/            # Room, DataStore, remote (scraper + resolver), repository
├── downloader/      # mesin unduhan, service, notifikasi
├── ui/              # Compose: screens, komponen, navigasi, tema
├── util/            # formatter
├── work/            # WorkManager pengecekan langganan
└── AppContainer.kt  # perakitan dependency manual
```

## Changelog

Rilis terbaru berada di bagian paling bawah.

## Rilis 0.1.0

Rilis pertama Kuramanime Downloader, dibagikan sebagai APK bertanda tangan.

- Episode berikutnya langsung diputar dengan server dan kualitas yang sama,
  tanpa kembali ke halaman tautan unduhan.
- "Lanjut tontonan" membuka sesi video terakhir pada posisi terakhir.
- Keterangan tab Selesai pada menu Unduhan kini konsisten dengan tab lain.
- Aturan hapus riwayat unduhan selesai (mulai 24 jam) bisa diatur di
  Pengaturan; berkas video tidak ikut terhapus.
- Smart Storage dapat menghapus video yang sudah ditonton setelah masa tenggang
  (default nonaktif).
- Pemeriksaan pembaruan aplikasi berfungsi setelah rilis pertama tersedia.

## Rilis 0.1.1

- Pemasang APK di dalam aplikasi dihapus: pembaruan kini membuka halaman rilis
  resmi di peramban, jadi aplikasi tidak lagi meminta izin memasang aplikasi.
- Izin penyimpanan lama (`requestLegacyExternalStorage`) dilepas; unduhan di
  Android 10 ke atas tetap memakai MediaStore.
- Catatan: peringatan Play Protect tidak bisa dijamin hilang untuk APK yang
  dipasang di luar Play Store. Perubahan ini menghapus pemicu utamanya.

## Rilis 0.1.2

- Aplikasi tidak lagi meminta izin apa pun saat dibuka. Notifikasi unduhan,
  akses video lama, tangkapan layar, dan Jangan Ganggu baru diajukan setelah
  Anda menyetujui dialog penjelasan di dalam aplikasi.
- Penolakan izin tidak memblokir fitur utama: unduhan tetap berjalan (tanpa
  notifikasi progres) dan video baru tetap tersimpan.
- Peringatan "aplikasi berbahaya" dari Play Protect tetap tidak bisa dijamin
  hilang untuk APK di luar Play Store, tetapi permintaan izin otomatis yang
  sering memicunya sudah dihilangkan.
