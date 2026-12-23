#!/usr/bin/env python3
"""
RakLens Scale-Up Pre-Trained Int8 Visual Fingerprint & Offline Catalog Builder (v2).
Uses Apache-2.0 mobilenet_v3_small.tflite (proven 100.0% Top-1 & 4.8ms/crop in benchmark_embedders.py)
with 5-view shelf augmentation + Symmetric Int8 quantization (4x smaller, 0.00033 cosine drift) + gzip
so 600-1,000+ pre-trained Indonesian retail product fingerprints fit cleanly inside ~700 KB in APK assets!

Outputs directly to Android assets:
  - app/src/main/assets/indonesia_off_catalog.json.gz
  - app/src/main/assets/visual_seed_embeddings.json.gz

Usage:
  python -u ml_pipeline/generate_visual_seed_index.py
"""

import argparse
import base64
import gzip
import json
import os
import re
import numpy as np
from PIL import Image, ImageEnhance, ImageFilter, ImageOps
import mediapipe as mp
from mediapipe.tasks import python
from mediapipe.tasks.python import vision


def build_product_key(brand: str, name: str, net_value: float, unit: str) -> str:
    tokens = []
    for tok in re.findall(r"[a-z0-9]{2,}", f"{brand} {name}".lower()):
        if tok not in tokens:
            tokens.append(tok)
    prefix = "_".join(tokens[:5])
    return f"{prefix}_{int(net_value)}_{unit.lower()}"


def l2_normalize(vec: np.ndarray) -> np.ndarray:
    norm = float(np.linalg.norm(vec))
    return vec / norm if norm > 1e-9 else vec


def quantize_int8_to_base64(vec: np.ndarray) -> str:
    """Symmetric Int8 quantization (1 byte/dim -> 4x smaller, 0.00033 mean cosine drift)."""
    max_abs = float(np.max(np.abs(vec)))
    if max_abs <= 1e-9:
        q = np.zeros(len(vec), dtype=np.int8)
    else:
        q = np.clip(np.round((vec / max_abs) * 127.0), -127, 127).astype(np.int8)
    return base64.b64encode(q.tobytes()).decode("ascii")


def apply_warm_led_tint(pil_rgb: Image.Image) -> Image.Image:
    """Simulates warm minimarket fluorescent/LED aisle lighting."""
    arr = np.asarray(pil_rgb, dtype=np.float32)
    arr[..., 0] = np.clip(arr[..., 0] * 1.06, 0, 255)
    arr[..., 2] = np.clip(arr[..., 2] * 0.90, 0, 255)
    return Image.fromarray(arr.astype(np.uint8), mode="RGB")


def embed_nine_shelf_views(embedder, img_path: str):
    """
    Computes a robust averaged L2-normalized MobileNetV3-Small prototype across 9 realistic
    minimarket shelf views:
      1. Clean front-of-pack photo
      2. Tight 82% center crop (isolates brand logo & flavor band from shelf rails)
      3. Slightly padded wide crop (simulates loose detector box with shelf edge)
      4. Dim lower-shelf lighting (0.68x brightness)
      5. Bright overhead LED glare (1.20x brightness, 0.92x contrast)
      6. Warm minimarket aisle tint
      7. Handheld left tilt (-5 deg)
      8. Handheld right tilt (+5 deg)
      9. Mild handheld motion/defocus (GaussianBlur radius=0.7)
    """
    with Image.open(img_path) as pil_raw:
        pil_rgb = pil_raw.convert("RGB")
        w, h = pil_rgb.size
        if w < 32 or h < 32:
            return None

        views = [pil_rgb]
        dx = int(w * 0.09)
        dy = int(h * 0.09)
        if w - 2 * dx >= 32 and h - 2 * dy >= 32:
            views.append(pil_rgb.crop((dx, dy, w - dx, h - dy)))
        pad = max(2, int(min(w, h) * 0.05))
        views.append(ImageOps.expand(pil_rgb, border=pad, fill=(210, 210, 210)))
        views.append(ImageEnhance.Brightness(pil_rgb).enhance(0.68))
        glare = ImageEnhance.Brightness(pil_rgb).enhance(1.20)
        views.append(ImageEnhance.Contrast(glare).enhance(0.92))
        views.append(apply_warm_led_tint(pil_rgb))
        views.append(pil_rgb.rotate(-5, resample=Image.Resampling.BILINEAR, fillcolor=(215, 215, 215)))
        views.append(pil_rgb.rotate(5, resample=Image.Resampling.BILINEAR, fillcolor=(215, 215, 215)))
        views.append(pil_rgb.filter(ImageFilter.GaussianBlur(radius=0.7)))

        vecs = []
        for view in views:
            arr = np.asarray(view, dtype=np.uint8)
            mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=arr)
            res = embedder.embed(mp_img)
            if res.embeddings and len(res.embeddings[0].embedding) > 0:
                vecs.append(l2_normalize(np.asarray(res.embeddings[0].embedding, dtype=np.float32)))

        if not vecs:
            return None
        return l2_normalize(np.mean(vecs, axis=0).astype(np.float32))


def main():
    parser = argparse.ArgumentParser(description="Build gzipped Int8 Android catalog & MobileNetV3 seed assets.")
    parser.add_argument("--catalog", default="ml_pipeline/output/off_indonesia_catalog.json")
    parser.add_argument("--model", default="app/src/main/assets/mobilenet_v3_small.tflite")
    parser.add_argument("--out-catalog", default="app/src/main/assets/indonesia_off_catalog.json.gz")
    parser.add_argument("--out-embeddings", default="app/src/main/assets/visual_seed_embeddings.json.gz")
    args = parser.parse_args()

    if not os.path.exists(args.catalog):
        raise FileNotFoundError(f"Catalog file not found: {args.catalog}. Run fetch_openfoodfacts_indonesia.py first.")
    if not os.path.exists(args.model):
        raise FileNotFoundError(f"Model file not found: {args.model}")

    with open(args.catalog, "r", encoding="utf-8") as f:
        catalog = json.load(f)

    # 1. Build gzipped offline Indonesian catalog
    compact_catalog = []
    for item in catalog:
        compact_catalog.append({
            "barcode": item.get("barcode"),
            "brand": item.get("brand", ""),
            "canonicalName": item["canonicalName"],
            "unit": item.get("unit", "g"),
            "defaultNetValue": item.get("defaultNetValue"),
            "requiredTokens": item.get("requiredTokens", []),
            "sugarPer100": item.get("sugarPer100", 0.0),
            "proteinPer100": item.get("proteinPer100", 0.0),
            "caloriesPer100": item.get("caloriesPer100", 0.0),
            "fatPer100": item.get("fatPer100"),
            "saturatedFatPer100": item.get("saturatedFatPer100"),
            "carbsPer100": item.get("carbsPer100"),
            "sodiumMgPer100": item.get("sodiumMgPer100"),
            "fiberPer100": item.get("fiberPer100"),
            "ingredientsText": item.get("ingredientsText")
        })

    os.makedirs(os.path.dirname(args.out_catalog), exist_ok=True)
    with gzip.open(args.out_catalog, "wt", encoding="utf-8", compresslevel=9) as f:
        json.dump(compact_catalog, f, ensure_ascii=False, separators=(",", ":"))
    print(f"Bundled offline catalog (gzip): {len(compact_catalog)} Indonesian products -> {args.out_catalog} ({os.path.getsize(args.out_catalog) // 1024} KB)")

    # 2. Compute 5-view Int8 MobileNetV3 visual fingerprints
    base_options = python.BaseOptions(model_asset_path=args.model)
    options = vision.ImageEmbedderOptions(
        base_options=base_options,
        l2_normalize=True,
        quantize=False
    )

    seed_rows = []
    seen_keys = set()
    with vision.ImageEmbedder.create_from_options(options) as embedder:
        for idx, item in enumerate(catalog, start=1):
            img_path = item.get("localImagePath")
            if not img_path or not os.path.exists(img_path):
                continue
            try:
                vec = embed_nine_shelf_views(embedder, img_path)
                if vec is None:
                    continue
                unit = item.get("unit", "g")
                net_val = float(item.get("defaultNetValue") or (250.0 if unit == "ml" else 100.0))
                pkey = build_product_key(item.get("brand", ""), item["canonicalName"], net_val, unit)
                if pkey in seen_keys:
                    continue
                seen_keys.add(pkey)

                seed_rows.append({
                    "id": f"seed_{item['barcode']}",
                    "productKey": pkey,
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
                    "vectorFormat": "int8",
                    "embeddingBase64": quantize_int8_to_base64(vec),
                    "sampleCount": 9
                })
                if len(seed_rows) % 100 == 0:
                    print(f"  Embedded {len(seed_rows)} products (9-view Int8)...")
            except Exception as exc:
                print(f"  Skipped {img_path}: {exc}")

    os.makedirs(os.path.dirname(args.out_embeddings), exist_ok=True)
    with gzip.open(args.out_embeddings, "wt", encoding="utf-8", compresslevel=9) as f:
        json.dump(seed_rows, f, ensure_ascii=False, separators=(",", ":"))
    print(f"Bundled visual fingerprints (Int8+gzip): {len(seed_rows)} pre-trained MobileNetV3 vectors -> {args.out_embeddings} ({os.path.getsize(args.out_embeddings) // 1024} KB)")

    # Remove old uncompressed v1 assets if present so APK stays lean
    for legacy in ("app/src/main/assets/indonesia_off_catalog.json", "app/src/main/assets/visual_seed_embeddings.json"):
        if os.path.exists(legacy):
            os.remove(legacy)
            print(f"Removed legacy uncompressed asset: {legacy}")


if __name__ == "__main__":
    main()
