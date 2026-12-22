# Exory KeyVault

Password manager Android yang **sepenuhnya offline**, memakai format database **KDBX 4** (kompatibel dengan KeePassDX dan KeePassXC). Tanpa akun, tanpa server, tanpa izin internet.

*English summary: an offline Android password manager using the KDBX 4 format (compatible with KeePassDX and KeePassXC). No account, no server, no internet permission. See the sections below; the app is translated into 8 languages.*

> Status: **beta**. Belum ada audit keamanan independen. Selalu simpan cadangan ekspor `.kdbx` di luar HP.

## Fitur

- Entri dengan username, password, URL, catatan, ikon gambar (dari galeri atau aplikasi terpasang), tag, favorit, lampiran file, dan kode TOTP (2FA)
- Grup bertingkat (tambah, ganti nama, pindah, hapus) dan pencarian dengan filter gabungan
- Riwayat password per entri
- Generator password (karakter atau frasa sandi dari daftar kata EFF)
- Autofill Android untuk aplikasi dan browser (Chrome, Firefox, Brave, dan lainnya)
- Buka dengan biometrik (kunci disimpan di Android Keystore)
- Health Check offline: password ganda, lemah, umum dipakai, dan lama tidak diubah
- Cadangan otomatis berotasi, bagikan cadangan terenkripsi, impor dan ekspor `.kdbx`
- 8 bahasa: Indonesia, English, Español, Français, Deutsch, Português, العربية, 中文

## Rancangan keamanan

- Database: KDBX 4. Vault baru memakai Argon2id (64 MiB, 3 iterasi, paralelisme 2) dan AES-256 dengan autentikasi blok HMAC-SHA256. Vault impor mempertahankan pengaturannya (Argon2d atau Argon2id; AES-256 atau ChaCha20)
- Tidak ada izin internet, tidak ada telemetri, `allowBackup` dimatikan
- Layar dikunci otomatis saat aplikasi ditinggalkan (jeda bisa diatur) dan saat layar mati; data dibersihkan dari memori saat dikunci
- Clipboard ditandai sensitif (Android 13 ke atas) dan dibersihkan otomatis; tangkapan layar diblokir secara bawaan
- Biometrik: master password dienkripsi AES-GCM dengan kunci Android Keystore yang memerlukan biometrik dan gugur bila biometrik baru didaftarkan
- Autofill: domain halaman web hanya dipercaya dari browser yang dikenal; aplikasi dicocokkan lewat nama paket; pilihan manual diberi peringatan
- Berbagi cadangan memakai penyedia konten baca-saja tanpa salinan sementara

## Batasan yang perlu diketahui

- Belum ada audit keamanan independen
- Tidak melindungi dari perangkat yang sudah terinfeksi, root jahat, atau layanan aksesibilitas berbahaya
- Master password yang diketik melewati objek String JVM yang tidak bisa dihapus secara andal dari memori
- Jeda setelah salah password hanyalah perlindungan ringan (bisa dilewati dengan mengubah jam atau menghapus data aplikasi)
- File yang disimpan lewat "Simpan ke..." (lampiran) tersimpan tanpa enkripsi di lokasi pilihanmu
- Belum mendukung key file, KDBX 3.1, AES-KDF, atau cipher Twofish

## Memasang

Unduh APK dari halaman **Releases**, cocokkan SHA-256 dan sidik jari sertifikat yang tertera di catatan rilis, lalu pasang. Pembaruan hanya bisa dipasang di atas versi bertanda tangan yang sama.

## Membangun sendiri

Build dijalankan oleh GitHub Actions (`.github/workflows`). Untuk APK bertanda tangan tetap, isi tiga secret repo: `KS_B64` (keystore PKCS12 dalam base64), `KS_PASSWORD`, dan `KS_ALIAS`. Tanpa secret itu, build memakai kunci debug dan APK-nya tidak bisa menimpa rilis resmi.

Merilis versi baru:

```
git tag v1.0.0-beta.1
git push origin v1.0.0-beta.1
```

Tag yang mengandung tanda hubung (misalnya `-beta.1`) otomatis ditandai pre-release.

## Kompatibilitas

Vault dari KeePassXC atau KeePassDX bisa diimpor (KDBX 4 saja), dan sebaliknya. Favorit disimpan sebagai tag `favorit`, ikon sebagai custom icon, TOTP sebagai field `otp`, dan tautan aplikasi sebagai `KP2A_URL_n` (`androidapp://nama.paket`).

## Lisensi

GPL-3.0-only. Hak cipta (C) 2026 Exory550. Pustaka pihak ketiga tercantum di `THIRD_PARTY.md`.
