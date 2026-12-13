# RakLens - AI Minimarket Shelf Scanner

**RakLens** adalah aplikasi Android native (Kotlin + Jetpack Compose) yang membantu konsumen minimarket Indonesia (seperti Indomaret dan Alfamart) membandingkan harga unit, mendeteksi promo jebakan (*fake promo*), dan memeriksa kandungan gizi beberapa produk sekaligus hanya dari **satu foto rak**.

Aplikasi ini menggabungkan **Firebase AI Logic (Gemini multimodal vision)** untuk ekstraksi data visual + *bounding box* produk dengan **mesin kalkulasi deterministik lokal (`ShelfMathEngine`)** agar seluruh perhitungan harga per 100ml/100g, skor nutrisi, dan pemeringkatan berlangsung akurat dan instan di perangkat.

> Untuk detail teknis mendalam level kode (skema JSON AI, rumus matematika, katalog komponen UI, dan kontrak keamanan Firestore), lihat [docs/TECHNICAL_REFERENCE.md](docs/TECHNICAL_REFERENCE.md).

---

## Daftar Isi

1. [Fitur Utama](#fitur-utama)
2. [Arsitektur Sistem](#arsitektur-sistem)
3. [Alur Kerja Aplikasi](#alur-kerja-aplikasi)
4. [Tech Stack & Dependensi](#tech-stack--dependensi)
5. [Struktur Proyek](#struktur-proyek)
6. [Setup & Konfigurasi Lokal](#setup--konfigurasi-lokal)
7. [Build, Testing & Firestore Emulator](#build-testing--firestore-emulator)
8. [CI/CD (GitHub Actions)](#cicd-github-actions)
9. [Catatan Teknis & Hal Penting](#catatan-teknis--hal-penting)

---

## Fitur Utama

### 1. Pemindaian Rak Berbasis AI Vision
- **Kamera & Galeri**: Ambil foto rak langsung dengan kamera (melalui `FileProvider`) atau pilih foto lewat Android Photo Picker tanpa memerlukan izin penyimpanan eksternal.
- **Foto Contoh Siap Uji**: Tersedia 2 foto rak bawaan (*Rak Minuman* dan *Rak Snack*) yang bisa langsung diuji dari beranda dan otomatis disalin ke galeri perangkat (`Pictures/RakLens` pada Android 10+).
- **Ekstraksi Terstruktur**: Mendeteksi 1 hingga 10 produk kemasan sekaligus (nama, harga IDR, isi bersih `ml`/`g`/`pcs`, teks promo di label rak, gula, protein, kalori, insight ringkas, dan koordinat `box_2d`).
- **Transparansi Estimasi**: Menandai produk dengan badge *"Estimasi harga pasar"* atau *"Estimasi gizi"* jika label harga/tabel gizi tidak terbaca langsung dari foto.

### 2. Peta Spasial Interaktif (*Spatial Shelf Viewer*)
- Menampilkan *bounding box* berkode warna langsung di atas foto rak:
  - **Hijau (Emerald)**: Produk terbaik (#1) untuk tujuan belanja aktif.
  - **Kuning (Amber)**: Kurang hemat (>15% lebih mahal per 100 unit dari opsi termurah).
  - **Merah (Red)**: Promo jebakan (*fake promo*) atau produk gula tinggi.
- Ketuk kotak di foto untuk menyorot dan menggulir otomatis ke kartu produk terkait (dan sebaliknya).
- Dilengkapi sakelar **Tampilkan Overlay** untuk melihat foto asli secara bersih.

### 3. 4 Tujuan Belanja (*1-Tap Shopping Goals*)
Pengguna dapat mengganti prioritas belanja kapan saja di bagian atas layar, dan peringkat dihitung ulang secara lokal tanpa memanggil AI lagi:
- **Paling Hemat**: Harga termurah per 100ml / 100g / 100pcs.
- **Rendah Gula**: Kadar gula paling rendah per 100ml / 100g.
- **Tinggi Protein**: Gram protein terbanyak per Rp 10.000.
- **Pilihan Cerdas**: Skor gabungan (0-100) yang menyeimbangkan harga unit (45%), rendah gula (35%), dan efisiensi protein (20%).

### 4. Deteksi Promo Jebakan & Peringatan Gula
- **Promo Jebakan**: Terpicu otomatis ketika produk memiliki tag promo (mis. *"Diskon 15%"*, *"Beli 2 Hemat"*), tetapi harga per 100 unitnya tetap **>15% lebih mahal** dibandingkan produk termurah di rak.
- **Gula Tinggi**: Terpicu ketika kandungan gula melebihi **20g per kemasan** atau **>10g per 100ml/100g**.

### 5. Koreksi Manual Harga & Isi Bersih
- Jika label harga buram atau berbeda di kasir, pengguna dapat mengetuk **Edit Harga/Isi** pada kartu atau tabel perbandingan.
- Modal bottom sheet menampilkan pratinjau langsung harga per 100 unit dan menghitung ulang seluruh peringkat secara real-time setelah disimpan.

### 6. Tampilan Kartu & Tabel + Layout Responsif
- Mendukung mode **Kartu** (dilengkapi progress bar perbandingan visual & badge status) serta mode **Tabel** (ringkas dengan scroll horizontal untuk perbandingan cepat).
- Adaptif terhadap ukuran layar: tata letak 1 kolom di ponsel (`< 840dp`) dan 2 panel sejajar (*split pane*) di tablet/layar lebar (`>= 840dp`).

### 7. Akun Google & Sinkronisasi Cloud
- **Login Google**: Menggunakan Android Credential Manager + Firebase Auth, mendukung *auto sign-in* untuk akun yang pernah terotorisasi.
- **Riwayat Scan Cloud**: Simpan ringkasan hasil analisis rak (hingga 10 produk per scan) ke Cloud Firestore, lengkap dengan rincian produk yang bisa dibuka-tutup (*expandable*) dan deduplikasi agar hasil identik tidak tersimpan ganda.
- **Daftar Belanja Favorit**: Simpan produk andalan dari hasil scan ke checklist belanja cloud, centang barang yang sudah dibeli, dan pantau total **Sisa Estimasi** belanja secara otomatis.

---

## Arsitektur Sistem

RakLens menerapkan pola **MVVM berbasis Unidirectional Data Flow (UDF)** dengan pemisahan tegas antara ekstraksi AI, kalkulasi deterministik, dan sinkronisasi cloud:

```mermaid
flowchart TB
    subgraph UI["Presentation Layer (Jetpack Compose + Material 3)"]
        AuthUI["AuthScreen"]
        ScanUI["Scan Tab\n(CaptureHome, StagedLoading,\nSpatialShelfViewer, HeroVerdict,\nComparison Cards/Table, EditSheet)"]
        CloudUI["HistoryTabScreen &\nFavoritesTabScreen"]
    end

    subgraph VM["State Layer (ViewModels + StateFlow)"]
        RakVM["RakLensViewModel\n(ScanScreenState & RakLensUiState)"]
        CloudVM["CloudHistoryViewModel\n(CloudUiState & Action Messages)"]
    end

    subgraph Domain["Domain Layer (Deterministik)"]
        Math["ShelfMathEngine\n(Unit Price, Smart Score,\nFake Promo & Sugar Flags)"]
    end

    subgraph Data["Data Layer"]
        Img["ImageUtils\n(EXIF Rotation, Downscale 1600px,\nMediaStore Sample Sync)"]
        ScannerRepo["ShelfScannerRepository\n(Structured JSON Schema,\nStreaming & Model Fallback)"]
        CloudRepo["ShelfCloudRepository\n(CRUD & Realtime Snapshots)"]
        AuthHelper["GoogleAuthHelper &\nAppCheckHelper"]
    end

    subgraph Firebase["Firebase Backend Services"]
        AppCheck["Firebase App Check\n(Debug / reCAPTCHA)"]
        AI["Firebase AI Logic\nPrimary: gemini-4-hydrogen\nFallback: gemini-3.5-flash-lite"]
        FAuth["Firebase Auth\n(Google Provider)"]
        FS["Cloud Firestore\nNamed DB: ai-studio-android-..."]
    end

    AuthUI --> AuthHelper --> FAuth
    ScanUI --> RakVM
    CloudUI --> CloudVM
    ScanUI --> CloudVM

    RakVM --> Img
    RakVM --> ScannerRepo
    RakVM --> Math

    CloudVM --> CloudRepo

    ScannerRepo --> AI
    AppCheck -. Attestation .-> AI
    CloudRepo --> FS
    FAuth -. UID Isolation .-> FS
```

---

## Alur Kerja Aplikasi

```mermaid
sequenceDiagram
    actor User as Pengguna
    participant App as RakLensApp
    participant Auth as GoogleAuth / FirebaseAuth
    participant Img as ImageUtils
    participant Repo as ShelfScannerRepository
    participant AI as Firebase AI (Gemini)
    participant Math as ShelfMathEngine
    participant FS as Cloud Firestore

    User->>App: Buka aplikasi
    App->>Auth: attemptAutoSignIn() / Tombol Masuk Google
    Auth-->>App: FirebaseUser (uid)
    App->>Img: ensureSamplePhotosInGallery() (Android 10+)
    App->>FS: Subscribe scan_history & favorites (realtime)

    User->>App: Foto rak / Upload galeri / Pilih contoh
    App->>Img: loadOrientedBitmap() (EXIF + max 1600px)
    App->>Repo: analyzeShelfImage(bitmap)
    Repo->>AI: generateContentStream(image + prompt + JSON Schema)
    AI-->>Repo: Stream JSON chunks (update tahap loading 0 -> 1 -> 2)
    Note over Repo,AI: Timeout 25s / transient error -> fallback ke gemini-3.5-flash-lite (35s)
    Repo-->>App: GeminiShelfResponse (1-10 RawShelfProduct)

    App->>Math: evaluate(rawProducts, selectedGoal, summary)
    Math-->>App: ShelfAnalysisResult (ranked, winner, flags, hero copy)
    App-->>User: Tampilkan SpatialShelfViewer + HeroVerdict + Kartu/Tabel

    opt Ganti Goal atau Edit Harga/Isi
        User->>App: Pilih Goal lain / Edit harga & isi produk
        App->>Math: evaluate() lokal (instan, tanpa panggil AI)
        Math-->>App: ShelfAnalysisResult terbaru
    end

    opt Simpan Cloud
        User->>App: Simpan ke Riwayat / Toggle Favorit / Ceklis Belanja
        App->>FS: Write ke /users/{uid}/scan_history atau /favorites
        FS-->>App: Snapshot update realtime + Snackbar konfirmasi
    end
```

---

## Tech Stack & Dependensi

| Kategori | Teknologi / Library | Versi / Catatan |
|---|---|---|
| Bahasa | Kotlin | `2.4.21` |
| UI Framework | Jetpack Compose + Material 3 + Material Icons Extended | Compose BOM `2024.09.00` |
| Build Tool | Gradle & Android Gradle Plugin (AGP) | Gradle `9.3.1`, AGP `9.1.1` |
| Target Android | `minSdk 24`, `targetSdk 36`, `compileSdk 36.1` | Java 11 source/target |
| Concurrency & State | Kotlin Coroutines, `StateFlow`, `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | Coroutines `1.10.2`, Lifecycle `2.8.7` |
| AI Vision | Firebase AI Logic (`firebase-ai`) | Firebase BOM `35.1.0` |
| Keamanan AI | Firebase App Check (`firebase-appcheck-debug`, `firebase-appcheck-recaptcha`) | Attestation tanpa API key klien |
| Autentikasi | Firebase Auth + AndroidX Credential Manager + Google ID (`googleid`) | Credentials `1.5.0`, GoogleID `1.1.1` |
| Database Cloud | Cloud Firestore (`firebase-firestore`) | Named database per proyek |
| Tipografi | Bundled TTF: `Plus Jakarta Sans`, `Inter`, `JetBrains Mono` (`tnum`) | `res/font/` |
| Testing | JUnit 4, Robolectric `4.16.1`, Coroutines Test, Espresso, `@firebase/rules-unit-testing` | Unit, UI, & Rules test |

> Catatan: Beberapa dependensi di `gradle/libs.versions.toml` dan `app/build.gradle.kts` (CameraX, Room, Retrofit, Moshi, Coil, Navigation Compose, DataStore) sengaja di-comment untuk menjaga ukuran APK ringan sambil mempermudah aktivasi kembali bila dibutuhkan.

---

## Struktur Proyek

```text
RakLens/
├── .github/workflows/
│   └── build-apk.yml                    # CI GitHub Actions untuk build & upload Debug APK
├── docs/
│   └── TECHNICAL_REFERENCE.md           # Referensi teknis mendalam (AI, Math, Firestore, UI)
├── app/
│   ├── build.gradle.kts                 # Konfigurasi modul Android, signing, secrets, dependensi
│   ├── proguard-rules.pro               # Aturan ProGuard/R8
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # Izin INTERNET & CAMERA, MainActivity, FileProvider
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt                  # Entry point, init App Check, edge-to-edge Compose
│       │   │   ├── appcheck/
│       │   │   │   └── AppCheckHelper.kt            # Setup Debug / reCAPTCHA App Check provider
│       │   │   ├── auth/
│       │   │   │   └── GoogleAuthHelper.kt          # Auto sign-in, Google login, sign-out, authStateFlow
│       │   │   ├── data/
│       │   │   │   ├── ImageUtils.kt                # EXIF fix, downscale 1600px, MediaStore sample sync
│       │   │   │   ├── ShelfScannerRepository.kt    # Integrasi Gemini AI Logic, schema JSON, fallback
│       │   │   │   ├── ShelfCloudRepository.kt      # CRUD & realtime listener Firestore
│       │   │   │   └── FirestoreErrorHandler.kt     # Logging JSON terstruktur & pesan error ramah
│       │   │   ├── domain/
│       │   │   │   └── ShelfMathEngine.kt           # Kalkulasi harga/100, smart score, promo jebakan, format IDR
│       │   │   ├── model/
│       │   │   │   ├── ShelfModels.kt               # ShoppingGoal, NetUnit, BoundingBox, Raw/RankedProduct
│       │   │   │   └── CloudModels.kt               # ScanHistoryEntity, ScanHistoryItem, FavoriteProductEntity
│       │   │   └── ui/
│       │   │       ├── RakLensApp.kt                # Root auth gate, Scaffold 3 tab, launcher kamera/galeri
│       │   │       ├── RakLensViewModel.kt          # State pemindaian, re-ranking lokal, editor produk
│       │   │       ├── CloudHistoryViewModel.kt     # State riwayat & favorit cloud, deduplikasi simpan
│       │   │       ├── auth/
│       │   │       │   └── AuthScreen.kt            # Layar login Google + highlight fitur
│       │   │       ├── components/
│       │   │       │   ├── TopControlBar.kt             # Header brand, menu akun, rescan, 4 chip goal
│       │   │       │   ├── CaptureAndLoadingViews.kt    # Beranda scan, staged loading laser, error view
│       │   │       │   ├── SpatialShelfViewer.kt        # Peta foto rak dengan overlay bounding box interaktif
│       │   │       │   ├── HeroVerdictCard.kt           # Kartu rekomendasi #1, ringkasan AI, tombol simpan
│       │   │       │   ├── ProductComparisonSection.kt  # Mode Kartu & Tabel perbandingan produk
│       │   │       │   ├── EditProductSheet.kt          # Bottom sheet edit harga, isi bersih, dan satuan
│       │   │       │   └── HistoryAndFavoritesScreens.kt # Layar tab Riwayat & tab Favorit/Checklist belanja
│       │   │       └── theme/
│       │   │           ├── Color.kt                 # Palet warna Swiss-grid & aksen semantik
│       │   │           ├── Type.kt                  # Tipografi & gaya angka tabular (JetBrains Mono)
│       │   │           └── Theme.kt                 # RakLensTheme (Light & Dark ColorScheme + Shapes)
│       │   └── res/
│       │       ├── drawable/                        # Hero art, 2 foto rak contoh, launcher icon
│       │       ├── font/                            # inter.ttf, jetbrains_mono.ttf, plus_jakarta_sans.ttf
│       │       ├── values/
│       │       │   ├── strings.xml                  # String UI bahasa Indonesia
│       │       │   ├── firebase_applet_config.xml   # firestore_database_id & recaptcha_site_key
│       │       │   └── themes.xml                   # Theme.MyApplication (NoActionBar)
│       │       └── xml/
│       │           └── file_paths.xml               # Path cache-path/camera/ untuk FileProvider
│       ├── test/java/com/example/
│       │   ├── ShelfMathEngineTest.kt               # Unit test kalkulasi, promo jebakan, dan ranking
│       │   ├── ExampleRobolectricTest.kt            # Unit test Robolectric (SDK 36)
│       │   └── ExampleUnitTest.kt                   # Contoh unit test dasar
│       └── androidTest/java/com/example/
│           └── ExampleInstrumentedTest.kt           # Instrumented test package name
├── gradle/
│   ├── libs.versions.toml               # Version catalog terpusat
│   └── wrapper/gradle-wrapper.properties # Gradle 9.3.1
├── build.gradle.kts                     # Plugin level root
├── settings.gradle.kts                  # Nama proyek & modul (:app)
├── gradle.properties                    # JVM 4GB, parallel, config cache, passthrough google-services
├── firebase.json                        # Konfigurasi named Firestore DB & emulator (port 8085)
├── firebase-blueprint.json              # Skema entitas ScanHistory & FavoriteProduct
├── firestore.rules                      # Security rules ketat berbasis kepemilikan UID
├── firestore.test.js                    # Unit test Firestore security rules (Node + Emulator)
├── metadata.json                        # Metadata proyek AI Studio
└── .env.example                         # Catatan variabel lingkungan (tanpa Gemini API key klien)
```

---

## Setup & Konfigurasi Lokal

### Prasyarat
- **JDK 21** (sesuai lingkungan CI) atau JDK 17+ yang kompatibel dengan Gradle 9.3.1.
- **Android SDK 36.1** (`platforms;android-36.1`, `platforms;android-36`, `build-tools;36.0.0`).
- **Android Studio** terbaru yang mendukung AGP `9.1.1` & Kotlin `2.4.21`.
- (Opsional, untuk test Firestore rules) **Node.js 18+** dan **Firebase CLI**.

### 1. Konfigurasi Firebase (`google-services.json`)
File `app/google-services.json` tidak disertakan di repositori (build tetap dapat dikompilasi berkat `googleServices.missing.passthrough=true`, tetapi fitur runtime Firebase memerlukannya):
1. Buat atau hubungkan proyek Firebase dengan Android package name **`com.aistudio.raklens.xqvmkp`** (atau sesuaikan `applicationId` di `app/build.gradle.kts`).
2. Aktifkan layanan berikut di Firebase Console:
   - **Firebase Authentication** -> aktifkan provider **Google**.
   - **Cloud Firestore** -> sesuaikan database ID di `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id`) dan `firebase.json`.
   - **Firebase AI Logic** (Gemini Developer API / Vertex AI sesuai konfigurasi proyek Firebase).
   - **Firebase App Check** -> daftarkan provider **Debug** (untuk pengembangan) dan **reCAPTCHA** (untuk release, sesuaikan `recaptcha_site_key`).
3. Daftarkan **SHA-1** dari `debug.keystore` (dan release keystore) di Firebase Console agar Google Sign-In melalui Credential Manager tidak gagal dengan `DEVELOPER_ERROR`.
4. Unduh `google-services.json` dan letakkan di `app/google-services.json` (pastikan berisi `default_web_client_id`).

### 2. Menyiapkan Debug Keystore
`app/build.gradle.kts` mengonfigurasi signing debug menggunakan `${rootDir}/debug.keystore`:
```bash
keytool -genkeypair -v -keystore debug.keystore \
  -storepass android -alias androiddebugkey -keypass android \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

### 3. App Check Debug Token (Opsional saat Development)
Pada build `DEBUG`, `AppCheckHelper` membaca token debug dari Intent extra `FIREBASE_APPCHECK_DEBUG_TOKEN` saat launch, atau menghasilkan token baru lewat `DebugAppCheckProviderFactory` yang muncul di Logcat untuk didaftarkan di Firebase Console:
```bash
adb shell am start -n com.aistudio.raklens.xqvmkp/com.example.MainActivity \
  --es FIREBASE_APPCHECK_DEBUG_TOKEN "<TOKEN_DEBUG_ANDA>"
```

### 4. Konfigurasi Release Build
Untuk membangun varian `release`, siapkan environment variables berikut (atau letakkan keystore di `my-upload-key.jks` pada root proyek):
- `KEYSTORE_PATH` (default: `${rootDir}/my-upload-key.jks`)
- `STORE_PASSWORD`
- `KEY_PASSWORD` (alias tetap: `upload`)

---

## Build, Testing & Firestore Emulator

### Build APK Debug
```bash
gradle :app:assembleDebug --no-daemon --stacktrace
```
Output APK berada di `app/build/outputs/apk/debug/app-debug.apk`.

### Menjalankan Android Unit Tests
```bash
gradle :app:testDebugUnitTest
```
Mencakup:
- `ShelfMathEngineTest`: Verifikasi format IDR Indonesia, pemilihan pemenang `PALING_HEMAT`, deteksi `isFakePromo` / `isHighSugar` / `isOverpriced`, serta *re-ranking* `RENDAH_GULA` dan `TINGGI_PROTEIN`.
- `ExampleRobolectricTest`: Verifikasi pembacaan string resource `app_name == "RakLens"` pada Robolectric SDK 36.

### Menjalankan Firestore Security Rules Tests
Memerlukan Firebase CLI (`firebase emulators:exec`) dan paket `@firebase/rules-unit-testing`:
```bash
firebase emulators:exec --only firestore "node --test firestore.test.js"
```
Suite ini memverifikasi:
- Penolakan akses *unauthenticated* pada `scan_history` dan `favorites`.
- Hak CRUD penuh bagi pemilik UID dengan payload valid.
- Penolakan *extra/ghost fields* (termasuk field `id`), penolakan timestamp masa depan, dan proteksi immutability `createdAt`.
- Isolasi lintas pengguna (User B tidak bisa baca/ubah/hapus data milik User A).

---

## CI/CD (GitHub Actions)

Workflow [.github/workflows/build-apk.yml](.github/workflows/build-apk.yml) berjalan otomatis pada setiap `push` dan dapat dipicu manual via `workflow_dispatch`:
1. Checkout repositori (`actions/checkout@v5`).
2. Setup JDK 21 Temurin (`actions/setup-java@v5`).
3. Setup Gradle 9.3.1 dengan caching (`gradle/actions/setup-gradle@v6`).
4. Install Android SDK `platforms;android-36.1`, `platforms;android-36`, `platform-tools`, dan `build-tools;36.0.0`.
5. Menyiapkan `debug.keystore` (decode dari `debug.keystore.base64` jika tersedia, atau auto-generate lewat `keytool`).
6. Build `:app:assembleDebug`.
7. Mengunggah artifact **`RakLens-debug-apk`** (`app/build/outputs/apk/debug/app-debug.apk`).

---

## Catatan Teknis & Hal Penting

1. **Package Namespace vs Application ID**: `namespace` modul masih `com.example` (bawaan template), sementara `applicationId` produksi adalah `com.aistudio.raklens.xqvmkp`.
2. **Nama Database Firestore Khusus**: Repositori tidak menggunakan database `(default)`, melainkan named database `ai-studio-android-a66c2486-8e8b-46b7-9f0b-c5376e3eb364` (didefinisikan di `firebase_applet_config.xml` dan `firebase.json`).
- **Tema Terang & Gelap Penuh**: `RakLensTheme` menyediakan `RakLensThemeTokens.colors` untuk mode terang dan mode gelap (dengan kontras WCAG AA) yang dapat diganti langsung dari menu akun maupun layar login, tersimpan otomatis di `SharedPreferences`, dan menyinkronkan warna ikon status bar serta navigation bar.
- **Konfirmasi Hapus & Pemulihan Error Cloud**: Operasi hapus riwayat, hapus favorit, maupun bersihkan item yang sudah dibeli dilindungi dialog konfirmasi, dan error sinkronisasi cloud menyediakan tombol muat ulang langsung.
4. **Release Minification**: `isMinifyEnabled = false` pada build type `release`; jika diaktifkan di masa depan, kelas model Firestore sudah dilengkapi anotasi `@Keep` pada `CloudModels.kt`.
5. **Komparasi Lintas Satuan**: `ShelfMathEngine.evaluate()` mengelompokkan batas harga & kepadatan gula per `NetUnit` (`ml`, `g`, `pcs`) sehingga foto dengan satuan campuran tidak memicu false-positive *Kurang Hemat* atau *Promo Jebakan*, serta menampilkan catatan transparansi di `HeroVerdictCard`.
