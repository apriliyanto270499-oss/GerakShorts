# GerakShorts — Studio Animasi YouTube Shorts & TikTok (Android Native)

Aplikasi Android native (**Kotlin + Jetpack Compose + Material 3**) untuk membuat video animasi vertikal **9:16** siap unggah ke **YouTube Shorts** dan **TikTok** — **gratis, tanpa watermark, dan dirender langsung di HP**.

## Fitur Utama

- **Kombinasi 2 Mode Adegan dalam 1 Timeline:**
  - **Motion Graphics 9:16:** 6 template animasi prosedural real-time (`Partikel Bokeh`, `Neon Grid Synth`, `Tipografi Kinetik`, `Bintang Warp`, `Gelombang Energi`, `Timer / Kuis`) dengan 6 pilihan palet warna.
  - **Cerita Bergambar (Image Story):** Pilih foto dari galeri HP **atau** generate gambar AI gratis (via Pollinations, opsional) + 6 gerak kamera Ken Burns (`Zoom Masuk`, `Zoom Keluar`, `Geser Kiri/Kanan`, `Denyut`, `Goyang Halus`) + 6 filter warna sinematik.
- **Transisi & Subtitle Dinamis:**
  - Transisi antar adegan: `Fade`, `Geser`, `Zoom Fade`, `Potong`.
  - Subtitle karaoke otomatis (4 gaya: `Karaoke Viral`, `Kotak Pil`, `Neon Glow`, `Minimal`) lengkap dengan pengaturan posisi & ukuran.
  - Overlay panduan **Area Aman Shorts/TikTok** saat pratinjau (tidak ikut terekspor).
- **Voiceover Gratis (Android TTS):**
  - Memakai Text-to-Speech bawaan perangkat (Bahasa Indonesia `id-ID` + fallback default), bisa dites langsung dan digabung ke video `.mp4`.
- **Ekspor MP4 Native di HP (`MediaCodec` + `MediaMuxer`):**
  - Pilihan **720×1280 (HD)** atau **1080×1920 (Full HD)** @ 30fps.
  - Pipeline H.264 + AAC 2-pass yang aman dari deadlock, tanpa butuh binary FFmpeg berat.
  - Otomatis tersimpan di **Galeri → `Movies/GerakShorts`** dengan tombol langsung **Bagikan ke TikTok / YT Shorts**.
- **Opsional AI Pembuat Skrip Gratis (Gemini / Groq):**
  - Aplikasi berjalan **100% tanpa API key** (lengkap dengan 3 template siap pakai).
  - Opsional: isi API key gratis dari **Google AI Studio (Gemini)** atau **Groq** di menu **Pengaturan** untuk otomatis membuat judul, naskah, pembagian adegan, prompt gambar, & preset animasi dari 1 topik.

## Cara Build Menjadi File `.apk`

### Opsi 1: Otomatis via GitHub Actions (Tanpa PC / Android Studio)
1. Upload/push seluruh isi folder ini ke repository GitHub baru.
2. Buka tab **Actions** → pilih workflow **Build GerakShorts APK** (otomatis jalan saat push ke `main`/`master`, atau bisa klik **Run workflow**).
3. Setelah selesai (centang hijau), unduh artifact **`GerakShorts-APK`** (berisi `GerakShorts-debug.apk`).
4. Pasang file `.apk` di HP Android Anda.

*(Jika Anda push tag versi, misalnya `git tag v1.0.0 && git push origin v1.0.0`, GitHub otomatis membuat halaman **Releases** berisi file `.apk`.)*

### Opsi 2: Buka di Android Studio (PC)
1. Buka folder ini lewat **File → Open** di Android Studio (versi Ladybug atau lebih baru, JDK 17).
2. Tunggu Gradle Sync selesai.
3. Klik **Run ▶** atau **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

## Struktur Proyek

```
app/src/main/java/com/gerakshorts/studio/
├── MainActivity.kt
├── data/
│   ├── Models.kt              # Model proyek, adegan, style & pengaturan
│   ├── StarterTemplates.kt    # 3 template Shorts siap pakai
│   ├── ProjectRepository.kt   # Penyimpanan JSON lokal & SharedPreferences
│   ├── AiScriptGenerator.kt   # Client REST Gemini & Groq (opsional)
│   └── FreeImageFetcher.kt    # Import galeri & fetch gambar AI gratis
├── engine/
│   ├── SceneRenderer.kt       # Canvas renderer 9:16 (preview & export identik)
│   ├── TtsAudioSynthesizer.kt # Android TTS → WAV/PCM 44.1 kHz
│   └── VideoExporter.kt       # MediaCodec H.264/AAC + MediaMuxer → MediaStore
└── ui/
    ├── StudioViewModel.kt
    ├── theme/Theme.kt
    ├── components/
    └── screens/
```
