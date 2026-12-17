# Tebak Bola

Game Android sederhana: tebak di gelas mana bola berada setelah gelas-gelas terbalik diacak.

## Cara main
1. Di menu, atur **jumlah gelas** (2–6) dan **kecepatan acak** (Sangat Lambat – Sangat Cepat) dengan tombol − / +, lalu ketuk **MULAI**. Pengaturan tersimpan otomatis.
2. Gelas berisi bola diangkat sebentar, lalu ditutup dan diacak.
3. Ketuk gelas yang menurutmu berisi bola.
4. Benar: skor +1 dan level naik (jumlah acakan bertambah; kecepatan tetap sesuai pilihan). Salah: nyawa -1.
5. Nyawa habis (3x salah) = permainan selesai. Skor terbaik disimpan per kombinasi pengaturan.
6. Tombol "‹ Menu" atau tombol kembali HP untuk kembali ke menu.

## APK
File siap pasang: `apk/TebakBola.apk` (Android 5.0+). Aktifkan "Instal dari sumber tidak dikenal" di HP.

## Build sendiri
Butuh JDK 17+ dan Android SDK (platform 35).
```
./gradlew assembleRelease
```
Hasil: `app/build/outputs/apk/release/app-release.apk`
