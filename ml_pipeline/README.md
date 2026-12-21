# RakLens ML-First Data & Training Pipeline (100% Gratis, Lisensi Legal)

Folder ini berisi skrip siap pakai untuk mengisi katalog produk Indonesia, membuat indeks sidik jari visual awal (Fase 1), dan melatih model detektor kemasan 1 kelas `product` di Google Colab / Kaggle GPU gratis (Fase 2).

## Kepatuhan Lisensi & Data
- **Open Food Facts**: Data nutrisi di bawah lisensi **ODbL**, foto kemasan di bawah **CC-BY-SA** (wajib cantumkan atribusi `world.openfoodfacts.org`, sudah tercantum di aplikasi).
- **MediaPipe & LiteRT**: Lisensi **Apache 2.0**, aman untuk aplikasi komersial tertutup.
- **Hindari**: Jangan memakai SKU-110K (non-komersial), Ultralytics YOLO (AGPL-3.0), atau scraping marketplace/BPOM.

---

## Langkah 1: Ambil Data Produk Indonesia dari Open Food Facts (Tanpa Pip)

Jalankan dari root proyek:

```bash
python ml_pipeline/fetch_openfoodfacts_indonesia.py --pages 5 --download-images --max-images 150
```

Hasilnya tersimpan di:
- `ml_pipeline/output/off_indonesia_catalog.json` (data nutrisi lengkap per 100g/100ml + barcode)
- `ml_pipeline/output/off_images/` (foto depan kemasan produk populer Indonesia)

---

## Langkah 2: Buat Indeks Sidik Jari Visual Awal (MediaPipe MobileNetV3)

Model yang dipakai adalah `app/src/main/assets/mobilenet_v3_small.tflite` (model yang sama persis dengan yang berjalan di Android!).

```bash
pip install mediapipe pillow
python ml_pipeline/generate_visual_seed_index.py
```

Hasil `ml_pipeline/output/visual_seed_index.json` berisi vektor Float32 (Base64) siap diunggah ke Firestore `/visual_embeddings` agar user baru langsung mendapat indeks visual awal.

---

## Langkah 3: Latih Detektor Kemasan Custom 1 Kelas (Google Colab GPU Gratis)

Saat ini aplikasi sudah aktif memakai **ML Kit Tiled Multi-Object Detector + OCR** tanpa perlu menunggu training. Jika kamu sudah mengumpulkan 300 sampai 500 foto rak minimarket milik sendiri:

1. Beri label kotak dengan 1 nama kelas saja (`product`) menggunakan **Label Studio** atau **CVAT** (open source, gratis), lalu ekspor ke format **Pascal VOC** (`train/` dan `val/`).
2. Unggah dataset dan `ml_pipeline/train_shelf_detector_colab.py` ke Google Colab (GPU T4 gratis) atau Kaggle Notebook.
3. Jalankan:
   ```bash
   pip install -q mediapipe-model-maker
   python train_shelf_detector_colab.py --data-dir ./dataset --arch lite0 --epochs 35
   ```
4. Salin file hasil `exported_shelf_detector/shelf_detector_custom.tflite` ke:
   `app/src/main/assets/shelf_detector_custom.tflite`
5. Build ulang APK. Kelas `OnDeviceShelfDetector.kt` akan otomatis mendeteksi dan mengaktifkan model custom tersebut tanpa perlu mengubah kode Kotlin!
