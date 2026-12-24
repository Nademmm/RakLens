#!/usr/bin/env python3
"""
RakLens Stage 3: Commercial-Safe Custom 1-Class Retail Shelf Detector Trainer (Google Colab / Kaggle GPU).
Trains an Apache-2.0 EfficientDet-Lite0 or EfficientDet-Lite2 model via MediaPipe Model Maker
that detects ALL retail packages on Indonesian minimarket shelves as a single class: "product".

Commercial-Safe Dataset Mix (zero Non-Commercial CC-BY-NC datasets like SKU-110K / RPC / Products-10K):
  1. `projectcctvgudang/indonesia-grocery` on Roboflow Universe (CC BY 4.0, ~2,519 Indonesian FMCG images)
  2. `Supermarket Shelves` on Roboflow Universe (CC BY 4.0, dense multi-row shelf scenes across all aisles)
  3. RakLens synthetic multi-row shelf generator (`ml_pipeline/generate_synthetic_shelf_dataset.py`, ODbL)

Use `--normalize-single-class` to automatically collapse multi-class Pascal VOC XML annotations
(e.g. Water, Milk, Snack, Tissue) into a single class `"product"` before training!

Colab setup:
  !pip install -q mediapipe-model-maker
  !python train_shelf_detector_colab.py --data-dir ./dataset --normalize-single-class --arch lite0 --epochs 35
"""

import argparse
import glob
import os
import xml.etree.ElementTree as ET
from mediapipe_model_maker import object_detector


def collapse_voc_to_single_class(root_dir: str, class_name: str = "product") -> int:
    """Rewrites all Pascal VOC <name> tags under root_dir/Annotations/*.xml to a single class."""
    updated = 0
    for xml_path in glob.glob(os.path.join(root_dir, "**", "Annotations", "*.xml"), recursive=True):
        tree = ET.parse(xml_path)
        root = tree.getroot()
        changed = False
        for obj in root.findall("object"):
            name_el = obj.find("name")
            if name_el is not None and name_el.text != class_name:
                name_el.text = class_name
                changed = True
        if changed:
            tree.write(xml_path, encoding="utf-8")
            updated += 1
    return updated


def main():
    parser = argparse.ArgumentParser(description="Train custom 1-class shelf product detector (Apache 2.0).")
    parser.add_argument("--data-dir", required=True, help="Root folder containing train/ and val/ Pascal VOC folders")
    parser.add_argument("--export-dir", default="./exported_shelf_detector", help="Output directory for .tflite")
    parser.add_argument("--arch", choices=["lite0", "lite2"], default="lite0", help="EfficientDet-Lite0 (~4.4MB) or Lite2 (~7.2MB)")
    parser.add_argument("--epochs", type=int, default=35, help="Training epochs (default: 35)")
    parser.add_argument("--batch-size", type=int, default=8, help="Batch size (default: 8)")
    parser.add_argument("--lr", type=float, default=0.25, help="Learning rate (default: 0.25)")
    parser.add_argument("--normalize-single-class", action="store_true", help="Collapse all VOC labels into 'product'")
    args = parser.parse_args()

    if args.normalize_single_class:
        cnt = collapse_voc_to_single_class(args.data_dir, "product")
        print(f"Collapsed multi-class labels to single class 'product' across {cnt} XML files.")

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
