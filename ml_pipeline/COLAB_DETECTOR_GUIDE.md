# Panduan Latih `shelf_detector_custom.tflite` (Google Colab GPU T4 Gratis)

Saat ini `OnDeviceShelfDetector.kt` memakai fallback **ML Kit Tiled Multi-Object Detector + OCR** karena file `app/src/main/assets/shelf_detector_custom.tflite` belum ada.
Begitu file `.tflite` ini ditaruh di folder `app/src/main/assets/`, aplikasi **otomatis** mengaktifkannya tanpa perlu ubah kode Kotlin.

## 1. Sumber Dataset Legal (Komersial-Aman)
- **`projectcctvgudang/indonesia-grocery`** di Roboflow Universe (CC BY 4.0, ~2.519 gambar produk ritel Indonesia)
- **`Supermarket Shelves`** di Roboflow Universe (CC BY 4.0, foto rak padat multi-baris)
- **Generator Rak Sintetis RakLens** (`ml_pipeline/generate_synthetic_shelf_dataset.py`, ODbL) yang sudah menghasilkan folder `ml_pipeline/output/synthetic_shelf_voc/`

Hindari dataset Non-Komersial (SKU-110K, RPC, Products-10K) dan Ultralytics YOLO (AGPL-3.0).

## 2. Jalankan di Google Colab (T4 GPU Gratis)
1. Buka Google Colab -> **Runtime** -> **Change runtime type** -> **T4 GPU**.
2. Upload:
   - `ml_pipeline/train_shelf_detector_colab.py`
   - ZIP dataset Pascal VOC dengan struktur:
     ```
     dataset/
       train/
         Annotations/*.xml
         JPEGImages/*.jpg
       val/
         Annotations/*.xml
         JPEGImages/*.jpg
     ```
3. Jalankan cell berikut di Colab:
   ```python
   !pip install -q mediapipe-model-maker
   !unzip -q dataset.zip -d ./dataset
   !python train_shelf_detector_colab.py \
       --data-dir ./dataset \
       --normalize-single-class \
       --arch lite0 \
       --epochs 35 \
       --batch-size 8
   ```
4. Download hasil `./exported_shelf_detector/shelf_detector_custom.tflite`.

## 3. Pasang ke RakLens & Build
1. Salin `shelf_detector_custom.tflite` ke:
   `app/src/main/assets/shelf_detector_custom.tflite`
2. Build & deploy ke HP:
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\fast_deploy.ps1
   ```
3. Buka **Settings -> ML Diagnostics & Quota Saver** di HP untuk memastikan status detektor berubah menjadi **`mediapipe_efficientdet_custom`**.
