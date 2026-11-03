# Translog

Aplikasi Android untuk mencatat kata dari subtitle film (Inggris & Chinese Simplified), langsung tahu artinya dalam Bahasa Indonesia, lalu mengingatnya lewat quiz spaced repetition (FSRS).

**Unduh APK terbaru:** halaman [Releases → latest](../../releases/tag/latest) (otomatis diperbarui setiap push ke `main`).

## Fitur (Fase 1)
- **Bubble mengambang** di atas aplikasi video; tap → popup di bagian atas layar dengan keyboard langsung aktif
- **Terjemahan otomatis offline** (ML Kit) Inggris/Chinese → Indonesia saat mengetik; **pinyin bertanda nada** untuk Chinese
- **Tombol Jelaskan** (Gemini API): arti sesuai konteks, jenis kata (slang/idiom/formal), contoh kalimat
- Kolom **+ konteks** tersembunyi dan **judul film** yang mengingat judul terakhir; kata duplikat digabung
- **Review FSRS-5**: Lupa/Sulit/Bisa/Mudah dengan pratinjau interval; kalimat konteks ditampilkan dengan kata dikosongkan
- **XP, level, streak**: +5 kata baru, +2 Bisa/Mudah, +1 Lupa/Sulit, +20 jika semua review hari ini selesai
- **Koleksi**: cari, filter bahasa & jenis kata, edit, hapus, jelaskan ulang
- **Settings**: izin, API key & model Gemini, target retensi, kartu baru per hari, pengingat review harian
- Kata dari Fase 0 otomatis dipindahkan dan diterjemahkan

Pertama kali menerjemahkan dari suatu bahasa, model ML Kit (± 30 MB) diunduh sekali. Setelah itu terjemahan berjalan offline.

### Mengaktifkan tombol Jelaskan
1. Buka https://aistudio.google.com/apikey dan buat API key (gratis).
2. Translog → **Settings** → tempel di **API key** → **Uji koneksi**.

## Cara build APK

### Opsi A — Android Studio (paling mudah)
1. Buka Android Studio → **Open** → pilih folder `translog`.
2. Tunggu Gradle sync selesai (pertama kali butuh unduhan beberapa menit).
3. Sambungkan HP (USB debugging aktif) → klik **Run**.
   Atau: **Build → Build App Bundle(s) / APK(s) → Build APK(s)**, lalu salin APK dari `app/build/outputs/apk/debug/` ke HP.

### Opsi B — GitHub Actions (tanpa Android Studio)
1. Buat repo GitHub (boleh privat) dan push seluruh isi folder ini.
2. Buka tab **Actions** → workflow **Build APK** berjalan otomatis.
3. Setelah selesai (± 5 menit), unduh artifact **translog-debug-apk**, ekstrak, install APK-nya di HP.

Spesifikasi: Kotlin 2.1, AGP 8.10, Gradle 8.14, compileSdk/targetSdk 35, minSdk 26 (Android 8.0+).

## Setelah install
1. Buka Translog → beri izin **Tampil di atas aplikasi lain**.
2. Izinkan **Notifikasi** (Android 13+).
3. Disarankan: **Tanpa batasan baterai**, supaya bubble tidak dimatikan sistem.
   Di HP Xiaomi/Oppo/Vivo/Realme, cek juga pengaturan *Autostart* dan *Battery saver* untuk Translog.
4. Tap **Nyalakan bubble**.

## Checklist uji Fase 0 (sudah lolos)

Ulangi untuk setiap aplikasi: **FluxTV, Re:Anime, browser (Chrome)**, plus satu aplikasi lain yang sering dipakai.

| # | Uji | FluxTV | Re:Anime | Browser |
|---|-----|--------|----------|---------|
| 1 | Bubble terlihat saat video diputar normal | | | |
| 2 | Bubble terlihat saat video **fullscreen / landscape** | | | |
| 3 | Tap bubble → popup muncul < 1 detik | | | |
| 4 | Keyboard langsung muncul tanpa tap kolom | | | |
| 5 | Bisa mengetik huruf Latin **dan pinyin/hanzi** (keyboard Chinese) | | | |
| 6 | Video **tetap berjalan** saat popup terbuka | | | |
| 7 | Subtitle di bagian bawah tetap terlihat saat mengetik | | | |
| 8 | Simpan → popup tertutup, video lanjut, kata muncul di daftar | | | |
| 9 | Tombol Back menutup popup tanpa keluar dari video | | | |
| 10 | Bubble masih hidup setelah menonton 30+ menit | | | |

Isi dengan ✓ / ✗ dan catat masalahnya. Syarat lanjut ke Fase 1: **popup muncul dan keyboard aktif di semua aplikasi uji**.

## Struktur kode
```
app/src/main/java/com/ronaldo/translog/
├── MainActivity.kt     # navigasi 4 tab + helper izin
├── HomeTab.kt          # ringkasan review, streak, level, bubble
├── ReviewTab.kt        # sesi review FSRS
├── CollectionTab.kt    # daftar kata, filter, edit
├── SettingsTab.kt      # izin, Gemini, pengaturan review & pengingat
├── BubbleService.kt    # bubble + popup translate di atas aplikasi lain
├── TranslateEngine.kt  # ML Kit (deteksi bahasa + terjemahan) + pinyin4j
├── GeminiClient.kt     # tombol Jelaskan (REST generateContent)
├── Fsrs.kt             # algoritma FSRS-5
├── CardRepository.kt   # database SQLite (card, review_log)
├── Progress.kt         # XP, level, streak
├── ReviewReminder.kt   # pengingat review harian
├── AppSettings.kt      # pengaturan
└── WordStore.kt        # posisi bubble & judul terakhir (data Fase 0)
```
