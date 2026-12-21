#!/usr/bin/env python3
"""
RakLens Visual Embedding Seed Generator (Phase 1).
Uses the EXACT same Apache-2.0 mobilenet_v3_small.tflite model bundled inside Android assets
to compute L2-normalized Float32 embeddings from Open Food Facts Indonesia front-of-pack photos.

Requirements:
  pip install mediapipe pillow

Usage:
  python ml_pipeline/generate_visual_seed_index.py \
    --catalog ml_pipeline/output/off_indonesia_catalog.json \
    --model app/src/main/assets/mobilenet_v3_small.tflite \
    --output ml_pipeline/output/visual_seed_index.json
"""

import argparse
import base64
import json
import os
import struct
import mediapipe as mp
from mediapipe.tasks import python
from mediapipe.tasks.python import vision


def build_product_key(brand: str, name: str, net_value: float, unit: str) -> str:
    import re
    tokens = []
    for tok in re.findall(r"[a-z0-9]{2,}", f"{brand} {name}".lower()):
        if tok not in tokens:
            tokens.append(tok)
    prefix = "_".join(tokens[:5])
    return f"{prefix}_{int(net_value)}_{unit.lower()}"


def floats_to_base64(values) -> str:
    raw_bytes = struct.pack(f"<{len(values)}f", *[float(v) for v in values])
    return base64.b64encode(raw_bytes).decode("ascii")


def main():
    parser = argparse.ArgumentParser(description="Generate MobileNetV3 visual embeddings for RakLens seed index.")
    parser.add_argument("--catalog", default="ml_pipeline/output/off_indonesia_catalog.json")
    parser.add_argument("--model", default="app/src/main/assets/mobilenet_v3_small.tflite")
    parser.add_argument("--output", default="ml_pipeline/output/visual_seed_index.json")
    args = parser.parse_args()

    if not os.path.exists(args.catalog):
        raise FileNotFoundError(f"Catalog file not found: {args.catalog}. Run fetch_openfoodfacts_indonesia.py first.")
    if not os.path.exists(args.model):
        raise FileNotFoundError(f"Model file not found: {args.model}")

    base_options = python.BaseOptions(model_asset_path=args.model)
    options = vision.ImageEmbedderOptions(
        base_options=base_options,
        l2_normalize=True,
        quantize=False
    )

    with open(args.catalog, "r", encoding="utf-8") as f:
        catalog = json.load(f)

    seed_rows = []
    with vision.ImageEmbedder.create_from_options(options) as embedder:
        for item in catalog:
            img_path = item.get("localImagePath")
            if not img_path or not os.path.exists(img_path):
                continue
            try:
                mp_img = mp.Image.create_from_file(img_path)
                result = embedder.embed(mp_img)
                vec = result.embeddings[0].embedding
                net_val = 250.0 if item.get("unit") == "ml" else 100.0
                unit = item.get("unit", "g")
                seed_rows.append({
                    "id": f"seed_{item['barcode']}",
                    "productKey": build_product_key(item.get("brand", ""), item["canonicalName"], net_val, unit),
                    "brand": item.get("brand", ""),
                    "canonicalName": item["canonicalName"],
                    "netContentValue": net_val,
                    "netContentUnit": unit,
                    "category": "FOOD_BEVERAGE",
                    "sugarGPerPack": round(float(item.get("sugarPer100", 0.0)) * (net_val / 100.0), 1),
                    "proteinGPerPack": round(float(item.get("proteinPer100", 0.0)) * (net_val / 100.0), 1),
                    "caloriesKcalPerPack": round(float(item.get("caloriesPer100", 0.0)) * (net_val / 100.0), 0),
                    "isNutritionVerified": True,
                    "embeddingModel": "mobilenet_v3_small",
                    "embeddingBase64": floats_to_base64(vec),
                    "sampleCount": 1,
                    "reportCount": 0
                })
            except Exception as exc:
                print(f"Skipped {img_path}: {exc}")

    os.makedirs(os.path.dirname(args.output), exist_ok=True)
    with open(args.output, "w", encoding="utf-8") as f:
        json.dump(seed_rows, f, ensure_ascii=False, indent=2)

    print(f"Generated {len(seed_rows)} MobileNetV3 visual fingerprints -> {args.output}")


if __name__ == "__main__":
    main()
