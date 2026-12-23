# RakLens Dev Guide (Command Cheat Sheet)

Semua command dijalankan di **Windows PowerShell** dari root folder `D:\myproject\RakLens`.

---

## 1. Build & Deploy ke HP (Paling Sering Dipakai)

### Build + Install + Restart App di HP (Tercepat, arm64 offline)
```powershell
powershell -ExecutionPolicy Bypass -File scripts\fast_deploy.ps1
```

### Build + Jalankan 70 Unit/UI Test + Install ke HP
```powershell
powershell -ExecutionPolicy Bypass -File scripts\fast_deploy.ps1 -WithTests
```

### Build + Install Mode Online (Saat Habis Tambah Dependency Baru)
```powershell
powershell -ExecutionPolicy Bypass -File scripts\fast_deploy.ps1 -Online
```

### Deploy ke Device Tertentu (Jika Lebih Dari 1 HP/Emulator Aktif)
```powershell
powershell -ExecutionPolicy Bypass -File scripts\fast_deploy.ps1 -DeviceId <DEVICE_ID>
```

---

## 2. Live Log & Debugging (`logcat`)

### Pantau Log Aktivitas User, AI, ML & Crash Real-time
```powershell
powershell -ExecutionPolicy Bypass -File scripts\watch_logs.ps1 -Clear
```

### Cek Snapshot Log Terakhir (Tanpa Live Stream)
```powershell
adb logcat -d -s RakLensFlow:I RakLensViewModel:D ShelfScannerRepo:D OnDeviceShelfMl:D AndroidRuntime:E
```

### Cek Crash Fatal Saja
```powershell
adb logcat -d -s AndroidRuntime:E
```

### Bersihkan Buffer Logcat Sebelum Mulai Tes Baru
```powershell
adb logcat -c
```

---

## 3. Mirroring Layar HP (`scrcpy`)

### Mirroring HP ke Laptop (1 Device Aktif)
```powershell
scrcpy --max-size 1280 --stay-awake --no-audio
```

### Mirroring Device Spesifik (USB / Wi-Fi / Emulator)
```powershell
scrcpy -s O7DQSGZHJ7JFEQMF --max-size 1280 --stay-awake --no-audio
```

### Mirroring di Background (Terminal Tetap Bisa Dipakai)
```powershell
Start-Process scrcpy -ArgumentList "--max-size 1280 --stay-awake --no-audio"
```

---

## 4. Koneksi HP (USB & Wireless Wi-Fi)

> Syarat HP Xiaomi/HyperOS di **Opsi Pengembang**: aktifkan **USB Debugging**, **Install via USB**, dan **USB Debugging (Security Settings)**.

### Cek Semua HP & Emulator yang Terhubung
```powershell
adb devices -l
```

### Pairing Wireless Debugging Pertama Kali (Wi-Fi Sama)
```powershell
adb pair <IP:PORT_PAIRING> <KODE_6_DIGIT>
```

### Konek Wireless ADB Setelah Pairing
```powershell
adb connect <IP:PORT>
```

### Reset Koneksi Wireless Jika Nyangkut
```powershell
adb disconnect; adb connect <IP:PORT>
```

---

## 5. Build, Install & Restart Manual (Gradle + ADB)

### Build APK Debug Cepat (Offline, arm64-v8a)
```powershell
gradle :app:assembleDebug -PdevAbi=arm64-v8a --offline
```

### Build APK Debug Universal (Semua Arsitektur CPU)
```powershell
gradle :app:assembleDebug
```

### Build APK Release Minified (Cek Sebelum Rilis)
```powershell
gradle :app:assembleRelease
```

### Install Timpa APK ke Device
```powershell
adb -s <DEVICE_ID> install -r app\build\outputs\apk\debug\app-debug.apk
```

### Force-Stop & Buka Ulang Aplikasi RakLens
```powershell
adb -s <DEVICE_ID> shell am force-stop com.aistudio.raklens.xqvmkp; adb -s <DEVICE_ID> shell am start -n com.aistudio.raklens.xqvmkp/com.example.MainActivity
```

---

## 6. Automated Testing

### Jalankan Semua 70 Unit & Compose UI Test (Offline)
```powershell
gradle :app:testDebugUnitTest --offline
```

### Jalankan 1 File Test Spesifik (Misal `ShelfMathEngineTest`)
```powershell
gradle :app:testDebugUnitTest --tests "com.example.ShelfMathEngineTest" --offline
```

### Test + Build APK Bersama
```powershell
gradle :app:testDebugUnitTest :app:assembleDebug
```

### Test Firestore Security Rules (Lokal Emulator)
```powershell
npx -y firebase-tools@latest emulators:exec --only firestore "node --test firestore.test.js"
```

---

## 7. Emulator Android (`android` CLI)

### Lihat Daftar AVD Tersedia
```powershell
android emulator list
```

### Jalankan Emulator Utama (`Medium_Phone_API_37.0`)
```powershell
android emulator start Medium_Phone_API_37.0
```

### Matikan Emulator
```powershell
android emulator stop Medium_Phone_API_37.0
```

---

## 8. Firebase, Katalog Produk & ML Pipeline

### Deploy Security Rules Firestore
```powershell
npx -y firebase-tools@latest deploy --only firestore:rules
```

### Upload / Update Katalog Produk Indonesia ke Firestore
```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = "D:\path\ke\serviceAccountKey.json"; node scripts\seed-catalog.js
```

### Tarik Dataset Produk Indonesia dari Open Food Facts
```powershell
python ml_pipeline/fetch_openfoodfacts_indonesia.py --pages 5 --download-images --max-images 150
```

---

## 9. Maintenance, Git & Troubleshooting Cepat

### Hentikan Gradle Daemon (Jika RAM Penuh / Build Terasa Berat)
```powershell
gradle --stop
```

### Cek Status Perubahan Kode Git
```powershell
git status -s
```

### Cek SHA-1 `debug.keystore` (Untuk Google Sign-In di Firebase)
```powershell
keytool -list -v -keystore debug.keystore -storepass android -alias androiddebugkey
```

### Ambil Token Debug App Check dari HP (Jika Error `403 App Check`)
```powershell
adb logcat -d -s DebugAppCheckProvider:D AppCheckInit:V
```

### Cek Kuota & Rate Limit Gemini API
- AI Studio Rate Limit: https://aistudio.google.com/rate-limit
- Google Cloud Quotas: https://console.cloud.google.com/apis/api/generativelanguage.googleapis.com/quotas?project=gen-lang-client-0922483479
