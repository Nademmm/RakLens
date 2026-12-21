# RakLens - Technical Reference

Dokumen ini merinci arsitektur internal, kontrak data, logika AI Vision & fallback, pipeline akurasi pasca-scan, 3-tier data gizi faktual, rumus matematika deterministik, aturan keamanan Firestore, serta spesifikasi komponen UI pada proyek **RakLens**.

---

## Daftar Isi

1. [Integrasi AI Vision & OCR Label (`ShelfScannerRepository`)](#1-integrasi-ai-vision--ocr-label-shelfscannerrepository)
2. [Pipeline Akurasi, Anti-Halusinasi & Non-Makanan (`ShelfProductPostProcessor`)](#2-pipeline-akurasi-anti-halusinasi--non-makanan-shelfproductpostprocessor)
3. [3-Tier Data Gizi Faktual (`ProductCatalogRepository`, `IndonesianProductCatalog`, `OpenFoodFactsClient`)](#3-3-tier-data-gizi-faktual)
4. [Mesin Kalkulasi Deterministik (`ShelfMathEngine`)](#4-mesin-kalkulasi-deterministik-shelfmathengine)
5. [Pipeline Gambar & Optimasi Memori (`ImageUtils`)](#5-pipeline-gambar--optimasi-memori-imageutils)
6. [Preferensi Diet & Detektor Alergen (`DietPreferences.kt`)](#6-preferensi-diet--detektor-alergen-dietpreferenceskt)
7. [Autentikasi & App Check (`GoogleAuthHelper` & `AppCheckHelper`)](#7-autentikasi--app-check-googleauthhelper--appcheckhelper)
8. [Lapisan Cloud & Kontrak Firestore (`ShelfCloudRepository` & `firestore.rules`)](#8-lapisan-cloud--kontrak-firestore-shelfcloudrepository--firestorerules)
9. [State Management (`RakLensViewModel` & `CloudHistoryViewModel`)](#9-state-management-raklensviewmodel--cloudhistoryviewmodel)
10. [Desain Visual, Komponen UI & Katalog `testTag`](#10-desain-visual-komponen-ui--katalog-testtag)

---

## 1. Integrasi AI Vision & OCR Label (`ShelfScannerRepository`)

File: [ShelfScannerRepository.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ShelfScannerRepository.kt)

### Model & Strategi Failover (`analyzeShelfImage` & `analyzeNutritionLabelImage`)
RakLens mengakses Gemini melalui **Firebase AI Logic SDK** (`Firebase.ai.generativeModel`) tanpa menaruh API key Gemini mentah di kode klien.

| Tugas | Tier | Model | `ThinkingLevel` | `maxOutputTokens` | Timeout |
|---|---|---|---|---|---|
| Scan Rak (`analyzeShelfImage`) | Primary (#0) | `gemini-helium` | `LOW` | `8192` | `30.000 ms` (`RequestOptions 36s`) |
| Scan Rak (`analyzeShelfImage`) | Fallback #1 | `gemini-4-hydrogen` | `LOW` | `8192` | `30.000 ms` (`RequestOptions 36s`) |
| Scan Rak (`analyzeShelfImage`) | Fallback #2 | `gemini-3.5-flash-lite` | `MEDIUM` | `8192` | `22.000 ms` (`RequestOptions 28s`) |
| OCR Label Gizi (`analyzeNutritionLabelImage`) | Primary (#0) | `gemini-helium` | `LOW` (`temp 0.0f`) | `2048` | `30.000 ms` |
| OCR Label Gizi (`analyzeNutritionLabelImage`) | Fallback #1 | `gemini-4-hydrogen` | `LOW` (`temp 0.0f`) | `2048` | `30.000 ms` |
| OCR Label Gizi (`analyzeNutritionLabelImage`) | Fallback #2 | `gemini-3.5-flash-lite` | `LOW` (`temp 0.0f`) | `2048` | `22.000 ms` |

- Pemindaian rak memakai `model.generateContent(inputContent)` (single-shot JSON) disertai *coroutine stage ticker* agar tidak macet oleh buffering socket SSE.
- **Cache Fingerprint Foto (LRU `12` entri)**: `computeBitmapFingerprint(bitmap)` menghitung digest SHA-256 dari dimensi + sampling piksel 24x24. Foto yang sama dalam sesi berjalan langsung dikembalikan dari memori tanpa memotong kuota harian API.
- **Retry Overload + Failover 3 Lapis (`executeShelfScanWithFallback`)**:
  - Urutan model: **`gemini-helium`** -> **`gemini-4-hydrogen`** -> **`gemini-3.5-flash-lite`** (`ThinkingLevel.MEDIUM`).
  - Timeout (`TimeoutCancellationException`), kuota `429` (`isQuotaLimitFailure`), atau model `404` (`isModelUnavailableFailure`) langsung berpindah ke tier berikutnya tanpa membuang kuota.
  - Error server/jaringan non-quota (`ServerException: overloaded`, `500`/`502`/`503`/`504`, `IOException`, `JSONException`) pada Helium/Hydrogen mendapat **1x retry** (`1,6 detik`), dan pada Flash Lite mendapat **2x retry** (`2,5 detik`, `3,5 detik`).
  - Error otentikasi/App Check (`400`, `401`, `403`, `"app check"`) **tidak di-retry** dan langsung dilaporkan.
- **Low-Recall Rescue Sweep (`shouldTriggerLowRecallRescue` & `mergeRescueProducts`)**: Jika model fallback hanya mendeteksi `<= 4` produk, atau Primary mendeteksi `<= 3` produk disertai `skipped_obscured_count >= 2`, sistem menjalankan 1x sapuan ulang (`RESCUE_TIMEOUT_MS = 18.000 ms`) yang menargetkan area/merek di luar kotak yang sudah ditemukan lalu menggabungkannya melalui `ShelfProductPostProcessor`.
- **Recovery JSON Terpotong (`repairTruncatedShelfJson`)**: Jika respons JSON rak padat terpotong di tengah objek terakhir, parser memotong ke objek produk lengkap terakhir dan menutup array `"products"` secara valid.

### Skema JSON Rak (`shelfResponseSchema`)
Menempatkan array `products` di urutan pertama (1-35 item unik) diikuti `skipped_obscured_count` dan `shelf_summary`. Setiap item memuat:
`id`, `brand`, `name`, `product_category` (`food_beverage` | `non_food`), `price_idr` (nullable), `price_evidence` (nullable), `is_price_estimated`, `net_content_value`, `net_content_unit` (`ml` | `g` | `pcs`), `promo_label_seen` (nullable), `facing_count`, `visibility_confidence` (`high` | `medium` | `low`), `sugar_g_per_pack`, `protein_g_per_pack`, `calories_kcal_per_pack`, `is_nutrition_estimated`, `box_2d`, `short_insight`.

### Skema OCR Label Gizi (`nutritionLabelSchema`)
Mengembalikan `label_readable`, `serving_size_text`, `servings_per_pack`, `calories_per_serving`, `sugar_g_per_serving`, `protein_g_per_serving`, `fat_g_per_serving`, `saturated_fat_g_per_serving`, `carbs_g_per_serving`, `sodium_mg_per_serving`, `fiber_g_per_serving`, dan `ingredients_text`. Nilai per kemasan dihitung deterministik di Kotlin: `nilai_per_sajian * servings_per_pack` (`0.5..50.0`).

---

## 2. Pipeline Akurasi, Anti-Halusinasi & Non-Makanan (`ShelfProductPostProcessor`)

File: [ShelfProductPostProcessor.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/domain/ShelfProductPostProcessor.kt)

Setiap respons Gemini selalu melalui 4 tahap deterministik di `ShelfProductPostProcessor.process()`:
1. **Filter Anti-Halusinasi (`isLikelyHallucinatedOrObscured`)**:
   - Membuang kotak noise terlalu kecil (`boxW < 14 || boxH < 14`), nama < 3 karakter, atau nama generik saja setelah token ukuran dibersihkan (mis. `"Minuman Botol 350ml"`).
   - Untuk deteksi `LOW confidence` tanpa harga: hanya dibuang jika kotaknya juga sangat kecil (`< 28`) atau hanya punya `<= 1` token identitas; produk tepi/rak bawah yang bermerek jelas tetap dipertahankan.
2. **Rekonsiliasi Harga OCR (`reconcilePriceWithEvidence`)**:
   - Mengekstrak angka Rupiah Indonesia (`6.900`, `19.500`, diskon final) dari `price_evidence` setelah membuang persen dan satuan isi (`ml`/`g`/`pcs`), memperbaiki bug OCR hilangnya angka nol (mis. `1950` -> `19500`).
3. **Klasifikasi Pengaman Non-Makanan (`classifyCategory`)**:
   - Selain mengikuti `product_category` dari AI, kamus lokal `nonFoodTokens` & `nonFoodPhrases` (75+ kata kunci ritel seperti `soklin`, `super pell`, `wipol`, `cif`, `lifebuoy`, `rinso`, `pantene`, `paseo`, `mamypoko`, `pepsodent`, dll.) memastikan produk non-konsumsi selalu berstatus `ProductCategory.NON_FOOD` dengan gizi `0.0` dan `NutritionSource.NOT_APPLICABLE`.
4. **Deduplikasi Multi-Lapis (`deduplicateIdenticalProducts` & `areSameSkuFacing`)**:
   - Hanya menggabungkan dua item jika satuan sama, selisih isi bersih `<= 3%`, tidak ada konflik pada `variantGroups` (rasa/aroma/kadar gula), dan:
     - Token inti identik (`tokensA == tokensB`), atau
     - Jaccard `>= 0.82` tanpa kata pembeda dua arah pada posisi berbeda (`IoU < 0.50`), atau
     - Tumpang tindih fisik kotak `IoU >= 0.65` dengan `jaccard >= 0.45`.
   - Saat digabung, kandidat terbaik (`candidateQualityScore`) dipertahankan dan `facingCount` dijumlahkan.

---

## 3. 3-Tier Data Gizi Faktual

Data gizi pada produk `FOOD_BEVERAGE` diperkaya melalui tiga lapis sumber jujur (`NutritionSource`):

1. **Tier 1A (`ProductCatalogRepository.kt`)**:
   - File: [ProductCatalogRepository.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ProductCatalogRepository.kt)
   - Mengambil koleksi publik `/product_catalog` dari named database Cloud Firestore (limit 500, timeout 2.5s, di-pre-load saat ViewModel aktif) dengan cache memori + offline persistence Firestore.
   - Dikelola lewat JSON [catalog/indonesia_catalog.json](file:///d:/myproject/RakLens/catalog/indonesia_catalog.json) dan script [scripts/seed-catalog.js](file:///d:/myproject/RakLens/scripts/seed-catalog.js).
2. **Tier 1B (`IndonesianProductCatalog.kt`)**:
   - File: [IndonesianProductCatalog.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/domain/IndonesianProductCatalog.kt)
   - Katalog fallback BPOM bawaan berisi 55+ produk minimarket Indonesia (susu UHT, teh kemasan, kopi RTD, isotonik, air mineral, keripik, wafer, biskuit, roti, mi instan) lengkap dengan makro per 100ml/g, takaran saji, dan daftar komposisi bahan. Entri Cloud selalu diprioritaskan di atas entri lokal.
3. **Tier 2 (`OpenFoodFactsClient.kt`)**:
   - File: [OpenFoodFactsClient.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/OpenFoodFactsClient.kt)
   - Dijalankan **non-blocking di background** oleh `RakLensViewModel` setelah hasil scan tampil di layar.
   - Menggunakan OkHttp + `Semaphore(2)` ke `https://id.openfoodfacts.org/cgi/search.pl`, mensyaratkan brand token cocok + overlap token `>= 45%` + batas fisika makronutrisi, lalu mengisi `NutritionSource.OPEN_FOOD_FACTS`, barcode EAN, makronutrisi per kemasan, dan daftar komposisi.
   - Cache memakai tipe sealed non-null (`CacheEntry.Hit` / `CacheEntry.Miss`) sehingga aman dari `NullPointerException` ketika server HTTP 503.
4. **Tier 3 (`SCANNED_LABEL`)**:
   - Jika produk belum terverifikasi atau pengguna ingin memverifikasi kemasan langsung, pengguna dapat memotret tabel Informasi Nilai Gizi belakang kemasan di `ProductDetailSheet`. Jika pengguna login, hasil verifikasi otomatis diarsipkan ke `/users/{uid}/nutrition_submissions`.

---

## 4. Mesin Kalkulasi Deterministik (`ShelfMathEngine`)

File: [ShelfMathEngine.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/domain/ShelfMathEngine.kt)

### Metrik Dasar (`computeNormalizedUnitPrice` & `evaluate`)
Dengan batas aman `safeContent = max(netContentValue, 1.0)` dan `safePrice = max(priceIdr, 100.0)`:
- **Satuan `ML` atau `G`**:
  $$\text{pricePer100Unit} = \frac{\text{safePrice}}{\text{safeContent}} \times 100 \quad (\text{label: per 100ml / per 100g})$$
  $$\text{sugarPer100Unit} = \frac{\max(\text{sugarGPerPack}, 0)}{\text{safeContent}} \times 100$$
- **Satuan `PCS`**:
  $$\text{pricePer100Unit} = \frac{\text{safePrice}}{\text{safeContent}} \quad (\text{label UI: per 1 pcs})$$
- **Efisiensi Protein**:
  $$\text{proteinPer10kIdr} = \frac{\max(\text{proteinGPerPack}, 0)}{\text{safePrice}} \times 10000$$

### Normalisasi Cohort per Satuan (`ml` / `g` / `pcs`) & Non-Food Guard
- Batas `minPrice`, `maxPrice`, `minSugar`, `maxSugar` dihitung **terpisah per kelompok `NetUnit` (`cohortBoundsByUnit`)** sehingga produk `ml` tidak dibandingkan dengan `g` atau `pcs`.
- Item `NON_FOOD` tidak pernah memengaruhi perhitungan batas gula/protein dan menerima `smartScore = valueScore * 100`. Untuk produk `FOOD_BEVERAGE`:
  $$\text{smartScore} = (\text{valueScore} \times 45) + (\text{sugarScore} \times 35) + (\text{proteinScore} \times 20)$$
- Pada tujuan `RENDAH_GULA` dan `TINGGI_PROTEIN`, item `FOOD_BEVERAGE` selalu diprioritaskan di atas `NON_FOOD` kecuali seluruh rak berisi `NON_FOOD` (`isAllNonFood == true`).

### Aturan Flag & Bagikan
- `isOverpriced`: `minPrice > 0.0 && pricePer100 > minPrice * 1.15` (dalam cohort satuan yang sama).
- `isFakePromo`: `isOverpriced && !promoLabelSeen.isNullOrBlank()`.
- `isHighSugar`: `false` untuk `NON_FOOD`; untuk `ML`/`G` -> `sugarGPerPack > 20.0 || sugarPer100 > 10.0`; untuk `PCS` -> `sugarGPerPack > 20.0`.
- `buildShareSummaryText(analysis)`: menyusun ringkasan teks bersih (tanpa em dash) siap kirim ke WhatsApp / Android Sharesheet.

---

## 5. Pipeline Gambar & Optimasi Memori (`ImageUtils`)

File: [ImageUtils.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ImageUtils.kt)

- **`MAX_DIMENSION_PX = 1920`**: Gambar tampilan & zoom layar penuh dijaga hingga 1920px setelah koreksi rotasi EXIF (`applyExifRotation`) dengan pembersihan bitmap perantara (`recycle()`).
- **`MAX_TRANSPORT_DIMENSION_PX = 1536`**: `compressForTransport()` menjaga resolusi hingga `1536px` (pas pada batas 2x2 tile `768px` Gemini Vision) sehingga logo tepi dan angka tag harga kecil tetap tajam saat dikirim ke Gemini.
- **FileProvider & Prune Cache**: `createCameraOutputFile()` menyimpan maksimal 5 file foto kamera terbaru di `cacheDir/camera/` dan membersihkan file lama otomatis.
- **Sample Gallery Sync**: `ensureSamplePhotosInGallery()` menyalin 2 foto contoh ke `Pictures/RakLens` melalui `MediaStore` (Android 10+).

---

## 6. Preferensi Diet & Detektor Alergen (`DietPreferences.kt`)

File: [DietPreferences.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/model/DietPreferences.kt) & [MainActivity.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/MainActivity.kt)

- Disimpan secara lokal di `SharedPreferences` (`raklens_prefs`): `daily_sugar_limit_g` (`50`, `35`, atau `25`) dan `avoided_allergens` (`MILK`, `NUTS`, `SOY`, `GLUTEN`, `EGG`, `CAFFEINE`, `ARTIFICIAL_SWEETENER`).
- `AllergenDetector.findMatches()` mencocokkan kata kunci alergen secara deterministik terhadap nama produk dan daftar komposisi bahan (`ingredientsText`), menampilkan badge peringatan merah di `RankedProductCard` serta banner khusus di `ProductDetailSheet`.

---

## 7. Autentikasi & App Check (`GoogleAuthHelper` & `AppCheckHelper`)

- **App Check** ([AppCheckHelper.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/appcheck/AppCheckHelper.kt)): Memasang `DebugAppCheckProviderFactory` pada build `DEBUG` (mendukung Intent extra `FIREBASE_APPCHECK_DEBUG_TOKEN`) dan `RecaptchaAppCheckProviderFactory` pada build `RELEASE`.
- **Google Auth** ([GoogleAuthHelper.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/auth/GoogleAuthHelper.kt)): Memakai AndroidX Credential Manager (`GetGoogleIdOption` auto sign-in & `GetSignInWithGoogleOption`), serta memetakan error SHA-1/`NoCredentialException` ke pesan Bahasa Indonesia. Dalam `RakLensApp.kt`, `REQUIRE_LOGIN_GATE = false` mengaktifkan Mode Tamu secara default.

---

## 8. Lapisan Cloud & Kontrak Firestore (`ShelfCloudRepository` & `firestore.rules`)

File terkait: [CloudModels.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/model/CloudModels.kt), [ShelfCloudRepository.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/data/ShelfCloudRepository.kt), [firestore.rules](file:///d:/myproject/RakLens/firestore.rules), [firestore.test.js](file:///d:/myproject/RakLens/firestore.test.js).

- **Named Database ID**: `ai-studio-android-a66c2486-8e8b-46b7-9f0b-c5376e3eb364` (dari `R.string.firestore_database_id`).

| Koleksi Firestore | Aturan Akses (`firestore.rules`) | Batasan Penting |
|---|---|---|
| `/product_catalog/{skuId}` | `list`, `get` publik (Guest-safe); semua write klien ditolak | Diisi khusus oleh Admin SDK (`scripts/seed-catalog.js`). |
| `/users/{uid}/scan_history/{scanId}` | Owner-only (`request.auth.uid == uid`) | `itemCount`, `fakePromoCount`, `highSugarCount`, `summaryItems.size` dibatasi **`1..20`**; `createdAt` immutable & `<= request.time`. |
| `/users/{uid}/favorites/{favoriteId}` | Owner-only (`request.auth.uid == uid`) | 14 field wajib + opsional `category` (`'FOOD_BEVERAGE'` \| `'NON_FOOD'`, immutable setelah create). |
| `/users/{uid}/nutrition_submissions/{subId}` | Owner-only `list`/`get`/`create`/`delete`; `update` ditolak | Allowlist ketat 14 field hasil OCR label gizi kemasan. |

---

## 9. State Management (`RakLensViewModel` & `CloudHistoryViewModel`)

- **`RakLensViewModel`** ([RakLensViewModel.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/RakLensViewModel.kt)):
  - Mem-pre-load `/product_catalog` di `init {}`.
  - Mengelola `ScanScreenState` (`Idle`, `Loading`, `Success`, `Error`) dan `RakLensUiState` (`selectedGoal`, `showOverlay`, `viewMode`, `activeFilter`, `selectedProductId`, `editingProduct`, `detailProductId`, `isScanningNutritionLabel`, `nutritionScanError`).
  - `saveProductEdit(...)` mendukung perubahan nama, harga, isi bersih, satuan, dan kategori; **melindungi** data ber-sumber `SCANNED_LABEL`/`OPEN_FOOD_FACTS` agar tidak tertimpa dan menskalakan gizi secara proporsional (`scaleNutritionProportionally`) bila ukuran bersih diubah.
  - `removeProduct(...)` menghapus item yang keliru deteksi dan merangking ulang sisa produk.
  - `scanNutritionLabelUri(...)` menjalankan OCR tabel gizi, mengupdate produk, menghitung ulang ranking, dan memicu callback simpan cloud.
- **`CloudHistoryViewModel`** ([CloudHistoryViewModel.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/CloudHistoryViewModel.kt)):
  - Mengamati `historyState` & `favoritesState`, mencegah duplikasi simpan riwayat via `buildScanSignature()`, serta mengelola operasi hapus & checklist belanja.

---

## 10. Desain Visual, Komponen UI & Katalog `testTag`

### Sistem Desain (*Swiss-Grid Precision*, Light & Dark Mode)
- **Color Tokens** ([Color.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/theme/Color.kt) & [Theme.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/theme/Theme.kt)): `RakLensThemeTokens.colors` menyediakan token WCAG AA lengkap untuk `LightRakLensColors` dan `DarkRakLensColors` (`surfaceCanvas`, `surfaceCard`, `surfaceMuted`, `surfaceSubtle`, `inkPrimary`, `inkSecondary`, `inkMuted`, `emeraldText`/`Bg`/`Accent`, `amberText`/`Bg`, `redText`/`Bg`, `cobaltText`/`Bg`).
- **Tipografi** ([Type.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/theme/Type.kt)): Static TTF weight files (400/500/600/700) untuk `Plus Jakarta Sans`, `Inter`, dan `JetBrains Mono` (`tnum`).

### Katalog `testTag` Lengkap
| Komponen | `testTag` |
|---|---|
| `AuthScreen` | `google_sign_in_button`, `continue_guest_button` |
| `TopControlBar` | `rescan_button`, `account_menu_button`, `theme_toggle_menu_item`, `diet_preferences_menu_item`, `sign_in_menu_item`, `sign_out_menu_item`, `goal_chip_<goal_lowercase>` |
| `RakLensApp` Navigation | `nav_tab_scan`, `nav_tab_history`, `nav_tab_favorites` |
| `CaptureHomeView` | `camera_scan_button`, `gallery_upload_button`, `sample_drinks_button`, `sample_snacks_button` |
| `StagedLoadingView` & `ScanErrorView` | `loading_stage_card`, `error_card`, `retry_button` |
| `SpatialShelfViewer` | `overlay_toggle_switch`, `zoom_shelf_button`, `fullscreen_zoom_dialog`, `close_fullscreen_zoom_button`, `bbox_<productId>` |
| `HeroVerdictCard` | `hero_verdict_card`, `non_food_notice_banner`, `save_history_button`, `share_verdict_button` |
| `ProductComparisonSection` | `view_mode_cards`, `view_mode_table`, `product_filter_bar`, `filter_chip_<filter>`, `product_card_<productId>`, `favorite_button_<productId>`, `edit_button_<productId>`, `detail_button_<productId>`, `table_detail_button_<productId>`, `comparison_table` |
| `ProductDetailSheet` | `product_detail_sheet`, `close_detail_button`, `nutrition_source_card`, `allergen_alert_card`, `nutrition_facts_table`, `ingredients_card`, `non_food_detail_notice`, `scan_nutrition_camera_button`, `scan_nutrition_gallery_button`, `detail_edit_button`, `detail_favorite_button` |
| `EditProductSheet` | `edit_name_input`, `edit_price_input`, `edit_net_input`, `edit_unit_<symbol>`, `edit_category_<cat>`, `save_edit_button`, `delete_product_button`, `confirm_delete_product_button` |
| `DietPreferencesSheet` | `diet_preferences_sheet`, `sugar_limit_<grams>`, `allergen_chip_<id>`, `save_diet_prefs_button` |
| `HistoryTabScreen` & `FavoritesTabScreen` | `history_guest_state`, `history_empty_state`, `history_list`, `history_card_<id>`, `delete_history_<id>`, `favorites_guest_state`, `favorites_empty_state`, `favorites_list`, `favorite_card_<id>`, `toggle_favorite_<id>`, `delete_favorite_<id>`, `clear_purchased_button`, `confirm_delete_button`, `cloud_retry_button` |
