# LA2NG Live — Ultra-Low Latency Subtitle & Translator (v16.0)

Aplikasi Android native berbasis **Kotlin & Jetpack Compose** untuk menerjemahkan audio sistem (internal) maupun mikrofon secara *real-time* lewat **Floating Overlay**, lengkap dengan **Terjemah Gambar (OCR)**, **Voice Profile & Text-to-Speech (WAV 24 kHz)**, **Riwayat Transkrip per sesi**, dan **4 bahasa antarmuka (`ID / EN / JA / AR`)**.

---

## Ringkasan Fitur Utama

- **Floating Subtitle Overlay Real-Time** (`SYSTEM_ALERT_WINDOW`) yang bisa digeser bebas, dilengkapi tombol **▶ Start / ■ Stop**, pemilih **Bahasa Target** inline (`ID-SLANG ▾`), dan panel pengaturan cepat **`⚙`** langsung di atas layar tanpa keluar dari aplikasi lain.
- **Mode Audio Fleksibel**: tangkap **Audio Internal** (Android 10+ `AudioPlaybackCaptureConfiguration`) untuk video/game/voice room, atau **Mikrofon** untuk percakapan langsung.
- **Sinkronisasi Dual-Buffer (Target-Triggered Rollover)**: baris teks asli (`inBuffer`) tidak pernah mereset dirinya sendiri — kedua baris di-flush ke riwayat dan direset bersamaan **hanya saat teks bahasa target (`outBuffer`) mencapai batas halaman** atau melewati jeda kalimat setelah ~72% penuh.
- **Mode Cepat Inggris & Arab Saja** (*Fast Mode: EN & AR Only*): opsi untuk membatasi deteksi bahasa sumber hanya pada ucapan bahasa Inggris & Arab agar *delay* terjemahan lebih rendah.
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

## Galeri Screenshot & Penjelasan Antarmuka

### 1. Layar Utama & Konfigurasi Koneksi
| Layar Utama (API Key Disembunyikan) | Pengaturan Subtitle & Riwayat Ringkas | Layar Utama (API Key Ditampilkan) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-home-main.jpg" width="240" alt="Layar Utama"> | <img src="docs/screenshots/02-subtitle-settings-and-history.jpg" width="240" alt="Pengaturan Subtitle"> | <img src="docs/screenshots/10-home-with-api-key.jpg" width="240" alt="API Key Ditampilkan"> |

- **Layar Utama** (`01-home-main.jpg`): header dengan ikon LA2NG Live, tagline tetap bahasa Inggris (`Ultra-Low Latency Subtitle`), indikator status (`Off / Standby / Live`), tombol Riwayat & Menu **`☰`** yang terpisah rapi (`Box` `38dp × 38dp`), tombol utama **Show Floating Overlay**, pintasan **Image Translate** & **Voice & TTS**, serta pemilih **Internal Audio / Microphone**, **Target Language (`Indonesian Slang (Gaul)`)**, dan **Fast Mode: English & Arabic Only**.
- **Pengaturan Subtitle & Riwayat Ringkas** (`02-subtitle-settings-and-history.jpg`): kontrol **Show Original Text**, **Echo Target Language**, slider **Overlay Opacity** (35%–100%), **Subtitle Font Size** (10–28 sp), dropdown **Subtitle Font Family**, dan pratinjau riwayat terbaru.
- **API Key Ditampilkan** (`10-home-with-api-key.jpg`): kotak input API Key hanya muncul bila toggle *Show API Key Field* aktif di drawer pengaturan.

### 2. Riwayat Transkrip, Drawer Pengaturan & Panduan
| Riwayat Transkrip | Drawer Pengaturan (`☰`) | Panduan Penggunaan |
| :---: | :---: | :---: |
| <img src="docs/screenshots/03-transcript-history-dialog.jpg" width="240" alt="Riwayat Transkrip"> | <img src="docs/screenshots/04-settings-drawer.jpg" width="240" alt="Drawer Pengaturan"> | <img src="docs/screenshots/05-how-to-use-guide.jpg" width="240" alt="Panduan Penggunaan"> |

- **Riwayat Transkrip** (`03-transcript-history-dialog.jpg`): menampilkan sesi yang tersimpan otomatis (`Start → Stop`), lengkap dengan teks asli & terjemahan. Pada v16.0, judul dialog sudah terlokalkan penuh mengikuti bahasa UI.
- **Drawer Pengaturan** (`04-settings-drawer.jpg`): panel sisi kanan berisi pilihan **Interface Language (`ID / EN / JA / AR`)**, **App Theme** (*Midnight Cyan*, *Espresso Gold*, *Clean Light*), **Status Notification**, **Remember API Key**, **Show API Key Field**, ditambah **Reset Pengaturan** dan **Dukung Pengembang** di v16.0.
- **Panduan Penggunaan** (`05-how-to-use-guide.jpg`): langkah ringkas 1–4 dari tempel API Key hingga kontrol overlay & menu **`☰`**.

### 3. Voice Profile & Text-to-Speech (TTS)
| Input Profil & Teks TTS | Audio Siap Diputar & Diunduh |
| :---: | :---: |
| <img src="docs/screenshots/06-voice-tts-input.jpg" width="240" alt="Input Voice & TTS"> | <img src="docs/screenshots/07-voice-tts-generated.jpg" width="240" alt="Hasil Voice & TTS"> |

- **Input Profil & Teks TTS** (`06-voice-tts-input.jpg`): pilih karakter suara neural Gemini, rekam atau impor sampel suara lokal, ketik teks, lalu tekan **Generate TTS Audio**.
- **Hasil Voice & TTS** (`07-voice-tts-generated.jpg`): pada v16.0, tombol **Play** bereaksi menjadi **Stop** saat audio diputar (dan otomatis kembali saat selesai), tombol **Download WAV** berubah menjadi **Tersimpan! ✓** setelah disimpan ke `Music/LA2NG/`, dan label status mengikuti bahasa UI aktif.

### 4. Floating Overlay (Standby & Panel Pengaturan Inline)
| Overlay Mode Standby | Panel Pengaturan Overlay (`⚙`) |
| :---: | :---: |
| <img src="docs/screenshots/08-overlay-standby.jpg" width="240" alt="Overlay Standby"> | <img src="docs/screenshots/09-overlay-settings-panel.jpg" width="240" alt="Panel Pengaturan Overlay"> |

- **Overlay Mode Standby** (`08-overlay-standby.jpg`): tampilan ramping saat menunggu audio dengan badge bahasa target (`ID-SLANG ▾`), tombol **▶ Start**, ikon **`⚙`**, dan **`✕`**.
- **Panel Pengaturan Overlay** (`09-overlay-settings-panel.jpg`): pengaturan *real-time* langsung di atas layar untuk **Echo Bahasa Target**, **Hanya EN & AR (Cepat)**, **Transparansi Overlay**, **Ukuran Font Subtitle**, dan **Jenis Font Subtitle**.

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
├── docs/screenshots/           # 10 screenshot dokumentasi UI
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
