# Lensa

Editor koreksi distorsi lensa fisheye foto untuk Android 9+.

## Fitur
- Import JPG, PNG, WEBP, HEIC/HEIF melalui dekoder sistem; RAW/DNG (CR2, CR3, NEF, ARW, RAF, RW2, ORF, dan lainnya) melalui LibRaw native.
- Koreksi radial manual, FOV 170–240° dan kekuatan 0–100%.
- Mode rectilinear, perspective, equidistant.
- Preview split sebelum/sesudah yang dapat diseret.
- Crop otomatis area tidak valid.
- Tema gelap/terang tersimpan.
- Ekspor JPEG, PNG, WEBP ke `Pictures/Lensa`.

## Build
```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Batas
- Format non-RAW bergantung dukungan codec perangkat; RAW bergantung kamera yang didukung LibRaw.
- Gambar penuh dibatasi 4096 px pada sisi terpanjang untuk mencegah OOM.
- Koreksi berbasis FOV adalah aproksimasi radial, bukan hasil kalibrasi kamera.
- Perspective mode adalah blend kurva, bukan model lens presisi.
