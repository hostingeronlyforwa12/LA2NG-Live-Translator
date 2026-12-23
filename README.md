# LA2NG Live — Android Ultra-Low Latency Subtitle Overlay

Aplikasi Android native (**Kotlin + Jetpack Compose**) bertema modern **Midnight Navy + Cyan + Champagne Gold** selaras ikon **LA2NG Live**.

## Fitur Utama (v4.0)
- **Ultra-Low Latency Pipeline**: Audio capture **1.280 byte (40 ms)** dengan `THREAD_PRIORITY_URGENT_AUDIO`, `Channel(DROP_OLDEST)` anti-penumpukan lag, dan render subtitle **instan** tanpa antrean delay.
- **Branded Icon & UI Modern**: Menggunakan icon **LA2NG Live** di launcher (semua density `mipmap-*`) dan logo header.
- **Menu Baris 3 (`☰`) di Pojok Kanan**: Drawer pengaturan untuk ganti tema (**Midnight Cyan**, **Espresso Gold**, **Clean Light**), kontrol **Notifikasi Status**, **Simpan API Key otomatis**, dan **Panduan Penggunaan**.
- **Floating Overlay Mandiri**: Tombol **▶ Start / ■ Stop** dan **✕** langsung di overlay tanpa perlu kembali ke aplikasi utama.
- **Hint & How to Use Interaktif**: Banner *Tip Cepat*, *feature chips*, dan ikon di setiap baris pengaturan.

## Build APK Otomatis via GitHub Actions
1. Ekstrak `LA2NG-Live-Android-GitHub-v4.zip`.
2. Upload seluruh isinya ke repository GitHub (branch `main`), termasuk `.github/workflows/build-apk.yml`.
3. Buka tab **Actions** → tunggu selesai → unduh **`SuaraLive-Debug-APK`** → install di HP Android 10+.
