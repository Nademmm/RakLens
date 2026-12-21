# Product Requirements Document (PRD): RakLens

**Versi Dokumen:** 2.0 (Status Implementasi Aktif + Persiapan Rilis)  
**Platform:** Android Native (Kotlin + Jetpack Compose, `minSdk 24`, `targetSdk 36`)  
**Bahasa Utama UI:** Bahasa Indonesia  

---

## 1. Ringkasan Eksekutif & Masalah yang Diselesaikan

Pembeli di minimarket Indonesia (seperti Indomaret, Alfamart, dan ritel modern sejenis) sering menghadapi tiga masalah nyata tepat di depan rak:
1. **Ilusi harga kemasan:** Kemasan berbeda ukuran (`250ml` vs `1000ml`, `68g` vs `120g`, `10 pcs` vs `20 pcs`) sulit dibandingkan cepat di kepala, dan label "DISKON / PROMO HEMAT" sering justru lebih mahal per satuan bersih daripada produk sebelahnya (**promo jebakan**).
2. **Label gizi membingungkan:** Nilai gizi di belakang kemasan sering ditulis *per 1 sajian* (misalnya 12g gula per 250ml) pada botol/kotak berisi 4 sajian (total 48g gula per kemasan utuh).
3. **Keterbatasan aplikasi pembanding biasa:** Barcode scanner tunggal memaksa pengguna memindai satu per satu dan tidak memberi gambaran menyeluruh dari satu rak penuh.

**Solusi RakLens:** Hanya dengan **1 foto rak**, RakLens mengenali seluruh produk unik di rak (baik makanan/minuman maupun produk rumah tangga/non-makanan), mencocokkan harga rak dengan takaran bersih, memverifikasi data gizi resmi BPOM / Open Food Facts / foto label belakang kemasan, lalu memberi **1 rekomendasi #1 paling jelas** sesuai tujuan belanja pengguna.

---

## 2. Target Pengguna (Persona)

| Persona | Kebiasaan Belanja | Kebutuhan Utama di RakLens |
|---|---|---|
| **Pemburu Hemat (Ibu Rumah Tangga / Mahasiswa)** | Membandingkan isi ulang deterjen, susu keluarga, camilan, atau popok bayi | Langsung tahu harga termurah `per 100ml`, `per 100g`, atau `per 1 pcs`, serta mendeteksi promo jebakan. |
| **Pembeli Sadar Gula & Diet** | Membatasi gula harian (Kemenkes 50g atau ketat WHO 25g), menghindari kafein atau alergen | Melihat gula total 1 kemasan utuh, % batas harian, komposisi bahan, serta peringatan alergen otomatis. |
| **Pencari Protein / Fitness** | Mencari susu/makanan tinggi protein dengan harga paling efisien | Peringkat berdasarkan gram protein per Rp 10.000 (`TINGGI_PROTEIN`) dan total protein per kemasan. |

---

## 3. Prinsip Produk (Non-Negotiable Rules)

1. **Kejujuran Data (Zero Fabrication):**
   - Angka gizi resmi hanya dilabeli terverifikasi jika benar-benar berasal dari **Katalog Resmi BPOM** (`CLOUD_CATALOG`), **Open Food Facts** (`OPEN_FOOD_FACTS`), atau **Foto Tabel Gizi Asli** (`SCANNED_LABEL`). Jika masih tebakan AI, wajib dilabeli `Estimasi gizi`.
   - Makronutrisi tambahan (lemak, lemak jenuh, karbohidrat, serat, natrium) dan daftar **Komposisi** hanya ditampilkan bila datanya benar-benar tersedia.
   - Harga yang tidak terbaca dari label rak wajib ditandai `Estimasi harga pasar` dan bisa dikoreksi pengguna kapan saja.
2. **Pemisahan Tegas Makanan vs Non-Makanan:**
   - Sampo, sabun, deterjen, pembersih lantai, tisu, popok, skincare, dll. diklasifikasikan sebagai `NON_FOOD`: nilai gizinya **tidak berlaku** (nol) dan tidak pernah dimenangkan pada tujuan *Rendah Gula* atau *Tinggi Protein* selama masih ada produk konsumsi di rak.
3. **Dapat Dipakai Tanpa Hambatan Akun:**
   - Seluruh alur inti scan rak, edit, detail gizi, zoom, filter, bagikan, dan preferensi diet berjalan penuh di **Mode Tamu** tanpa dipaksa login terlebih dahulu.

---

## 4. Daftar Kebutuhan Fungsional (Functional Requirements)

| ID | Fitur | Deskripsi & Kriteria Diterima | Status |
|---|---|---|---|
| **FR-01** | **Akses Fleksibel (Mode Tamu & Login Google)** | Pengguna langsung masuk ke layar `Scan Rak` tanpa gate login wajib. Menu akun menyediakan *Masuk dengan Google* (Credential Manager) secara opsional, serta *Keluar Akun* saat sudah login. | **Selesai** |
| **FR-02** | **Input Foto Multi-Sumber** | Mendukung: (a) Kamera langsung via `FileProvider` (aman terhadap bug OEM HyperOS/MIUI), (b) Galeri via Android Photo Picker tanpa izin penyimpanan eksternal, dan (c) 2 foto contoh (*Rak Minuman* & *Rak Snack*) yang tersinkronisasi ke `Pictures/RakLens` (Android 10+). | **Selesai** |
| **FR-03** | **Pemindaian Menyeluruh & Anti-Duplikat** | AI mengekstrak 1-35 produk unik baris-demi-baris dari seluruh rak (atas ke bawah, tepi kiri/kanan), melakukan *rescue sweep* otomatis jika hasil terlalu sedikit, menggabungkan kemasan identik (*facing*) menjadi 1 kartu (`Nx di rak`) tanpa menyatukan beda varian/ukuran, menyaring item buram total (`skipped_obscured_count`), dan mengoreksi kesalahan nol harga OCR memakai `price_evidence`. | **Selesai** |
| **FR-04** | **Penanganan Produk Non-Makanan** | Produk non-konsumsi otomatis diberi badge `Non-Makanan`, komposisi gizi dinolkan, tidak ditandai `GULA TINGGI`, dan dianalisis murni berdasarkan harga per unit & promo jebakan. | **Selesai** |
| **FR-05** | **3-Tier Data Gizi Faktual & Detail Sheet** | Setiap kartu/tabel punya tombol **Lihat Detail Gizi & Komposisi** yang membuka modal dengan: badge sumber data, tabel nilai gizi 2 kolom (`Per 100ml/g` atau `Per 1 pcs` vs `Per Kemasan`), bar % batas gula harian, daftar **Komposisi (Bahan)**, barcode EAN, dan tombol **Foto Tabel Gizi Kemasan** (kamera/galeri OCR `temperature = 0.0f`). | **Selesai** |
| **FR-06** | **Mesin Ranking 4 Tujuan Belanja & Satuan `pcs`** | Pengguna dapat mengganti 4 tujuan (*Paling Hemat*, *Rendah Gula*, *Tinggi Protein*, *Pilihan Cerdas*) secara instan di lokal. Satuan `pcs` dihitung per **1 pcs** (bukan per 100 pcs), dan perbandingan harga/gula dilakukan terpisah per kelompok satuan (`ml`, `g`, `pcs`) bila foto berisi satuan campuran. | **Selesai** |
| **FR-07** | **Peta Spasial + Fullscreen Pinch-to-Zoom** | Bounding box berkode warna (Hijau #1, Kuning kurang hemat, Merah jebakan/gula tinggi) interaktif mengetuk kartu, sakelar Overlay on/off, dan dialog layar penuh cubit-untuk-zoom `1.0x - 4.0x` dengan reset zoom. | **Selesai** |
| **FR-08** | **Filter Cepat, Mode Tabel, Koreksi & Hapus Item** | Chip filter cepat (`Semua`, `Promo Jebakan`, `Rendah Gula`, `Gizi Terverifikasi`), switcher Kartu/Tabel, serta sheet Edit Lengkap (ubah nama, harga, isi bersih, satuan, kategori, atau hapus item dari hasil scan) sambil melindungi data terverifikasi dari foto label gizi. | **Selesai** |
| **FR-09** | **Bagikan Hasil Scan** | Tombol **Bagikan** pada Hero Verdict mengirim ringkasan rekomendasi #1, harga satuan, keunggulan hemat, dan peringatan rak via Android Sharesheet. | **Selesai** |
| **FR-10** | **Preferensi Gizi, Alergen Personal & Tema** | Pengaturan batas gula harian pribadi (`50g`, `35g`, `25g`) dan daftar alergen dihindari (7 kategori) dengan penanda otomatis di kartu + modal Detail Gizi. Dukungan penuh Mode Terang & Gelap (WCAG AA) tersimpan di `SharedPreferences`. | **Selesai** |
| **FR-11** | **Sinkronisasi Cloud (Riwayat, Favorit & Kontribusi Label)** | Jika login Google: simpan hingga 20 produk ke `scan_history` (dengan deduplikasi), kelola `favorites` sebagai checklist belanja dengan sisa estimasi biaya, dan simpan hasil foto label gizi terverifikasi ke `nutrition_submissions`. | **Selesai** |
| **FR-12** | **Mode Offline Lokal (Room DB), ML Kit Barcode/OCR, CameraX, GGL, Diary & Privasi** | Riwayat, Favorit (Budget & Kuantitas), Antrean Offline, Diary Gula Harian, dan Pelacak Harga per Toko tersimpan lokal (Room DB) saat Mode Tamu; kamera in-app CameraX dengan garis panduan rak & cek cahaya; ML Kit Barcode Scanner (0 kuota) + ML Kit OCR; Skor GGL A-D; Bandingkan 2 Produk; Kartu Bagikan Gambar; Onboarding + App Shortcut; serta Kebijakan Privasi & Hapus Akun/Data. | **Selesai** |

---

## 5. Kebutuhan Non-Fungsional (Non-Functional Requirements)

1. **Keamanan & Privasi:**
   - Zero API key Gemini tertanam di kode APK; autentikasi akses AI melalui **Firebase AI Logic** + **Firebase App Check**.
   - Seluruh akses user di Cloud Firestore diisolasi berdasarkan `request.auth.uid == userId` dengan allowlist field ketat pada `firestore.rules`.
2. **Keandalan & Latensi AI:**
   - Caching fingerprint foto lokal (LRU 12 scan) menghindari pemborosan kuota harian saat memindai ulang foto identik.
   - Failover otomatis ke `gemini-3.5-flash-lite` (`ThinkingLevel.MEDIUM`) bila model utama (`gemini-4-hydrogen`, batas 30s) melebihi batas tunggu, kena quota `429`, atau error server `503`/`504` setelah 1x retry overload, disertai *Low-Recall Rescue Sweep*, recovery JSON terpotong, dan isolasi error jaringan Open Food Facts (`supervisorScope`).
3. **Aksesibilitas & Ergonomi:**
   - Target sentuh minimum **44dp - 48dp** untuk semua tombol interaktif.
   - Kontras teks memenuhi **WCAG AA** (`>= 4.5:1` teks normal, `>= 3:1` teks besar) di Mode Terang dan Mode Gelap.
   - Angka harga, netto, dan nutrisi menggunakan font monospace tabular (`tnum`) agar sejajar saat dibandingkan.
4. **Lokalisasi:**
   - Bahasa Indonesia alami dengan sapaan konsisten `"kamu"`, format mata uang `Rp X.XXX` (titik ribuan, koma desimal), tanpa tanda baca em dash (`U+2014`).

---

## 6. Rencana & Checklist Menuju Rilis Publik (Play Store)

Sebelum rilis produksi di Google Play Store, beberapa item infrastruktur (Paket 3) yang perlu diselesaikan:
- [ ] Deploy [firestore.rules](file:///d:/myproject/RakLens/firestore.rules) ke project Firebase dan jalankan [scripts/seed-catalog.js](file:///d:/myproject/RakLens/scripts/seed-catalog.js) untuk mengisi `/product_catalog` di cloud.
- [ ] Aktifkan **Play Integrity API** pada Firebase App Check untuk varian `release` di [AppCheckHelper.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/appcheck/AppCheckHelper.kt).
- [x] Aktifkan `isMinifyEnabled = true` dan `isShrinkResources = true` (R8 obfuscation & shrinking) di [app/build.gradle.kts](file:///d:/myproject/RakLens/app/build.gradle.kts) beserta aturan [proguard-rules.pro](file:///d:/myproject/RakLens/app/proguard-rules.pro).
- [x] Sediakan layar **Kebijakan Privasi** dan tombol **Hapus Akun & Data** sesuai persyaratan Google Play Data Safety.
