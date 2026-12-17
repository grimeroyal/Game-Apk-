# Tebak Bola

Game Android sederhana: tebak di gelas mana bola berada setelah 3 gelas terbalik diacak.

## Cara main
1. Ketuk layar untuk mulai — gelas berisi bola diangkat sebentar.
2. Gelas ditutup lalu diacak.
3. Ketuk gelas yang menurutmu berisi bola.
4. Benar: skor +1 dan level naik (acakan lebih banyak & cepat). Salah: nyawa -1.
5. Nyawa habis (3x salah) = permainan selesai. Skor terbaik disimpan.

## APK
File siap pasang: `apk/TebakBola.apk` (Android 5.0+). Aktifkan "Instal dari sumber tidak dikenal" di HP.

## Build sendiri
Butuh JDK 17+ dan Android SDK (platform 35).
```
./gradlew assembleRelease
```
Hasil: `app/build/outputs/apk/release/app-release.apk`
