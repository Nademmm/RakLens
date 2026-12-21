#!/usr/bin/env python3
"""
RakLens Phase 2: Custom 1-Class Retail Shelf Detector Trainer (Google Colab / Kaggle Free GPU).
Trains an Apache-2.0 EfficientDet-Lite0 or EfficientDet-Lite2 model via MediaPipe Model Maker
that detects ALL retail packages on Indonesian minimarket shelves as a single class: "product".

Why 1 class ("product")?
  - Never needs retraining when new brands or flavor editions launch.
  - Brand/variant identification is handled by MobileNetV3 embeddings + ML Kit OCR + Gemini.
  - Drop the exported `shelf_detector_custom.tflite` directly into:
      app/src/main/assets/shelf_detector_custom.tflite
    OnDeviceShelfDetector.kt detects and activates it automatically!

Dataset layout (Pascal VOC exported from Label Studio or CVAT):
  dataset/
    train/
      images/*.jpg
      Annotations/*.xml   (single label name: "product")
    val/
      images/*.jpg
      Annotations/*.xml

Colab setup:
  !pip install -q mediapipe-model-maker
  !python train_shelf_detector_colab.py --data-dir ./dataset --arch lite0 --epochs 35
"""

import argparse
import os
from mediapipe_model_maker import object_detector


def main():
    parser = argparse.ArgumentParser(description="Train custom 1-class shelf product detector (Apache 2.0).")
    parser.add_argument("--data-dir", required=True, help="Root folder containing train/ and val/ Pascal VOC folders")
    parser.add_argument("--export-dir", default="./exported_shelf_detector", help="Output directory for .tflite")
    parser.add_argument("--arch", choices=["lite0", "lite2"], default="lite0", help="EfficientDet-Lite0 (~4.4MB) or Lite2 (~7.2MB)")
    parser.add_argument("--epochs", type=int, default=35, help="Training epochs (default: 35)")
    parser.add_argument("--batch-size", type=int, default=8, help="Batch size (default: 8)")
    parser.add_argument("--lr", type=float, default=0.25, help="Learning rate (default: 0.25)")
    args = parser.parse_args()

    train_dir = os.path.join(args.data_dir, "train")
    val_dir = os.path.join(args.data_dir, "val")

    train_data = object_detector.Dataset.from_pascal_voc_folder(train_dir)
    val_data = object_detector.Dataset.from_pascal_voc_folder(val_dir)
    print(f"Loaded dataset: train={train_data.size} shelves, val={val_data.size} shelves")

    spec = (
        object_detector.SupportedModels.MOBILENET_V2
        if args.arch == "lite0"
        else object_detector.SupportedModels.MOBILENET_MULTI_AVG
    )
    hparams = object_detector.HParams(
        learning_rate=args.lr,
        batch_size=args.batch_size,
        epochs=args.epochs,
        export_dir=args.export_dir
    )
    options = object_detector.ObjectDetectorOptions(
        supported_model=spec,
        hparams=hparams
    )

    model = object_detector.ObjectDetector.create(
        train_data=train_data,
        validation_data=val_data,
        options=options
    )

    loss, coco_metrics = model.evaluate(val_data, batch_size=4)
    print(f"Validation loss: {loss}")
    print(f"Validation COCO metrics: {coco_metrics}")

    os.makedirs(args.export_dir, exist_ok=True)
    model.export_model(model_name="shelf_detector_custom.tflite")
    print(
        f"Exported custom model to {os.path.join(args.export_dir, 'shelf_detector_custom.tflite')}.\n"
        "Copy it into app/src/main/assets/shelf_detector_custom.tflite and rebuild the APK!"
    )


if __name__ == "__main__":
    main()
