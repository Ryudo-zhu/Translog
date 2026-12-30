# DESIGN: Translog

## Direction
- Reading: Translog untuk orang yang belajar bahasa sambil menonton film atau series di HP atau PC, sering malam hari di kamar yang gelap.
- Job: mencatat kata dari subtitle tanpa menghentikan tontonan, lalu mengulangnya beberapa menit sehari sampai menempel.
- Character: hangat, jelas, berkelas seperti bioskop tua yang terawat.
- World: ruang bioskop dan subtitle. Merah beludru kursi dan tirai sebagai warna merek, kuning lampu marquee dan subtitle untuk kata yang ditangkap, latar krem seperti layar sebelum film diputar.
- Dials (1 to 3): Energy 1 / Density 2 / Motion 1
- Moment: layar bioskop di Today. Tirai beludru membingkai layar gelap yang menampilkan baris subtitle asli dengan kata yang di-highlight kuning, plus jumlah kata jatuh tempo dan tombol Start review di bawahnya.
- Signature: pita film (film strip) per judul. Setiap kata adalah satu frame dengan waktu, kata, dan status (garis bawah berwarna). Kalimat di Review juga tampil sebagai subtitle di layar kecil.
- Leaving out: kartu statistik besar, api streak, konfeti, maskot. Belajar bahasa tidak perlu terasa seperti kasino.

## Tokens
Aplikasi mengikuti tema sistem, terang secara default. Jendela kecil di atas video selalu gelap supaya tidak menyilaukan saat menonton.

| Color role | Light | Dark | Used for |
|---|---|---|---|
| background | #f6f2ec | #17121a | latar layar |
| surface | #ffffff | #211a24 | kartu review, nav bar, input |
| raised | #efe8df | #2c2430 | tombol sekunder, meter |
| outline | #e3dbd0 | #3d3341 | garis pemisah |
| text primary | #221a20 | #f4eee8 | teks utama |
| text secondary | #6b5f67 | #c0b4bd | teks pendukung |
| brand / on-brand | #9b1c31 / #fff | #c7354d / #fff | satu aksi utama, nav aktif, logo, panel review jatuh tempo |
| highlight | #ffd84d | #ffd84d | kata yang ditangkap (logo, tanda di kalimat) |
| negative | #b42318 | #f2a3a3 | Again, Delete |
| status New / Learning / Familiar / Mastered | #8a7f87 / #c2410c / #0369a1 / #15803d | #ece7dc / #fb923c / #7dd3fc / #86efac | titik dan penanda garis waktu |

- Type: Schibsted Grotesk (OFL) untuk antarmuka dan judul; Atkinson Hyperlegible (OFL) untuk isi belajar (kata, kalimat subtitle, arti) karena dibuat untuk keterbacaan. Display 2.75rem/1.05 700; term 2rem/1.15 700; title 1.375rem/1.25 800; body 1rem/1.5 400; label 0.8125rem/1.3 700, sentence case. Chinese memakai font CJK sistem dengan atribut lang="zh", line height 1.6.
- Logo: kotak merah beludru berisi dua baris subtitle; satu kata di baris kedua berwarna kuning (kata yang ditangkap) dengan penanda kecil di bawahnya (garis waktu).
- Spacing: 4, 8, 12, 16, 20, 24, 32, 40, 48, 64
- Radius: small 8 (chip, input, tombol) / card 16 (kartu review, jendela) / full hanya untuk titik status
- Depth: tone. Bayangan hanya pada jendela kecil di atas video, karena harus terpisah dari gambar.
- Icons: satu set garis 24px, stroke 2, digambar sendiri dalam SVG.
- Motion: 150ms ease-out untuk sheet dan tekan; mati saat reduced motion.

## Voice
- Bahasa aplikasi: English. Kalimat pendek, sentence case, kata kerja + objek pada tombol.
- Terms we use: word (not card), Today, Review, Library, Settings, Capture word, Save word, Start review, Show answer; grades Again / Hard / Good / Easy; status New / Learning / Familiar / Mastered
- Never: "Welcome back", exclamation marks, hype words, emoji in the interface

## Decisions
| Date | Decision | Reason |
|---|---|---|
| 2026-12-30 | Arah A, Ruang bioskop | Dipakai saat menonton malam hari |
| 2026-12-31 | Satu keluarga huruf, aksen hanya untuk satu aksi utama | Kuning ada di mana-mana sehingga tidak lagi menunjukkan apa pun |
| 2026-12-31 | Status Baru memakai putih subtitle, bukan kuning | Kuning sudah menjadi warna aksi |
| 2026-12-31 | Tema terang default, merah beludru sebagai warna merek, kuning untuk kata yang ditangkap | Tema gelap terasa terlalu pekat dan monoton |
| 2026-12-31 | Bahasa aplikasi English | Permintaan pengguna; supaya bisa dipakai lebih banyak orang |
| 2026-12-31 | Nilai review memakai Again / Hard / Good / Easy | Istilah yang sudah dikenal pengguna Anki |
