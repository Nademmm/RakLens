# RakLens - Technical Reference

Dokumen ini merinci arsitektur internal, kontrak data, logika AI, rumus matematika deterministik, aturan keamanan Firestore, serta spesifikasi komponen UI pada proyek **RakLens**.

---

## Daftar Isi

1. [Integrasi AI Vision (`ShelfScannerRepository`)](#1-integrasi-ai-vision-shelfscannerrepository)
2. [Mesin Kalkulasi Deterministik (`ShelfMathEngine`)](#2-mesin-kalkulasi-deterministik-shelfmathengine)
3. [Pipeline Gambar (`ImageUtils`)](#3-pipeline-gambar-imageutils)
4. [Autentikasi & App Check (`GoogleAuthHelper` & `AppCheckHelper`)](#4-autentikasi--app-check-googleauthhelper--appcheckhelper)
5. [Lapisan Cloud & Kontrak Firestore (`ShelfCloudRepository` & `firestore.rules`)](#5-lapisan-cloud--kontrak-firestore-shelfcloudrepository--firestorerules)
6. [State Management (`RakLensViewModel` & `CloudHistoryViewModel`)](#6-state-management-raklensviewmodel--cloudhistoryviewmodel)
7. [Desain Visual, Komponen UI & Katalog `testTag`](#7-desain-visual-komponen-ui--katalog-testtag)
8. [Rekomendasi Pengembangan Lanjutan](#8-rekomendasi-pengembangan-lanjutan)

---

## 1. Integrasi AI Vision (`ShelfScannerRepository`)

File: [ShelfScannerRepository.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ShelfScannerRepository.kt)

### Model & Strategi Fallback
RakLens mengakses Gemini melalui **Firebase AI Logic SDK** (`Firebase.ai.generativeModel`) sehingga tidak ada API key Gemini yang disimpan di sisi klien.

| Peran | Nama Model | `ThinkingLevel` | `maxOutputTokens` | Timeout |
|---|---|---|---|---|
| Primary | `gemini-4-hydrogen` | `ThinkingLevel.LOW` | `8192` | `25.000 ms` (25 detik) |
| Fallback | `gemini-3.5-flash-lite` | `ThinkingLevel.MINIMAL` | `8192` | `35.000 ms` (35 detik) |

**Kondisi pemicu fallback (`runWithFallback`)**:
- Primary mengalami `TimeoutCancellationException` (> 25 detik).
- Primary mengalami *transient failure* (`isTransientAiFailure`):
  - `RequestTimeoutException` atau `QuotaExceededException`.
  - `ServerException` dengan status HTTP `429`, `503`, `504` atau pesan berisi `"unavailable"`, `"overloaded"`, `"high demand"`, `"resource exhausted"`, `"resource_exhausted"`, `"quota"`, `"rate limit"`, `"too many requests"`, `"deadline exceeded"`.
- **Tidak fallback** jika error non-transien: HTTP `400`, `401`, `403`, atau pesan mengandung `"app check"`, serta `CancellationException` coroutine.

### Skema JSON Terstruktur (`responseSchema`)
Output dikunci ke `responseMimeType = "application/json"` dengan struktur berikut:

```json
{
  "shelf_summary": "String (1-2 kalimat Bahasa Indonesia ringkas tentang pilihan terpintar & peringatan)",
  "products": [
    {
      "id": "prod_1",
      "name": "Ultra Milk Full Cream 250ml",
      "price_idr": 6500.0,
      "is_price_estimated": false,
      "net_content_value": 250.0,
      "net_content_unit": "ml | g | pcs",
      "promo_label_seen": "Beli 2 Rp 12.000 | null",
      "sugar_g_per_pack": 12.0,
      "protein_g_per_pack": 8.0,
      "calories_kcal_per_pack": 150.0,
      "is_nutrition_estimated": true,
      "box_2d": [120, 100, 480, 320],
      "short_insight": "Maksimal 12 kata Bahasa Indonesia"
    }
  ]
}
```

Field opsional di skema: `price_idr`, `promo_label_seen`.

### Sanitasi & Fallback Parsing (`parseResponse`)
Untuk mencegah crash dari nilai JSON yang tidak lengkap atau menyimpang:
- `id`: default `"prod_${i + 1}"` jika kosong.
- `name`: default `"Produk ${i + 1}"` jika kosong.
- `price_idr`: jika null atau `<= 0.0`, diisi fallback `10000.0` dan `isPriceEstimated = true`.
- `net_content_value`: jika `<= 0.0`, diisi fallback `250.0`.
- `net_content_unit`: dipetakan melalui `NetUnit.fromRaw()` (`ml`/`l`/`liter` -> `ML`, `g`/`gr`/`gram`/`kg` -> `G`, `pcs`/`buah`/`biji`/`sachet`/`pak` -> `PCS`, lainnya -> `ML`).
- `sugarGPerPack`, `proteinGPerPack`, `caloriesKcalPerPack`: di-clamp `>= 0.0`.
- `box_2d`: jika kurang dari 4 elemen, dibuat grid fallback 3 kolom yang tidak tumpang tindih. Kelas `BoundingBox` juga meng-clamp koordinat ke rentang aman `[0..999]` (min) dan `[min+1..1000]` (max).

### Pembaruan Tahap Streaming
Saat `generateContentStream()` berjalan, `onStageText` diperbarui berdasarkan panjang teks JSON yang sudah diterima:
1. Awal request (stage 0): `"Mendeteksi produk di rak..."`
2. Panjang buffer `> 120` karakter (stage 1): `"Membaca harga & takaran bersih..."`
3. Panjang buffer `> 450` karakter (stage 2): `"Menghitung perbandingan per 100ml/g..."`

---

## 2. Mesin Kalkulasi Deterministik (`ShelfMathEngine`)

File: [ShelfMathEngine.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/domain/ShelfMathEngine.kt)

Seluruh perhitungan matematis dijalankan secara lokal di perangkat agar konsisten dan dapat diuji dengan unit test.

### Metrik Dasar per Produk
Dengan pengaman batas bawah `safeContent = max(netContentValue, 1.0)` dan `safePrice = max(priceIdr, 100.0)`:

- **Harga per 100 unit**:
  $$\text{pricePer100} = \frac{\text{safePrice}}{\text{safeContent}} \times 100$$
- **Gula per 100 unit**:
  $$\text{sugarPer100} = \frac{\max(\text{sugarGPerPack}, 0)}{\text{safeContent}} \times 100$$
- **Protein per Rp 10.000**:
  $$\text{proteinPer10k} = \frac{\max(\text{proteinGPerPack}, 0)}{\text{safePrice}} \times 10000$$

### Normalisasi & Smart Score (`PILIHAN_CERDAS`)
Setiap metrik dinormalisasi ke rentang $[0, 1]$ menggunakan min-max scaling lintas produk dalam satu foto (mengembalikan `1.0` jika $\max - \min < 10^{-6}$):
- `valueScore` = normalisasi terbalik (lebih murah = lebih tinggi) dari `pricePer100`
- `sugarScore` = normalisasi terbalik (lebih rendah gula = lebih tinggi) dari `sugarPer100`
- `proteinScore` = normalisasi searah (lebih tinggi protein = lebih tinggi) dari `proteinPer10k`

$$\text{smartScore} = (\text{valueScore} \times 45) + (\text{sugarScore} \times 35) + (\text{proteinScore} \times 20)$$

Rentang `smartScore` adalah `0` hingga `100`.

### Aturan Deteksi Flag & Peringatan
| Flag | Kondisi Deterministik |
|---|---|
| `isBestValueOverall` | `abs(pricePer100 - minPrice) < 0.01` |
| `isOverpriced` | `minPrice > 0.0 && pricePer100 > minPrice * 1.15` (>15% lebih mahal dari termurah) |
| `isFakePromo` | `isOverpriced && !promoLabelSeen.isNullOrBlank()` |
| `isHighSugar` | `sugarGPerPack > 20.0 || sugarPer100 > 10.0` |
| `percentMoreExpensiveThanBest` | `round(((pricePer100 - minPrice) / minPrice) * 100).coerceAtLeast(0)` |

Catatan agregasi pada `ShelfAnalysisResult`:
- `fakePromoCount`: jumlah item dengan `isFakePromo == true`.
- `overpricedCount`: jumlah item dengan `isOverpriced && !isFakePromo` (agar tidak dihitung ganda bersama promo jebakan).
- `highSugarCount`: jumlah item dengan `isHighSugar == true`.

### Aturan Pemeringkatan (Comparator & Tie-Breaker)
| `ShoppingGoal` | Kriteria Utama | Tie-Breaker |
|---|---|---|
| `PALING_HEMAT` | `pricePer100Unit` (terkecil) | `sugarPer100Unit` (terkecil) |
| `RENDAH_GULA` | `sugarPer100Unit` (terkecil) | `pricePer100Unit` (terkecil) |
| `TINGGI_PROTEIN` | `proteinPer10kIdr` (terbesar) | `pricePer100Unit` (terkecil) |
| `PILIHAN_CERDAS` | `smartScore` (terbesar) | `pricePer100Unit` (terkecil) |

### Pemformatan Angka Indonesia
- Pemisah ribuan: `.` (titik), pemisah desimal: `,` (koma) menggunakan `Locale("id", "ID")`.
- `formatIdr(6500.0)` -> `"Rp 6.500"`.
- `formatDecimal(12.5)` -> `"12,5"`, `formatDecimal(12.0)` -> `"12"`.

---

## 3. Pipeline Gambar (`ImageUtils`)

File: [ImageUtils.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ImageUtils.kt)

- **Batas Resolusi (`MAX_DIMENSION_PX = 1600`)**: Baik gambar dari kamera, galeri, maupun drawable sampel diturunkan skalanya agar sisi terpanjang maksimal `1600px` sebelum dianalisis AI.
- **Decoding Hemat Memori**: `loadOrientedBitmap` membaca dimensi awal dengan `inJustDecodeBounds = true`, menghitung `inSampleSize` kelipatan 2 (`largest / inSampleSize > maxDim * 2`), lalu decode `ARGB_8888`.
- **Koreksi Orientasi EXIF**: Membaca `ExifInterface.TAG_ORIENTATION` dan menerapkan rotasi (90/180/270 derajat) atau flip horizontal/vertikal via `Matrix` agar koordinat bounding box AI sejajar dengan gambar yang tampil.
- **Penyimpanan Foto Kamera**: `createCameraOutputFile()` menulis ke `context.cacheDir/camera/shelf_scan_<timestamp>.jpg` yang diekspos aman ke aplikasi kamera lewat `FileProvider` (`${applicationId}.fileprovider`, didefinisikan di `res/xml/file_paths.xml`).
- **Sinkronisasi Foto Contoh ke Galeri**: `ensureSamplePhotosInGallery()` menyimpan `raklens_contoh_minuman.jpg` dan `raklens_contoh_snack.jpg` ke `Pictures/RakLens` melalui `MediaStore` (API 29+ / Android 10+, tanpa runtime permission) dengan mekanisme cek duplikat `DISPLAY_NAME` dan flag `IS_PENDING`.

---

## 4. Autentikasi & App Check (`GoogleAuthHelper` & `AppCheckHelper`)

### Firebase App Check
File: [AppCheckHelper.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/appcheck/AppCheckHelper.kt)

Dipanggil di `MainActivity.onCreate()` **sebelum** `setContent` dan sebelum ViewModel/Firebase SDK lain diakses:
- Memastikan `FirebaseApp.initializeApp(context)` dipanggil jika belum ada instance.
- **Mode `BuildConfig.DEBUG`**:
  - Mengecek Intent extra `FIREBASE_APPCHECK_DEBUG_TOKEN`. Jika ada, token disimpan sinkron (`.commit()`) ke `SharedPreferences` `com.google.firebase.appcheck.debug.store.<persistenceKey>` dengan key `com.google.firebase.appcheck.debug.DEBUG_SECRET`.
  - Memasang `DebugAppCheckProviderFactory`.
- **Mode Release**:
  - Membaca string resource `recaptcha_site_key` (didefinisikan di `firebase_applet_config.xml`).
  - Memasang `RecaptchaAppCheckProviderFactory.getInstance(siteKey)`.

### Google Sign-In & Auth State
File: [GoogleAuthHelper.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/auth/GoogleAuthHelper.kt)

- **`authStateFlow()`**: Membungkus `FirebaseAuth.AuthStateListener` ke dalam `callbackFlow<FirebaseUser?>`. `RakLensApp` menggunakan `key(user.uid)` untuk me-reset penuh seluruh ViewModel & repository ketika user berganti atau logout.
- **`attemptAutoSignIn()`**: Dijalankan otomatis di `AuthScreen` menggunakan `GetGoogleIdOption` (`setFilterByAuthorizedAccounts(true)`, `setAutoSelectEnabled(true)`) memakai `R.string.default_web_client_id`.
- **`onGoogleSignInClicked()`**: Membuka dialog pemilih akun Google via `GetSignInWithGoogleOption`, menukar `idToken` dengan `GoogleAuthProvider.getCredential(idToken, null)` ke `Firebase.auth.signInWithCredential()`.
- **`signOut()`**: Menggunakan `withContext(NonCancellable)` agar tetap tuntas meski UI berpindah, memanggil `credentialManager.clearCredentialState()` lalu `Firebase.auth.signOut()`.
- **Pemetaan Error**: Menerjemahkan `NoCredentialException`, `DEVELOPER_ERROR` / SHA-1 mismatch, dan masalah jaringan ke pesan Bahasa Indonesia yang jelas.

---

## 5. Lapisan Cloud & Kontrak Firestore (`ShelfCloudRepository` & `firestore.rules`)

File terkait:
- [CloudModels.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/model/CloudModels.kt)
- [ShelfCloudRepository.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ShelfCloudRepository.kt)
- [FirestoreErrorHandler.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/FirestoreErrorHandler.kt)
- [firestore.rules](file:///d:/myproject/RakLens/firestore.rules)
- [firebase-blueprint.json](file:///d:/myproject/RakLens/firebase-blueprint.json)

### Database & Path Koleksi
- **Named Database ID**: `ai-studio-android-a66c2486-8e8b-46b7-9f0b-c5376e3eb364` (diambil dari `R.string.firestore_database_id`).
- **Riwayat Scan**: `/users/{userId}/scan_history/{scanId}`
- **Favorit / Checklist Belanja**: `/users/{userId}/favorites/{favoriteId}`

### Skema Dokumen `ScanHistoryEntity`
| Field | Tipe | Batasan Validasi (`firestore.rules` & Repo) |
|---|---|---|
| `userId` | `string` | Wajib sama dengan `request.auth.uid` (immutable saat update) |
| `goalName` | `string` | Enum: `PALING_HEMAT`, `RENDAH_GULA`, `TINGGI_PROTEIN`, `PILIHAN_CERDAS` |
| `shelfSummary` | `string` | Panjang `<= 600` karakter |
| `winnerName` | `string` | Panjang `1..140` karakter |
| `winnerPricePer100` | `number` | `0..100.000.000` |
| `winnerUnit` | `string` | Enum: `ml`, `g`, `pcs` |
| `heroSavingsBadge` | `string` | Panjang `<= 200` karakter |
| `itemCount` | `int` | `1..10` |
| `fakePromoCount` | `int` | `0..10` |
| `highSugarCount` | `int` | `0..10` |
| `summaryItems` | `list<map>` | `1..10` item, elemen pertama harus `map` (`name`, `priceIdr`, `netContentValue`, `netContentUnit`, `pricePer100Unit`, `sugarGPerPack`, `proteinGPerPack`, `caloriesKcalPerPack`, `shortInsight`) |
| `createdAt` | `timestamp` | `FieldValue.serverTimestamp()`, wajib `<= request.time` (immutable) |
| `updatedAt` | `timestamp` | `FieldValue.serverTimestamp()`, wajib `<= request.time` |

### Skema Dokumen `FavoriteProductEntity`
| Field | Tipe | Batasan Validasi (`firestore.rules` & Repo) |
|---|---|---|
| `userId` | `string` | Wajib sama dengan `request.auth.uid` (immutable) |
| `productName` | `string` | Panjang `1..140` karakter |
| `priceIdr` | `number` | `> 0` dan `<= 100.000.000` (repo clamp `100..100.000.000`) |
| `netContentValue` | `number` | `> 0` dan `<= 1.000.000` (repo clamp `1..1.000.000`) |
| `netContentUnit` | `string` | Enum: `ml`, `g`, `pcs` |
| `pricePer100Unit` | `number` | `0..100.000.000` |
| `sugarGPerPack` | `number` | `0..10.000` |
| `proteinGPerPack` | `number` | `0..10.000` |
| `caloriesKcalPerPack` | `number` | `0..50.000` |
| `priceEstimated` | `bool` | `true` jika harga hasil estimasi AI & belum diedit manual |
| `purchased` | `bool` | Status checklist belanja (default `false`) |
| `note` | `string` | Panjang `<= 200` karakter (diisi dari `shortInsight`) |
| `createdAt` | `timestamp` | `FieldValue.serverTimestamp()`, wajib `<= request.time` (immutable) |
| `updatedAt` | `timestamp` | `FieldValue.serverTimestamp()`, wajib `<= request.time` |

### Pertahanan Keamanan Firestore (`firestore.rules`)
1. **Default Deny-All**: `match /{document=**} { allow read, write: if false; }`.
2. **Isolasi Kepemilikan**: Semua operasi mensyaratkan `request.auth != null && request.auth.uid == userId`.
3. **Validasi ID Dokumen**: `^[a-zA-Z0-9_\-]+$` dengan panjang `1..128`.
4. **Exact Key Allowlist pada Create**: Menggunakan kombinasi `hasAll([...])` dan `hasOnly([...])` sehingga *ghost fields* atau field `@DocumentId` (`id`) akan ditolak.
5. **Diff Allowlist pada Update**:
   - `scan_history`: hanya boleh mengubah `goalName`, `winnerName`, `winnerPricePer100`, `winnerUnit`, `heroSavingsBadge`, `updatedAt`.
   - `favorites`: hanya boleh mengubah `purchased`, `priceIdr`, `netContentValue`, `netContentUnit`, `pricePer100Unit`, `priceEstimated`, `note`, `updatedAt`.
6. **Observabilitas Realtime**: Query `orderBy("createdAt", DESCENDING)` menggunakan `DocumentSnapshot.ServerTimestampBehavior.ESTIMATE` agar item baru langsung tampil mulus sebelum konfirmasi server selesai.
7. **Structured Error Logging**: `FirestoreErrorHandler` mencatat detail error, `operationType`, `path`, dan metadata `authInfo` dalam format JSON ke Logcat (`FirestoreError`), lalu menerjemahkan kode `PERMISSION_DENIED`, `UNAVAILABLE`, dan `RESOURCE_EXHAUSTED` ke pesan Bahasa Indonesia.

---

## 6. State Management (`RakLensViewModel` & `CloudHistoryViewModel`)

### `RakLensViewModel`
File: [RakLensViewModel.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/RakLensViewModel.kt)

State machine layar pemindaian (`ScanScreenState`):
- `Idle`: Beranda capture (`CaptureHomeView`).
- `Loading(previewBitmap, stageText, stageIndex)`: Pemrosesan gambar & streaming AI (`StagedLoadingView`).
- `Success(bitmap, analysis)`: Hasil lengkap (`SpatialShelfViewer` + `HeroVerdictCard` + `RankedProductCard` / `CompactComparisonTable`).
- `Error(previewBitmap, message, isEmptyDetection)`: Pesan kegagalan atau deteksi kosong (`ScanErrorView`) dengan opsi *Coba Lagi* (`retryLastAnalysis()` menggunakan `lastBitmap`) atau *Pilih Foto Lain*.

UI state tambahan (`RakLensUiState`):
- `selectedGoal`: default `ShoppingGoal.PALING_HEMAT`.
- `showOverlay`: default `true`.
- `viewMode`: `CARDS` atau `TABLE`.
- `selectedProductId`: sinkronisasi sorotan antara bounding box di foto dan kartu/baris tabel.
- `editingProduct`: memicu penampilan `EditProductSheet` saat non-null.

### `CloudHistoryViewModel`
File: [CloudHistoryViewModel.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/CloudHistoryViewModel.kt)

- Mengamati `historyState` dan `favoritesState` sebagai `StateFlow<CloudUiState<List<...>>>` dengan `SharingStarted.WhileSubscribed(5000L)`.
- Menurunkan `favoriteNames: StateFlow<Set<String>>` (nama produk *lowercase trimmed*) untuk menandai tombol bookmark aktif pada kartu hasil scan.
- **Deduplikasi Simpan Riwayat**: `buildScanSignature(analysis)` membentuk kunci `"${goal.name}|name:price:net,..."` dan menyimpannya di `savedSignatures` selama sesi berlangsung sehingga tombol *"Simpan ke Riwayat"* berubah menjadi *"Tersimpan di Riwayat Cloud"* dan tidak membuat duplikat tidak sengaja.
- **One-shot Feedback**: `actionMessage` ditampilkan melalui `SnackbarHost` di `RakLensApp` lalu dibersihkan via `clearActionMessage()`.

---

## 7. Desain Visual, Komponen UI & Katalog `testTag`

### Sistem Desain (*Swiss-Grid Precision*)
- **Palet Warna** ([Color.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/theme/Color.kt)):
  - Kanvas & Permukaan: `SurfaceCanvas (#FAFAFA)`, `SurfaceCard (#FFFFFF)`, `SurfaceMuted (#F1F5F9)`, `SurfaceSubtle (#F8FAFC)`, `BorderHairline (#E2E8F0)`.
  - Tinta: `InkPrimary (#0F172A)`, `InkSecondary (#475569)`, `InkMuted (#64748B)`.
  - Aksen Semantik (khusus makna data): Emerald (`#10B981` = terbaik/hemat), Amber (`#F59E0B` = kurang hemat), Red (`#EF4444` = promo jebakan / gula tinggi / error), Cobalt (`#2563EB` = aktif/terpilih/interaksi).
- **Tipografi** ([Type.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/theme/Type.kt)):
  - Heading & Label: `Plus Jakarta Sans`.
  - Body Copy: `Inter`.
  - Angka Harga, Takaran & Nutrisi: `JetBrains Mono` dengan `fontFeatureSettings = "tnum"` (`TabularDisplayStyle`, `TabularMetricStyle`, `TabularSmallStyle`) agar kolom angka rata lurus saat dibandingkan.

### Penanganan Navigasi & Tombol Back (`RakLensApp.kt`)
- Menggunakan 3 tab di `NavigationBar`: `Scan Rak`, `Riwayat`, `Favorit`.
- `BackHandler`:
  - Jika berada di tab `Riwayat` atau `Favorit`, tombol Back kembali ke tab `Scan Rak`.
  - Jika berada di tab `Scan Rak` dan state bukan `Idle`, tombol Back memanggil `resetToCapture()`.

### Katalog `testTag` (untuk UI Automation / Compose Testing)
| Komponen | `testTag` |
|---|---|
| `AuthScreen` | `google_sign_in_button` |
| `TopControlBar` | `rescan_button`, `account_menu_button`, `sign_out_menu_item`, `goal_chip_<goal_lowercase>` |
| `RakLensApp` Navigation | `nav_tab_scan`, `nav_tab_history`, `nav_tab_favorites` |
| `CaptureHomeView` | `camera_scan_button`, `gallery_upload_button`, `sample_drinks_button`, `sample_snacks_button` |
| `StagedLoadingView` & `ScanErrorView` | `loading_stage_card`, `error_card`, `retry_button` |
| `SpatialShelfViewer` | `overlay_toggle_switch`, `bbox_<productId>` |
| `HeroVerdictCard` | `hero_verdict_card`, `save_history_button` |
| `ProductComparisonSection` | `view_mode_cards`, `view_mode_table`, `product_card_<productId>`, `favorite_button_<productId>`, `edit_button_<productId>`, `comparison_table` |
| `EditProductSheet` | `edit_price_input`, `edit_net_input`, `save_edit_button` |
| `HistoryTabScreen` | `history_empty_state`, `history_list`, `history_card_<id>`, `delete_history_<id>` |
| `FavoritesTabScreen` | `favorites_empty_state`, `favorites_list`, `favorite_card_<id>`, `toggle_favorite_<id>`, `delete_favorite_<id>` |

---

## 8. Rekomendasi Pengembangan Lanjutan

Berdasarkan pembacaan kode sumber saat ini, berikut area yang dapat ditingkatkan pada iterasi berikutnya:

1. **Normalisasi Unit Lintas Kategori di `ShelfMathEngine`**: Saat ini `minPrice` dihitung lintas semua produk meski campur antara `ml`, `g`, dan `pcs`. Mengelompokkan evaluasi `isOverpriced` per `NetUnit` akan mencegah false positive ketika satu foto berisi minuman (`ml`) sekaligus snack (`g`).
2. **Dukungan Dark Mode Penuh**: `DarkColorScheme` sudah didefinisikan di `Theme.kt`, tetapi komponen UI masih mengacu langsung ke konstanta warna terang (`SurfaceCard`, `InkPrimary`, dll.). Memigrasikan referensi warna komponen ke `MaterialTheme.colorScheme` akan mengaktifkan mode gelap secara otomatis.
3. **Pembersihan File Cache Kamera**: `ImageUtils.createCameraOutputFile()` membuat file JPEG baru di `cacheDir/camera/` setiap kali foto diambil; pembersihan berkala file lama akan menjaga penggunaan penyimpanan cache.
4. **Refactor Package Namespace**: Mengubah `namespace` dan struktur direktori `com.example` agar konsisten dengan brand `RakLens` / `applicationId` produksi.
5. **Pengujian Lebih Luas**: Menambahkan unit test untuk `ShelfScannerRepository.parseResponse()` (uji edge case JSON/bounding box) dan Compose UI test memanfaatkan katalog `testTag` yang sudah tersedia lengkap.
