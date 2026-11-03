# Translog — Fase 0 (prototype bubble + popup)

Tujuan Fase 0: membuktikan bahwa **bubble mengambang + popup dengan keyboard** bisa jalan di atas aplikasi video yang kamu pakai, sebelum membangun translasi dan spaced repetition.

Isi Fase 0:
- Bubble "T" mengambang yang bisa digeser dan menempel ke tepi layar
- Tap bubble → popup di bagian atas layar dengan keyboard langsung aktif
- Kolom kata, tombol "+ konteks" (kolom tersembunyi), judul film yang mengingat judul terakhir
- Simpan → kata tercatat (penyimpanan sementara), popup tertutup, video tetap jalan
- Layar utama: status izin, nyalakan/matikan bubble, daftar kata tersimpan
- Notifikasi dengan tombol "Matikan"

Belum ada di Fase 0: translasi, pinyin, quiz FSRS, OCR (mulai Fase 1–2).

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

## Checklist uji Fase 0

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
├── MainActivity.kt   # layar utama (Compose): izin, tombol bubble, daftar kata
├── BubbleService.kt  # foreground service: bubble, popup, notifikasi
└── WordStore.kt      # penyimpanan sementara Fase 0 (diganti Room + FSRS di Fase 1)
```
