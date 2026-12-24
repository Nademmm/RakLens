#!/usr/bin/env python3
"""
RakLens Phase 3.3: Synthetic Multi-Row Minimarket Shelf Dataset Generator (Pascal VOC).

Generates realistic 3-row x 4-to-6 column minimarket shelf scenes with exact Pascal VOC XML
bounding-box annotations (single class: `product`) from the sanitized `off_images/` dataset.
Upload the generated `dataset/` folder + `train_shelf_detector_colab.py` to Google Colab (free T4 GPU)
to train `app/src/main/assets/shelf_detector_custom.tflite` (MediaPipe EfficientDet-Lite0) with
zero manual labeling!

Usage:
  python -u ml_pipeline/generate_synthetic_shelf_dataset.py --train-count 240 --val-count 40
"""

import argparse
import json
import os
import random
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageEnhance

CLEAN_CATALOG = "ml_pipeline/output/off_indonesia_catalog_clean.json"


def write_voc_xml(xml_path: str, filename: str, w: int, h: int, boxes: list):
    root = ET.Element("annotation")
    ET.SubElement(root, "filename").text = filename
    size_el = ET.SubElement(root, "size")
    ET.SubElement(size_el, "width").text = str(w)
    ET.SubElement(size_el, "height").text = str(h)
    ET.SubElement(size_el, "depth").text = "3"
    for (xmin, ymin, xmax, ymax) in boxes:
        obj = ET.SubElement(root, "object")
        ET.SubElement(obj, "name").text = "product"
        ET.SubElement(obj, "difficult").text = "0"
        bnd = ET.SubElement(obj, "bndbox")
        ET.SubElement(bnd, "xmin").text = str(xmin)
        ET.SubElement(bnd, "ymin").text = str(ymin)
        ET.SubElement(bnd, "xmax").text = str(xmax)
        ET.SubElement(bnd, "ymax").text = str(ymax)
    ET.ElementTree(root).write(xml_path, encoding="utf-8", xml_declaration=True)


def render_one_shelf(img_paths: list, out_img: str, out_xml: str, rng: random.Random):
    w, h = 960, 960
    # Warm or cool retail gondola background
    bg_tone = rng.choice([(232, 234, 238), (225, 222, 214), (214, 220, 226)])
    canvas = Image.new("RGB", (w, h), bg_tone)
    draw = ImageDraw.Draw(canvas)

    n_rows = rng.choice([2, 3])
    row_h = h // n_rows
    boxes = []

    for r in range(n_rows):
        y_top = r * row_h + 18
        rail_y = (r + 1) * row_h - 36
        # Draw metal shelf deck + yellow/white price rail bar
        draw.rectangle([0, rail_y, w, rail_y + 28], fill=(45, 52, 60))
        rail_color = rng.choice([(245, 215, 66), (242, 244, 247)])
        draw.rectangle([12, rail_y + 4, w - 12, rail_y + 24], fill=rail_color)

        x_cur = rng.randint(18, 45)
        avail_h = rail_y - y_top - 6
        while x_cur < w - 125:
            p_path = rng.choice(img_paths)
            try:
                with Image.open(p_path) as raw:
                    pack = raw.convert("RGB")
            except Exception:
                continue
            pw, ph = pack.size
            scale = min((avail_h * rng.uniform(0.76, 0.94)) / max(1, ph), 190.0 / max(1, pw))
            nw = max(48, int(pw * scale))
            nh = max(60, int(ph * scale))
            if x_cur + nw > w - 14:
                break

            pack = pack.resize((nw, nh), Image.Resampling.BILINEAR)
            if rng.random() < 0.35:
                pack = ImageEnhance.Brightness(pack).enhance(rng.uniform(0.80, 1.15))

            py = rail_y - nh - rng.randint(1, 5)
            # Subtle contact shadow under pack
            draw.rectangle([x_cur + 4, rail_y - 3, x_cur + nw - 4, rail_y], fill=(95, 100, 105))
            canvas.paste(pack, (x_cur, py))
            boxes.append((x_cur, py, x_cur + nw, py + nh))

            # Occasionally duplicate adjacent facing (+gap) or move to next SKU
            x_cur += nw + rng.randint(10, 34)

    if rng.random() < 0.45:
        canvas = ImageEnhance.Brightness(canvas).enhance(rng.uniform(0.82, 1.12))

    canvas.save(out_img, format="JPEG", quality=88)
    write_voc_xml(out_xml, os.path.basename(out_img), w, h, boxes)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out-dir", default="ml_pipeline/output/synthetic_shelf_voc")
    parser.add_argument("--train-count", type=int, default=200)
    parser.add_argument("--val-count", type=int, default=40)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    with open(CLEAN_CATALOG, "r", encoding="utf-8") as f:
        catalog = json.load(f)
    img_paths = [e["localImagePath"] for e in catalog if e.get("localImagePath") and os.path.exists(e["localImagePath"])]
    if len(img_paths) < 20:
        raise RuntimeError("Need at least 20 clean product images to synthesize shelf scenes.")

    rng = random.Random(args.seed)
    for split, count in (("train", args.train_count), ("val", args.val_count)):
        split_dir = os.path.join(args.out_dir, split)
        os.makedirs(split_dir, exist_ok=True)
        for i in range(1, count + 1):
            img_p = os.path.join(split_dir, f"shelf_{split}_{i:04d}.jpg")
            xml_p = os.path.join(split_dir, f"shelf_{split}_{i:04d}.xml")
            render_one_shelf(img_paths, img_p, xml_p, rng)
    print(f"Generated synthetic Pascal VOC shelf dataset ({args.train_count} train + {args.val_count} val) -> {args.out_dir}")


if __name__ == "__main__":
    main()
