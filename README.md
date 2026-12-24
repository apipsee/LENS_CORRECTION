# Lensa

Editor koreksi distorsi lensa fisheye foto untuk Android 9+.

![Pratinjau Lensa](docs/preview.png)

## Fitur
- Import JPG, PNG, WEBP, HEIC/HEIF melalui dekoder sistem; RAW/DNG (CR2, CR3, NEF, ARW, RAF, RW2, ORF, dan lainnya) melalui LibRaw native.
- Koreksi radial manual, FOV 170–240° dan kekuatan 0–100%.
- Mode rectilinear, perspective, equidistant.
- Preview split sebelum/sesudah yang dapat diseret.
- Crop otomatis area tidak valid.
- Tema gelap/terang tersimpan.
- Ekspor JPEG, PNG, WEBP ke `Pictures/Lensa`.

## Build

Prasyarat: JDK 17 dan Android SDK 35.

```bash
git clone https://github.com/apipsee/LENS_CORRECTION.git
cd LENS_CORRECTION
./gradlew testDebugUnitTest assembleDebug lintDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Struktur

```text
app/src/main/java/com/hermes/lensa/
├── MainActivity.java      # UI, import foto, ekspor
├── LensProcessor.java     # koreksi radial fisheye
└── PreviewView.java       # preview split sebelum/sesudah
app/src/test/              # unit test processor
.github/workflows/         # CI build, test, lint
docs/                      # pratinjau aplikasi
```

## Batas
- Format non-RAW bergantung dukungan codec perangkat; RAW bergantung kamera yang didukung LibRaw.
- Gambar penuh dibatasi 4096 px pada sisi terpanjang untuk mencegah OOM.
- Koreksi berbasis FOV adalah aproksimasi radial, bukan hasil kalibrasi kamera.
- Perspective mode adalah blend kurva, bukan model lens presisi.

## CI

GitHub Actions menjalankan unit test, build APK, dan lint pada setiap push/PR ke `main`. APK debug tersedia sebagai workflow artifact.
