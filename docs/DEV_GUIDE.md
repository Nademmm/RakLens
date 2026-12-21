# Panduan Development Praktis RakLens (DEV GUIDE)

Panduan ini ditulis khusus agar kamu bisa melakukan seluruh aktivitas development sehari-hari secara mandiri tanpa bingung: menghubungkan HP Android (kabel atau Wi-Fi tanpa kabel), mirror layar HP ke laptop, menjalankan emulator, mem-build dan meng-update APK setelah ubah kode, membaca error di Logcat, menjalankan unit/UI test, serta mengelola katalog produk Cloud Firestore.

---

## Daftar Isi

1. [Gambaran Cara Kerja Development Android Native](#1-gambaran-cara-kerja-development-android-native)
2. [Lokasi Tools di Laptop Kamu](#2-lokasi-tools-di-laptop-kamu)
3. [Cara Menghubungkan HP Fisik (USB & Wireless Tanpa Kabel)](#3-cara-menghubungkan-hp-fisik-usb--wireless-tanpa-kabel)
4. [Menampilkan Layar HP ke Laptop (`scrcpy`)](#4-menampilkan-layar-hp-ke-laptop-scrcpy)
5. [Menjalankan Emulator Android di Laptop](#5-menjalankan-emulator-android-di-laptop)
6. [Alur Ubah Kode -> Test -> Build -> Pasang ke HP](#6-alur-ubah-kode---test---build---pasang-ke-hp)
7. [Melihat Log & Troubleshooting Error (`adb logcat`)](#7-melihat-log--troubleshooting-error-adb-logcat)
8. [Menjalankan Unit Test, UI Test & Rules Test](#8-menjalankan-unit-test-ui-test--rules-test)
9. [Mengelola Katalog Produk Cloud & Kuota AI Gemini](#9-mengelola-katalog-produk-cloud--kuota-ai-gemini)
10. [Masalah Umum & Solusinya](#10-masalah-umum--solusinya)

---

## 1. Gambaran Cara Kerja Development Android Native

**Pertanyaan paling sering: "Kalau saya ubah kode Kotlin, apakah tampilan di HP langsung berubah otomatis?"**

**Tidak langsung otomatis** (berbeda dengan website yang punya browser refresh). Karena RakLens adalah aplikasi Android native (`.apk`), alurnya selalu:
1. Edit file kode (`.kt`, `.xml`, atau `build.gradle.kts`).
2. **Build ulang** menjadi file APK baru lewat Gradle (`gradle :app:assembleDebug`).
3. **Install timpa (`-r`)** APK baru itu ke HP atau emulator lewat ADB (`adb install -r ...`).
4. Tidak perlu `git push` ke GitHub untuk tes di HP! `git push` hanya untuk menyimpan versi ke GitHub dan memicu build otomatis di GitHub Actions.

---

## 2. Lokasi Tools di Laptop Kamu

Seluruh perintah di panduan ini menggunakan **Windows PowerShell** dari folder proyek `D:\myproject\RakLens`.

| Tool | Lokasi Lengkap di Laptop | Fungsi |
|---|---|---|
| **JDK 25 (Android Studio JBR)** | `D:\AndroidStudio\jbr` | Menjalankan compiler Kotlin/Gradle (`$env:JAVA_HOME`) |
| **Gradle 9.3.1** | `D:\Android\gradle-9.3.1\bin\gradle.bat` | Build APK & menjalankan automated tests |
| **ADB (`adb.exe`)** | `D:\Android\Sdk\platform-tools\adb.exe` | Menghubungkan laptop dengan HP/Emulator, install APK, baca logcat |
| **Android CLI** | `C:\Users\nadem\AppData\AndroidCLI\android.exe` | Manajemen SDK & Emulator |
| **scrcpy 5.0.1** | `C:\Users\nadem\AppData\Local\Microsoft\WinGet\Packages\Genymobile.scrcpy_Microsoft.Winget.Source_8wekyb3d8bbwe\scrcpy-win64-v5.0.1\scrcpy.exe` | Mirroring layar HP ke laptop via USB atau Wi-Fi |

### Tips Biar Perintah Pendek (Opsional, Sekali per Sesi Terminal)
Jika terminal kamu belum mengenali `adb` atau `scrcpy` secara langsung, simpan ke variabel PowerShell di awal sesi:

```powershell
$env:JAVA_HOME = "D:\AndroidStudio\jbr"
$gradle = "D:\Android\gradle-9.3.1\bin\gradle.bat"
$adb    = "D:\Android\Sdk\platform-tools\adb.exe"
$scrcpy = "C:\Users\nadem\AppData\Local\Microsoft\WinGet\Packages\Genymobile.scrcpy_Microsoft.Winget.Source_8wekyb3d8bbwe\scrcpy-win64-v5.0.1\scrcpy.exe"
```

---

## 3. Cara Menghubungkan HP Fisik (USB & Wireless Tanpa Kabel)

### Persiapan Sekali Saja di HP Xiaomi / Android
1. Buka **Setelan (Settings)** -> **Tentang Ponsel (About Phone)**.
2. Ketuk **Versi OS / Build Number** sebanyak 7 kali sampai muncul tulisan *"Anda sekarang adalah pengembang"*.
3. Masuk ke **Setelan Tambahan** -> **Opsi Pengembang (Developer Options)**:
   - Aktifkan **Debugging USB (USB Debugging)**.
   - *(Penting untuk HP Xiaomi / HyperOS)*: Aktifkan juga **Instal via USB (Install via USB)** dan **Debugging USB (Setelan Keamanan / Security Settings)** agar perintah `adb install` maupun input UI tidak diblokir.

### Opsi A: Hubungkan Pakai Kabel USB
1. Colok kabel USB data dari HP ke laptop.
2. Pilih mode USB **Transfer File (MTP)** jika muncul popup di HP, lalu tekan **Izinkan / Allow** pada popup *Izinkan debugging USB?*.
3. Cek di PowerShell:
   ```powershell
   & "D:\Android\Sdk\platform-tools\adb.exe" devices -l
   ```
   Pastikan muncul status **`device`** (bukan `unauthorized` atau `offline`), misalnya:
   `O7DQSGZHJ7JFEQMF       device product:rodin_global model:2412DPC0AG ...`

### Opsi B: Hubungkan Tanpa Kabel (Wireless Debugging / Wi-Fi)
Syarat: **HP dan Laptop harus tersambung ke jaringan Wi-Fi yang sama.**

1. Di HP, buka **Opsi Pengembang** -> nyalakan **Proses Debug Nirkabel (Wireless Debugging)** -> ketuk tulisannya untuk masuk ke halaman detailnya.
2. **Jika baru pertama kali di laptop ini (Pairing):**
   - Di HP, ketuk **Pasangkan perangkat dengan kode penyandingan (Pair device with pairing code)**.
   - Catat **IP:Port Pairing** (misal `192.168.100.19:37123`) dan **Kode 6 digit** (misal `482910`).
   - Jalankan di laptop:
     ```powershell
     & "D:\Android\Sdk\platform-tools\adb.exe" pair 192.168.100.19:37123 482910
     ```
3. **Menyambungkan ADB (setelah pairing, atau tiap kali menyalakan Wireless Debugging lagi):**
   - Lihat **Alamat IP & Port utama** di halaman *Proses Debug Nirkabel* HP kamu (bukan port pairing, misalnya `192.168.100.19:40563`).
   - Jalankan di laptop:
     ```powershell
     & "D:\Android\Sdk\platform-tools\adb.exe" connect 192.168.100.19:40563
     & "D:\Android\Sdk\platform-tools\adb.exe" devices -l
     ```
   - Jika suatu saat koneksi nyangkut, putus dulu dengan `adb disconnect` lalu `adb connect <IP:PORT>` ulang.

---

## 4. Menampilkan Layar HP ke Laptop (`scrcpy`)

Setelah HP muncul di `adb devices -l`, kamu bisa melihat dan mengontrol layar HP langsung dari laptop:

- **Jika hanya 1 HP yang terhubung:**
  ```powershell
  & $scrcpy --max-size 1280 --stay-awake --no-audio
  ```
- **Jika Emulator DAN HP sama-sama aktif, wajib tentukan `-s <SERIAL_ATAU_IP>`:**
  ```powershell
  # Contoh lewat USB serial
  & $scrcpy -s O7DQSGZHJ7JFEQMF --max-size 1280 --stay-awake --no-audio

  # Contoh lewat Wireless Debugging
  & $scrcpy -s 192.168.100.19:40563 --max-size 1280 --stay-awake --no-audio
  ```

> **Catatan Xiaomi HyperOS**: Jika layar `scrcpy` terlihat tapi tidak bisa diklik dengan mouse dari laptop, pastikan opsi **Debugging USB (Setelan Keamanan)** di Opsi Pengembang HP sudah diaktifkan dan HP sudah di-reboot satu kali.

---

## 5. Menjalankan Emulator Android di Laptop

Jika HP fisik sedang tidak tersedia, gunakan emulator Android SDK di laptop:

```powershell
# 1. Lihat daftar AVD (Virtual Device) yang ada
& "D:\Android\Sdk\emulator\emulator.exe" -list-avds

# 2. Jalankan salah satu AVD di background (ganti <NAMA_AVD> dengan hasil perintah #1)
Start-Process "D:\Android\Sdk\emulator\emulator.exe" -ArgumentList "-avd <NAMA_AVD>"

# 3. Pastikan emulator sudah berstatus 'device'
& "D:\Android\Sdk\platform-tools\adb.exe" devices -l
```

---

## 6. Alur Ubah Kode -> Test -> Build -> Pasang ke HP

Setiap kali kamu selesai mengubah kode di folder `app/src/`, jalankan urutan ini dari `D:\myproject\RakLens`:

### Langkah 1: Build APK Debug (dan langsung jalankan semua test)
```powershell
$env:JAVA_HOME = "D:\AndroidStudio\jbr"
& "D:\Android\gradle-9.3.1\bin\gradle.bat" :app:testDebugUnitTest :app:assembleDebug --no-daemon --stacktrace
```
- Jika hanya ingin build APK cepat tanpa menjalankan test: ganti menjadi `:app:assembleDebug`.
- Hasil APK tersimpan di: `D:\myproject\RakLens\app\build\outputs\apk\debug\app-debug.apk`.

### Langkah 2: Install APK ke HP atau Emulator
Lihat dulu ID perangkat di `adb devices -l` (misal `O7DQSGZHJ7JFEQMF`, `192.168.100.19:40563`, atau `emulator-5554`):

```powershell
$adb = "D:\Android\Sdk\platform-tools\adb.exe"
$device = "O7DQSGZHJ7JFEQMF"   # ganti sesuai ID device/IP kamu

# Install menimpa versi lama (-r)
& $adb -s $device install -r "d:\myproject\RakLens\app\build\outputs\apk\debug\app-debug.apk"

# Buka ulang aplikasinya
& $adb -s $device shell am force-stop com.aistudio.raklens.xqvmkp
& $adb -s $device shell am start -n com.aistudio.raklens.xqvmkp/com.example.MainActivity
```

> **Penting**: Application ID aplikasi ini adalah **`com.aistudio.raklens.xqvmkp`**, sedangkan class Activity utamanya bernama **`com.example.MainActivity`**. Jadi perintah peluncurannya selalu `com.aistudio.raklens.xqvmkp/com.example.MainActivity`.

---

## 7. Melihat Log & Troubleshooting Error (`adb logcat`)

Saat testing aplikasi di HP/Emulator dan terjadi kendala (misalnya scan lama, error jaringan, Open Food Facts 503, atau App Check), gunakan `adb logcat` untuk melihat apa yang sebenarnya terjadi di balik layar:

```powershell
$adb = "D:\Android\Sdk\platform-tools\adb.exe"
$device = "O7DQSGZHJ7JFEQMF"

# Hapus log lama biar bersih sebelum tes
& $adb -s $device logcat -c

# (Lakukan aksi di HP sekarang, misal tekan tombol Scan)

# Lihat log khusus RakLens
& $adb -s $device logcat -d -s RakLensViewModel:V ShelfScannerRepo:V OpenFoodFactsClient:V ProductCatalogRepo:V AppCheckInit:V FirestoreError:E AndroidRuntime:E
```

### Arti Tag Log Utama di RakLens
- `ShelfScannerRepo`: menampilkan model AI mana yang menjawab (`Tier #0` = `gemini-4-hydrogen`, `Tier #1` = `gemini-3.5-flash-lite`), durasi ms, panjang JSON, dan jumlah item setelah deduplikasi.
- `RakLensViewModel`: total durasi analisis selesai (`Shelf analysis completed in Xms`) serta error ramah pengguna.
- `OpenFoodFactsClient`: hasil lookup ke `id.openfoodfacts.org` (atau peringatan jika HTTP 503/timeout).
- `ProductCatalogRepo`: status loading katalog dari Cloud Firestore `/product_catalog`.
- `AppCheckInit`: status inisialisasi Firebase App Check Debug / reCAPTCHA dan token debug.
- `AndroidRuntime`: crash aplikasi (jika ada `FATAL EXCEPTION`).

---

## 8. Menjalankan Unit Test, UI Test & Rules Test

### A. Android Unit Test & Robolectric Compose UI Test (53 Tests)
```powershell
$env:JAVA_HOME = "D:\AndroidStudio\jbr"
& "D:\Android\gradle-9.3.1\bin\gradle.bat" :app:testDebugUnitTest --no-daemon --stacktrace
```
Ringkasan isi test:
- [ShelfMathEngineTest.kt](file:///d:/myproject/RakLens/app/src/test/java/com/example/ShelfMathEngineTest.kt): Format Rupiah, ranking 4 Goal, `pcs` per 1 buah, mixed units, safety angka non-finite, teks Bagikan.
- [ShelfAccuracyPipelineTest.kt](file:///d:/myproject/RakLens/app/src/test/java/com/example/ShelfAccuracyPipelineTest.kt): Deduplikasi *facing*, anti-halusinasi, rekonsiliasi harga OCR, kalibrasi BPOM/Cloud, pengaman Non-Makanan, detektor alergen.
- [ShelfScannerRepositoryParseTest.kt](file:///d:/myproject/RakLens/app/src/test/java/com/example/ShelfScannerRepositoryParseTest.kt): Sanitasi JSON Gemini, recovery JSON terpotong, cache fingerprint bitmap, klasifikasi error transien.
- [OpenFoodFactsClientTest.kt](file:///d:/myproject/RakLens/app/src/test/java/com/example/OpenFoodFactsClientTest.kt): Parsing Open Food Facts, validasi merek, penanganan HTTP 503 / kosong tanpa crash.
- [RakLensUiVerificationTest.kt](file:///d:/myproject/RakLens/app/src/test/java/com/example/RakLensUiVerificationTest.kt): Uji interaksi Compose pada mode Terang & Gelap (TopBar, CaptureHome, SpatialViewer + Zoom, Filter, Bagikan, EditSheet, ProductDetailSheet, History, Favorites, Guest Mode).

Laporan HTML lengkap hasil test ada di: `app/build/reports/tests/testDebugUnitTest/index.html`.

### B. Firestore Security Rules Test
Untuk menguji file [firestore.rules](file:///d:/myproject/RakLens/firestore.rules) secara lokal (butuh Node.js + Firebase CLI):
```powershell
# Cek sintaks file test dulu
node --check firestore.test.js

# Jalankan bersama Firebase Firestore Emulator
npx -y firebase-tools@latest emulators:exec --only firestore "node --test firestore.test.js"
```

---

## 9. Mengelola Katalog Produk Cloud & Kuota AI Gemini

### A. Menambah / Mengupdate Produk ke Cloud Firestore (`/product_catalog`)
Aplikasi ini memakai **named database** Firestore: `ai-studio-android-a66c2486-8e8b-46b7-9f0b-c5376e3eb364`.
Kamu bisa memperbarui daftar produk dan nilai gizi resmi BPOM **tanpa merilis APK baru**:
1. Tambahkan atau edit entri SKU di file [catalog/indonesia_catalog.json](file:///d:/myproject/RakLens/catalog/indonesia_catalog.json).
2. Pastikan security rules terbaru sudah di-deploy ke Firebase:
   ```powershell
   npx -y firebase-tools@latest deploy --only firestore:rules
   ```
3. Jalankan script Admin Seeder (membutuhkan file Service Account JSON dari Firebase Console -> Project Settings -> Service Accounts):
   ```powershell
   # Pastikan npm install firebase-admin sudah pernah dijalankan
   $env:GOOGLE_APPLICATION_CREDENTIALS = "D:\path\ke\serviceAccountKey.json"
   node scripts/seed-catalog.js
   ```

### B. Memantau Kuota & Limit Gemini API
Project Firebase aktif: **`gen-lang-client-0922483479`**.
- **Cek sisa kuota & rate limit Free Tier (RPM / TPM / RPD):** https://aistudio.google.com/rate-limit
- **Cek grafik request & error 429/503 di Google Cloud:** https://console.cloud.google.com/apis/api/generativelanguage.googleapis.com/quotas?project=gen-lang-client-0922483479
- **Catatan reset harian:** Kuota Free Tier (`gemini-4-hydrogen` saat ini dibatasi 20 request/hari oleh Google) otomatis reset setiap **tengah malam Pacific Time (sekitar jam 15:00 WIB)**.

---

## 10. Masalah Umum & Solusinya

| Gejala / Error | Penyebab | Solusi |
|---|---|---|
| `adb install` gagal dengan `INSTALL_FAILED_USER_RESTRICTED` di Xiaomi | Proteksi HyperOS / MIUI | Aktifkan *Install via USB* dan *USB Debugging (Security Settings)* di Developer Options HP. |
| `adb: error: more than one device/emulator` | HP fisik dan Emulator aktif bersamaan | Selalu tambahkan flag `-s <DEVICE_ID>`, contoh: `adb -s O7DQSGZHJ7JFEQMF ...`. |
| Error `403 App Check token invalid` saat scan AI | Token debug App Check perangkat belum didaftarkan di Firebase | Cari baris `DebugAppCheckProvider` di `adb logcat`, salin token UUID-nya, lalu daftarkan di **Firebase Console -> App Check -> Apps -> Manage debug tokens**. |
| Google Sign-In gagal (`DEVELOPER_ERROR` / 10) | SHA-1 `debug.keystore` belum terdaftar di Firebase | Jalankan `keytool -list -v -keystore debug.keystore -storepass android -alias androiddebugkey`, lalu tambahkan SHA-1 ke Firebase Project Settings dan unduh ulang `app/google-services.json`. |
| Gradle error `JAVA_HOME is not set` / versi Java salah | PowerShell memakai JDK bawaan yang tidak cocok | Jalankan `$env:JAVA_HOME = "D:\AndroidStudio\jbr"` sebelum memanggil `gradle.bat`. |
| Kamera di HP Xiaomi menutup tanpa memicu analisis | OEM HyperOS kadang me-return file tapi drop `ActivityResult` | Sudah ditangani di [RakLensApp.kt](file:///d:/myproject/RakLens/app/src/main/java/com/example/ui/RakLensApp.kt) lewat fallback `ON_RESUME` 350ms + `ClipData`. Jangan hapus mekanisme `awaitingCameraReturn` tersebut. |
| File `google-services.json` hilang setelah clone baru | File masuk `.gitignore` demi keamanan kredensial | Unduh `google-services.json` dari Firebase Console project `gen-lang-client-0922483479` dan simpan di `app/google-services.json`. |
