# RakLens - AI Minimarket Shelf Scanner

**RakLens** adalah aplikasi Android native (Kotlin + Jetpack Compose) yang membantu pembeli di minimarket Indonesia (seperti Indomaret dan Alfamart) membandingkan harga satuan asli, mendeteksi promo jebakan (*fake promo*), serta memeriksa komposisi gizi faktual dari banyak produk sekaligus hanya dari **satu foto rak**.

Aplikasi ini menggabungkan **Firebase AI Logic (Gemini Vision)**, **Katalog BPOM Cloud/Lokal + Open Food Facts**, **OCR Label Gizi Belakang Kemasan**, dan **mesin kalkulasi deterministik (`ShelfMathEngine`)** sehingga seluruh perbandingan harga (`per 100ml`, `per 100g`, atau `per 1 pcs`), deteksi alergen, dan pemeringkatan berlangsung akurat dan transparan di perangkat.

---

## Peta Dokumentasi Proyek

| Dokumen | Isi & Kegunaan |
|---|---|
| **[Panduan Development Praktis](docs/DEV_GUIDE.md)** | Cara konek HP via USB & Wireless Debugging, mirroring layar (`scrcpy`), menjalankan emulator, build APK, menjalankan tes, cek `logcat`, seed katalog cloud, dan troubleshooting. |
| **[Product Requirements Document (PRD)](docs/PRD.md)** | Visi produk, persona pengguna, daftar lengkap kebutuhan fungsional (FR-01 s/d FR-12), aturan bisnis, kebutuhan non-fungsional, dan roadmap rilis Play Store. |
| **[Referensi Teknis Mendalam](docs/TECHNICAL_REFERENCE.md)** | Arsitektur internal, kontrak AI Vision & failover, pipeline anti-halusinasi & deduplikasi, rumus matematika, 3-tier waterfall data gizi, keamanan Firestore, state management, dan katalog `testTag`. |

---

## Fitur Utama Saat Ini

1. **Mode Tamu Penuh (Room DB) + Login Google Opsional**
   - Fitur scan rak, detail gizi, zoom, filter, bagikan kartu gambar, riwayat lokal, daftar belanja (dengan budget & kuantitas), diary gula harian, riwayat harga per toko, dan antrean offline bisa langsung dipakai **tanpa login** (`REQUIRE_LOGIN_GATE = false`).
   - Login Google via Android Credential Manager opsional untuk sinkronisasi **Riwayat Scan**, **Checklist Favorit**, dan kontribusi **Verifikasi Label Gizi** ke Cloud Firestore.
2. **Pemindaian Rak Menyeluruh (1-35 SKU Unik) + On-Device ML Kit & CameraX**
   - Kamera In-App CameraX dengan garis panduan rak, flash/torch, dan peringatan cahaya gelap langsung.
   - Analisa kualitas foto lokal (gelap/silau/buram) + **ML Kit Text Recognition (OCR)** on-device pada resolusi `1920px` untuk menyuntikkan petunjuk harga & merek ke Gemini Vision (`1536px`).
   - **ML Kit Barcode Scanner** (0 kuota AI) dengan lookup EAN ke Katalog BPOM & Open Food Facts + tombol tambahkan ke perbandingan rak aktif.
   - **Tandai Area Terlewat (Gambar Kotak + Crop Rescan)** dan **Tambah Produk Manual** jika ada item yang terlewat di sudut rak.
   - **Deduplikasi kemasan kembar (*facing*)** & **Pemisahan Cerdas Makanan vs Non-Makanan**.
3. **3-Tier Data Gizi Faktual + Skor GGL (A-D) + Diary Gula Harian**
   - **Tier 1 (Katalog Cloud `/product_catalog` + Fallback BPOM lokal):** 55+ profil produk populer Indonesia lengkap dengan makro BPOM dan daftar bahan komposisi.
   - **Tier 2 (Open Food Facts Live Lookup):** Pencarian otomatis non-blocking ke `id.openfoodfacts.org` untuk produk konsumsi yang belum ada di katalog BPOM.
   - **Tier 3 (Foto Tabel Gizi Belakang Kemasan + Fallback ML Kit OCR Offline):** OCR langsung tabel Informasi Nilai Gizi asli (`temperature = 0.0f`) dengan fallback lokal ML Kit saat offline/overloaded.
   - **Skor GGL (Grade A sampai D)** dihitung deterministik hanya pada produk dengan gizi terverifikasi, ditambah **Bandingkan 2 Produk Berdampingan** dan **Diary Gula Harian** (tersambung ke target 50g/35g/25g).
4. **4 Tujuan Belanja + Filter Cepat + Edit Lengkap**
   - **Paling Hemat**, **Rendah Gula**, **Tinggi Protein**, dan **Pilihan Cerdas** (hitung ulang instan secara lokal).
   - Filter cepat: `Semua`, `Promo Jebakan`, `Rendah Gula`, `Gizi Terverifikasi`.
   - Edit nama produk, harga, takaran bersih, satuan (`ml`/`g`/`pcs`), kategori (`Makanan & Minuman` / `Non-Makanan`), atau hapus item yang salah deteksi tanpa menimpa hasil foto label gizi asli.
5. **Peta Rak Fullscreen Pinch-to-Zoom & Bagikan Hasil**
   - Ketuk tombol perbesar untuk mencubit/zoom `1.0x - 4.0x` dan geser foto rak berikut kotak `#1..#N`.
   - Ketuk **Bagikan** untuk mengirim ringkasan produk terbaik & peringatan promo ke WhatsApp atau aplikasi lain.
6. **Preferensi Gizi, Alergen Personal & Tema Terang/Gelap**
   - Atur target batas gula harian (`50g`, `35g`, atau `25g` WHO) dan daftar alergen yang dihindari (`Susu/Laktosa`, `Kacang`, `Kedelai`, `Gluten/Gandum`, `Telur`, `Kafein`, `Pemanis Buatan`).
   - Tema Terang dan Gelap penuh mengikuti standar kontras WCAG AA (`RakLensThemeTokens.colors`).

---

## Arsitektur Sistem Ringkas

```mermaid
flowchart TB
    subgraph UI["Presentation (Jetpack Compose + Material 3)"]
        ScanUI["Scan Tab\n(CaptureHome, StagedLoading,\nSpatialShelfViewer + Zoom,\nHeroVerdict, Cards/Table,\nProductDetailSheet, EditSheet,\nDietPreferencesSheet)"]
        CloudUI["HistoryTabScreen &\nFavoritesTabScreen"]
    end

    subgraph VM["ViewModels (UDF StateFlow)"]
        RakVM["RakLensViewModel"]
        CloudVM["CloudHistoryViewModel"]
    end

    subgraph Domain["Domain Layer (Deterministik)"]
        Post["ShelfProductPostProcessor\n(Anti-Halusinasi, OCR Price,\nDeduplikasi SKU, Non-Food Filter)"]
        Catalog["IndonesianProductCatalog\n(Cloud + Bundled BPOM)"]
        Math["ShelfMathEngine\n(Unit Price ml/g/pcs,\nSmart Score, Share Copy)"]
    end

    subgraph Data["Data & Cloud Layer"]
        Img["ImageUtils (1920px UI / 1536px AI)"]
        ScannerRepo["ShelfScannerRepository\n(Hash Cache, Prompt, 2-Tier Fallback)"]
        OFF["OpenFoodFactsClient (OkHttp)"]
        CatRepo["ProductCatalogRepository"]
        CloudRepo["ShelfCloudRepository"]
    end

    subgraph Firebase["Firebase Backend"]
        AppCheck["App Check (Debug / reCAPTCHA)"]
        AI["Firebase AI Logic (Gemini)"]
        Auth["Firebase Auth (Google)"]
        FS["Cloud Firestore (Named DB)"]
    end

    ScanUI --> RakVM
    CloudUI --> CloudVM
    RakVM --> Img
    RakVM --> ScannerRepo
    RakVM --> CatRepo
    RakVM --> Post --> Catalog
    RakVM --> Math
    ScannerRepo --> AI
    ScannerRepo --> OFF
    CatRepo --> FS
    CloudVM --> CloudRepo --> FS
    AppCheck -. Attestation .-> AI
    Auth -. UID .-> FS
```

---

## Tech Stack Utama

| Komponen | Teknologi | Versi / Konfigurasi |
|---|---|---|
| Bahasa & UI | Kotlin + Jetpack Compose Material 3 | Kotlin `2.4.21`, Compose BOM `2024.09.00` |
| Build System | Gradle + Android Gradle Plugin | Gradle `9.3.1`, AGP `9.1.1`, JDK `25` |
| Target Android | Android SDK | `minSdk 24`, `targetSdk 36`, `compileSdk 36.1` |
| AI Vision & OCR | Firebase AI Logic (`firebase-ai`) | `gemini-helium` -> `gemini-4-hydrogen` -> `gemini-3.5-flash-lite` |
| Database & Auth | Cloud Firestore + Firebase Auth + Credential Manager | Firebase BOM `35.1.0`, Named DB `ai-studio-android-...` |
| HTTP Client | OkHttp (`4.10.0`) | Lookup Open Food Facts Indonesia (`id.openfoodfacts.org`) |
| Tipografi | Static TTF Fonts (`tnum`) | `Plus Jakarta Sans`, `Inter`, `JetBrains Mono` |
| Pengujian | JUnit 4 + Robolectric (`4.16.1`) + Compose UI Test | **53/53 unit & UI test aktif** + `firestore.test.js` |

---

## Quick Start Development

Untuk panduan lengkap langkah demi langkah (konek HP via USB/Wi-Fi, `scrcpy`, emulator, build, tes, dan troubleshooting), langsung buka **[docs/DEV_GUIDE.md](docs/DEV_GUIDE.md)**.

Perintah inti di PowerShell Windows:

```powershell
$env:JAVA_HOME = "D:\AndroidStudio\jbr"

# 1. Jalankan seluruh 53 unit & Compose UI test + build APK debug
& "D:\Android\gradle-9.3.1\bin\gradle.bat" :app:testDebugUnitTest :app:assembleDebug --no-daemon --stacktrace

# 2. Cek perangkat/emulator yang terhubung
& "D:\Android\Sdk\platform-tools\adb.exe" devices -l

# 3. Pasang APK ke HP/Emulator dan jalankan aplikasi
& "D:\Android\Sdk\platform-tools\adb.exe" -s <DEVICE_ID> install -r "app\build\outputs\apk\debug\app-debug.apk"
& "D:\Android\Sdk\platform-tools\adb.exe" -s <DEVICE_ID> shell am start -n com.aistudio.raklens.xqvmkp/com.example.MainActivity
```

---

## CI/CD (GitHub Actions)

Workflow [.github/workflows/build-apk.yml](.github/workflows/build-apk.yml) berjalan otomatis pada setiap `push` maupun pemicuan manual (`workflow_dispatch`):
1. Menyiapkan **JDK 25 (Temurin)**, **Gradle 9.3.1**, dan **Android SDK 36.1**.
2. Menyiapkan `debug.keystore` (dari secret `debug.keystore.base64` atau auto-generate).
3. Menjalankan `./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --stacktrace`.
4. Mengunggah artifact **`RakLens-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`).
