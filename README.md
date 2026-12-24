# LA2NG Live — Ultra-Low Latency Subtitle & Translator (v16.0)

Aplikasi Android native berbasis **Kotlin & Jetpack Compose** untuk menerjemahkan audio sistem (internal) maupun mikrofon secara *real-time* lewat **Floating Overlay**, lengkap dengan **Terjemah Gambar (OCR)**, **Voice Profile & Text-to-Speech (WAV 24 kHz)**, **Riwayat Transkrip per sesi**, dan **4 bahasa antarmuka (`ID / EN / JA / AR`)**.

---

## Ringkasan Fitur Utama

- **Floating Subtitle Overlay Real-Time** (`SYSTEM_ALERT_WINDOW`) yang bisa digeser bebas, dilengkapi tombol **▶ Start / ■ Stop**, pemilih **Bahasa Target** inline (`ID-SLANG ▾`), dan panel pengaturan cepat **`⚙`** langsung di atas layar tanpa keluar dari aplikasi lain.
- **Mode Audio Fleksibel**: tangkap **Audio Internal** (Android 10+ `AudioPlaybackCaptureConfiguration`) untuk video/game/voice room, atau **Mikrofon** untuk percakapan langsung.
- **Sinkronisasi Dual-Buffer (Target-Triggered Rollover)**: baris teks asli (`inBuffer`) tidak pernah mereset dirinya sendiri — kedua baris di-flush ke riwayat dan direset bersamaan **hanya saat teks bahasa target (`outBuffer`) mencapai batas halaman** atau melewati jeda kalimat setelah ~72% penuh.
- **Mode Cepat Inggris & Arab Saja** (*Fast Mode: EN & AR Only*): membatasi deteksi bahasa sumber hanya pada ucapan bahasa Inggris & Arab agar *delay* terjemahan lebih rendah.
- **14 Bahasa Target**:
  - `id` — Bahasa Indonesia
  - `id-slang` — **Indonesian Slang (Gaul)** *(dipetakan ke kode BCP-47 `id` dengan instruksi gaya bahasa kasual sehari-hari)*
  - `en` — English
  - `ja` — 日本語 (Japanese)
  - `ko` — 한국어 (Korean)
  - `zh` — 中文 (Mandarin)
  - `es` — Español (Spanish)
  - `ar` — العربية (Arabic)
  - `fr` — Français (French)
  - `tl` — Tagalog (Filipino)
  - `th` — ไทย (Thai)
  - `it` — Italiano (Italian)
  - `ru` — Русский (Russian)
  - `de` — Deutsch (German)
- **4 Bahasa Antarmuka (UI)** yang menyeluruh: **Bahasa Indonesia (`ID`)**, **English (`EN`)**, **日本語 (`JA`)**, dan **العربية (`AR`)** — dengan tagline `"Ultra-Low Latency Subtitle"` tetap dalam bahasa Inggris.
- **Terjemah Gambar (OCR)**: pilih gambar dari galeri, ekstrak teks & terjemahkan lewat `gemini-2.5-flash`, lalu salin hasilnya.
- **Voice Profile & Text-to-Speech (TTS)**: rekam atau impor sampel suara lokal (`voice_profiles.json`), pilih karakter suara neural Gemini (`Kore`, `Puck`, `Aoede`, `Charon`, `Fenrir`, `Leda`, `Orus`, `Zephyr`), ubah teks menjadi audio **WAV 24 kHz 16-bit mono**, putar langsung (tombol reaktif `Play` ↔ `Stop`), dan simpan ke `Music/LA2NG/` lewat `MediaStore`.
  > *Catatan teknis:* Gemini REST API standar (`gemini-2.5-flash-preview-tts`) menggunakan suara neural bawaan dan belum mendukung kloning bobot suara mentah (*zero-shot voice cloning*). Rekaman/impor suaramu disimpan sebagai profil lokal yang dipasangkan dengan suara neural Gemini pilihan.
- **Riwayat Transkrip Otomatis per Sesi**: semua baris dari **▶ Start** hingga **■ Stop** digabung menjadi 1 sesi utuh di `la2ng_history.json` (lengkap dengan teks asli, terjemahan, timestamp, **Salin Semua**, dan **Hapus**). Sesi kosong (`0 baris`) otomatis disaring.
- **Privasi & Kontrol Pengaturan**: toggle **Simpan API Key**, toggle **Tampilkan Kolom API Key** (untuk menyembunyikan kotak kunci dari layar utama tanpa menghapus key tersimpan), **Reset Pengaturan** (dengan dialog konfirmasi, tetap menjaga API Key), dan tombol **Dukung Pengembang**.

---

## Arsitektur Teknis & Alur Data

| Komponen | File Utama | Tanggung Jawab Teknis |
|---|---|---|
| **UI & State** | `ui/MainScreen.kt` | Jetpack Compose Material 3, edge-to-edge dengan `statusBarsPadding()` & `navigationBarsPadding()`, right-side `ModalNavigationDrawer`, dialog Riwayat, Panduan, Terjemah Gambar, dan Voice & TTS. |
| **Lokalisasi** | `model/AppStrings.kt` | Enum `UiLanguage` (`ID`, `EN`, `JA`, `AR`) dan kontrak `UiStrings` yang melokalkan seluruh teks aplikasi & dialog. |
| **Konfigurasi** | `model/TranslationConfig.kt` | Daftar 14 `LanguageOption`, `AudioSourceMode`, `AppThemeMode`, `SubtitleFontFamily`, dan `TranslationSettings`. |
| **Foreground Service** | `service/TranslationForegroundService.kt` | Mengelola `MediaProjection` + `FOREGROUND_SERVICE_MICROPHONE`, antrean `Channel<ByteArray>(capacity = 25, DROP_OLDEST)`, `appendSynced()`, `flushActiveBuffersToHistory()`, dan lifecycle sesi tunggal. |
| **Audio Capture** | `audio/InternalAudioCaptureManager.kt` | Merekam audio internal/mikrofon menjadi PCM 16-bit mono **16 kHz** untuk dikirim lewat WebSocket secara berkesinambungan. |
| **Live Translate Client** | `network/GeminiLiveTranslateClient.kt` | Koneksi WebSocket ke `models/gemini-4-live-translate`, fast-path filter pesan PCM, pemetaan `id-slang` → `id` + system instruction slang & mode cepat EN/AR. |
| **Image & TTS Client** | `network/GeminiMediaClient.kt` | REST API `gemini-2.5-flash` untuk OCR + terjemahan gambar (JPEG resize maks 1600px) dan `gemini-2.5-flash-preview-tts` (`temperature: 1.0`) yang membungkus PCM 24 kHz ke header WAV 44-byte. |
| **Voice Profile Store** | `audio/VoiceProfileManager.kt` | Perekaman `MediaRecorder` (AAC `.m4a` 24 kHz / 96 kbps), impor URI audio, playback `MediaPlayer` dengan callback selesai, dan persistensi metadata JSON. |
| **Floating Overlay** | `overlay/FloatingOverlayManager.kt` | Window `TYPE_APPLICATION_OVERLAY` yang dapat diseret, strip pemilih bahasa horizontal inline, dan panel **`⚙`** inline (Echo, EN/AR Only, Opacity, Font Size, Font Family) tanpa `PopupMenu` agar aman dari `BadTokenException`. |
| **History Store** | `data/TranscriptHistoryStore.kt` | Persistensi JSON sinkron di `filesDir/la2ng_history.json` (maks 50 sesi, 200 baris/sesi) dengan filter otomatis sesi kosong. |

---

## Galeri Screenshot & Penjelasan Teknis Antarmuka

### 1. Layar Utama, API Key & Konfigurasi Audio
| Layar Utama (API Key Disembunyikan) | Layar Utama (API Key Ditampilkan) | Koneksi & Pengaturan Subtitle |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-home-main.jpg" width="240" alt="Layar Utama"> | <img src="docs/screenshots/02-home-with-api-key.jpg" width="240" alt="API Key Ditampilkan"> | <img src="docs/screenshots/03-connection-and-subtitle-settings.jpg" width="240" alt="Koneksi & Pengaturan Subtitle"> |

- **Layar Utama (`01-home-main.jpg`)**: Header edge-to-edge dengan `statusBarsPadding()`, ikon resmi LA2NG Live, tagline terkunci dalam bahasa Inggris (`Ultra-Low Latency Subtitle`), indikator status (`Off / Standby / Live`), serta dua tombol `Box` berukuran tepat `38dp × 38dp` (Riwayat & **`☰`**) sehingga tidak terpengaruh batas sentuh minimum `48dp` dari Material 3. Kotak API Key disembunyikan secara aman tanpa menghapus nilainya di `SharedPreferences`.
- **API Key Ditampilkan (`02-home-with-api-key.jpg`)**: `OutlinedTextField` dengan `PasswordVisualTransformation()` yang hanya dirender saat `showApiKeyField == true`. Nilai kunci disimpan lokal di `la2ng_prefs` bila opsi *Remember API Key* aktif.
- **Koneksi & Pengaturan Subtitle (`03-connection-and-subtitle-settings.jpg`)**: Pengaturan sumber audio (`AudioPlaybackCaptureConfiguration` vs `AudioRecord` mic), dropdown 14 bahasa target termasuk `Indonesian Slang (Gaul)`, toggle *Fast Mode: English & Arabic Only* (menyisipkan instruksi pembatasan bahasa sumber pada setup WebSocket), slider transparansi overlay (`35%–100%`), ukuran font (`10–28 sp`), dan pemilih `SubtitleFontFamily`.

### 2. Hasil Terjemahan Sinkron, Riwayat & Pengaturan
| Hasil Terjemahan & Riwayat Ringkas | Dialog Riwayat Transkrip | Drawer Pengaturan (`☰`) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/04-subtitle-appearance-and-live-history.jpg" width="240" alt="Riwayat Ringkas"> | <img src="docs/screenshots/05-transcript-history-dialog.jpg" width="240" alt="Dialog Riwayat Transkrip"> | <img src="docs/screenshots/06-settings-drawer.jpg" width="240" alt="Drawer Pengaturan"> |

- **Hasil Terjemahan & Riwayat Ringkas (`04-subtitle-appearance-and-live-history.jpg`)**: Memperlihatkan sinkronisasi `appendSynced()` di dunia nyata — ucapan asli bahasa Inggris (`19:22:04`) dan terjemahan `Indonesian Slang` tersimpan berpasangan utuh dan hanya di-flush/reset saat buffer bahasa target penuh.
- **Dialog Riwayat Transkrip (`05-transcript-history-dialog.jpg`)**: Membaca sesi persisten dari `filesDir/la2ng_history.json` (menyaring otomatis sesi kosong `0 baris`). Judul dialog, pesan kosong, dan tombol aksi sudah sepenuhnya mengikuti `UiStrings` bahasa UI aktif (`EN` pada tangkapan layar ini).
- **Drawer Pengaturan (`06-settings-drawer.jpg`)**: Panel sisi kanan (`ModalDrawerSheet`) dengan `statusBarsPadding()` & `navigationBarsPadding()` untuk memilih **Interface Language (`ID / EN / JA / AR`)**, **App Theme** (*Midnight Cyan*, *Espresso Gold*, *Clean Light*), **Status Notification**, **Remember API Key**, **Show API Key Field**, **Reset Settings** (dengan konfirmasi & tetap menjaga API Key), serta **Support Developer** (membuka halaman dukungan eksternal lewat `Intent.ACTION_VIEW` tanpa menampilkan URL mentah).

### 3. Panduan, Image Translate, Voice & TTS, serta Floating Overlay
| Panduan Penggunaan | Image Translate (OCR) | Voice & TTS | Floating Overlay (`⚙`) |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/07-how-to-use-guide.jpg" width="200" alt="Panduan"> | <img src="docs/screenshots/08-image-translate-dialog.jpg" width="200" alt="Image Translate"> | <img src="docs/screenshots/09-voice-tts-dialog.jpg" width="200" alt="Voice & TTS"> | <img src="docs/screenshots/10-overlay-settings-panel.jpg" width="200" alt="Panel Overlay"> |

- **Panduan Penggunaan (`07-how-to-use-guide.jpg`)**: Dialog langkah 1–4 yang terlokalkan untuk alur awal penggunaan (API Key → izin overlay/audio → kontrol `▶ Start / ■ Stop` di layar → menu `☰`).
- **Image Translate (`08-image-translate-dialog.jpg`)**: Menggunakan `ActivityResultContracts.GetContent("image/*")`, gambar dikompres/di-resize maks `1600px` JPEG di `GeminiMediaClient.encodeUriToJpeg()` lalu dikirim ke `gemini-2.5-flash:generateContent` dengan format keluaran terstruktur `ORIGINAL:` dan `TRANSLATION:`.
- **Voice & TTS (`09-voice-tts-dialog.jpg`)**: Manajemen profil suara lokal (`VoiceProfileManager`, AAC `.m4a` 24 kHz / 96 kbps) yang dipasangkan dengan karakter suara neural Gemini (`Kore`, `Puck`, `Aoede`, `Charon`, `Fenrir`, `Leda`, `Orus`, `Zephyr`). Audio dihasilkan lewat `gemini-2.5-flash-preview-tts:generateContent` (`temperature: 1.0`) lalu dibungkus header RIFF/WAVE 44-byte (24 kHz 16-bit mono). Tombol **Play** berubah reaktif menjadi **Stop** saat diputar, dan **Download WAV** satu baris rapi yang berubah menjadi **Saved! ✓** setelah disimpan ke `Music/LA2NG/` via `MediaStore`.
- **Floating Overlay (`10-overlay-settings-panel.jpg`)**: Jendela `TYPE_APPLICATION_OVERLAY` dengan flag `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN` yang dapat diseret bebas. Tombol **`⚙`** membuka panel inline (tanpa `PopupMenu` agar bebas `BadTokenException`) untuk mengubah **Echo Bahasa Target**, **Hanya EN & AR (Cepat)**, **Transparansi Overlay**, **Ukuran Font Subtitle**, dan **Jenis Font Subtitle** secara *real-time* sekaligus menyimpannya ke `SharedPreferences`.

---

## Struktur Proyek

```text
├── .github/workflows/          # Workflow GitHub Actions (build APK otomatis)
├── app/
│   ├── build.gradle.kts        # Konfigurasi Android (compileSdk/targetSdk 35, minSdk 29, v16.0.0)
│   └── src/main/
│       ├── AndroidManifest.xml # Izin overlay, mic, dan FGS mediaProjection|microphone
│       ├── java/com/suaralive/translator/
│       │   ├── MainActivity.kt
│       │   ├── audio/          # InternalAudioCaptureManager, VoiceProfileManager
│       │   ├── data/           # TranscriptHistoryStore
│       │   ├── model/          # AppStrings, TranslationConfig
│       │   ├── network/        # GeminiLiveTranslateClient, GeminiMediaClient
│       │   ├── overlay/        # FloatingOverlayManager
│       │   ├── service/        # TranslationForegroundService
│       │   └── ui/             # MainScreen, Theme
│       └── res/                # Logo & icon LA2NG Live
├── docs/screenshots/           # 10 screenshot dokumentasi UI terbaru
└── README.md
```

---

## Cara Build APK (GitHub Actions)

Proyek ini diuji menggunakan:
- **JDK:** 17 (`temurin`)
- **Gradle:** 8.10.2
- **Perintah Build:**
  ```bash
  gradle assembleDebug --no-daemon
  ```
- **Target Android:** `minSdk = 29` (Android 10+), `targetSdk = 35` (Android 15).

---

## Dukungan

Jika aplikasi ini membantu, kamu bisa mendukung pengembangan LA2NG Live lewat [Saweria](https://saweria.co/la2ng).
