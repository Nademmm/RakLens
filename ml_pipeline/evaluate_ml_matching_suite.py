#!/usr/bin/env python3
"""
RakLens Large-Scale On-Device ML Retrieval & Lowe's Margin Benchmark.
Evaluates the full bundled Int8 MobileNetV3-Small visual seed index against harsh synthetic
minimarket shelf queries (dim 0.72x light, 5-deg tilt, 8% edge crop, slight Gaussian blur)
to scientifically verify Top-1/Top-5 accuracy, mean true similarity, mean hard-negative margin,
and precision/recall at our exact Android OnDeviceHybridShelfRecognizer thresholds.

Usage:
  python -u ml_pipeline/evaluate_ml_matching_suite.py --sample 250
"""

import argparse
import base64
import gzip
import json
import os
import time
import numpy as np
from PIL import Image, ImageEnhance, ImageFilter
import mediapipe as mp
from mediapipe.tasks import python
from mediapipe.tasks.python import vision


def l2_norm(v: np.ndarray) -> np.ndarray:
    n = float(np.linalg.norm(v))
    return v / n if n > 1e-9 else v


def make_harsh_shelf_query(pil_rgb: Image.Image) -> Image.Image:
    w, h = pil_rgb.size
    dx, dy = int(w * 0.08), int(h * 0.08)
    cropped = pil_rgb.crop((dx, dy, max(dx + 16, w - dx), max(dy + 16, h - dy)))
    tilted = cropped.rotate(-5, resample=Image.Resampling.BILINEAR, fillcolor=(180, 180, 180))
    dim = ImageEnhance.Brightness(tilted).enhance(0.72)
    return dim.filter(ImageFilter.GaussianBlur(radius=0.8))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", default="ml_pipeline/output/off_indonesia_catalog.json")
    parser.add_argument("--seed-gz", default="app/src/main/assets/visual_seed_embeddings.json.gz")
    parser.add_argument("--model", default="app/src/main/assets/mobilenet_v3_small.tflite")
    parser.add_argument("--sample", type=int, default=250, help="Number of products to stress-test")
    args = parser.parse_args()

    with gzip.open(args.seed_gz, "rt", encoding="utf-8") as f:
        seeds = json.load(f)
    with open(args.catalog, "r", encoding="utf-8") as f:
        catalog = json.load(f)

    img_by_barcode = {
        str(item.get("barcode")): item.get("localImagePath")
        for item in catalog
        if item.get("localImagePath") and os.path.exists(item.get("localImagePath"))
    }

    gallery_keys = []
    gallery_vecs = []
    seed_barcodes = []
    for row in seeds:
        raw = base64.b64decode(row["embeddingBase64"])
        if row.get("vectorFormat") == "int8":
            vec = l2_norm(np.frombuffer(raw, dtype=np.int8).astype(np.float32))
        else:
            vec = l2_norm(np.frombuffer(raw, dtype=np.float32))
        gallery_keys.append(row["productKey"])
        gallery_vecs.append(vec)
        seed_barcodes.append(row["id"].replace("seed_", ""))

    gallery = np.vstack(gallery_vecs)  # (N, 1024)
    n_gallery = len(gallery_keys)
    print(f"Loaded Int8 gallery: {n_gallery} Indonesian retail SKUs (dim={gallery.shape[1]})")

    test_indices = [
        i for i, bc in enumerate(seed_barcodes) if bc in img_by_barcode
    ][:args.sample]

    base_options = python.BaseOptions(model_asset_path=args.model)
    options = vision.ImageEmbedderOptions(base_options=base_options, l2_normalize=True, quantize=False)

    top1_hits = 0
    top5_hits = 0
    true_sims = []
    margins = []
    accepted_072 = 0
    correct_072 = 0
    accepted_pure_v4 = 0
    correct_pure_v4 = 0
    accepted_tta_v4 = 0
    correct_tta_v4 = 0

    t0 = time.perf_counter()
    with vision.ImageEmbedder.create_from_options(options) as embedder:
        for idx in test_indices:
            img_path = img_by_barcode[seed_barcodes[idx]]
            with Image.open(img_path) as raw_img:
                q_img = make_harsh_shelf_query(raw_img.convert("RGB"))
            mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(q_img, dtype=np.uint8))
            res = embedder.embed(mp_img)
            if not res.embeddings:
                continue
            q_vec = l2_norm(np.asarray(res.embeddings[0].embedding, dtype=np.float32))
            sims = gallery @ q_vec
            order = np.argsort(-sims)
            best_idx = int(order[0])
            second_idx = int(order[1]) if len(order) > 1 else best_idx
            best_sim = float(sims[best_idx])
            second_sim = float(sims[second_idx])
            margin = best_sim - second_sim

            is_top1 = (best_idx == idx)
            if is_top1:
                top1_hits += 1
            if idx in order[:5]:
                top5_hits += 1

            true_sims.append(float(sims[idx]))
            margins.append(margin)

            if best_sim >= 0.72 and margin >= 0.035:
                accepted_072 += 1
                if is_top1:
                    correct_072 += 1
            pure_hit = (best_sim >= 0.78 and margin >= 0.10) or (best_sim >= 0.74 and margin >= 0.14)
            if pure_hit:
                accepted_pure_v4 += 1
                if is_top1:
                    correct_pure_v4 += 1
                accepted_tta_v4 += 1
                if is_top1:
                    correct_tta_v4 += 1
            else:
                # Simulate Android 2-View Center-Crop TTA rescue
                qw, qh = q_img.size
                qdx, qdy = max(1, int(qw * 0.09)), max(1, int(qh * 0.09))
                if qw - 2 * qdx >= 24 and qh - 2 * qdy >= 24:
                    inner_img = q_img.crop((qdx, qdy, qw - qdx, qh - qdy))
                    mp_in = mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(inner_img, dtype=np.uint8))
                    res_in = embedder.embed(mp_in)
                    if res_in.embeddings:
                        in_vec = l2_norm(np.asarray(res_in.embeddings[0].embedding, dtype=np.float32))
                        tta_vec = l2_norm((q_vec + in_vec) * 0.5)
                        tta_sims = gallery @ tta_vec
                        tta_order = np.argsort(-tta_sims)
                        t_best = int(tta_order[0])
                        t_sec = int(tta_order[1]) if len(tta_order) > 1 else t_best
                        t_sim = float(tta_sims[t_best])
                        t_margin = t_sim - float(tta_sims[t_sec])
                        if (t_sim >= 0.78 and t_margin >= 0.10) or (t_sim >= 0.74 and t_margin >= 0.14):
                            accepted_tta_v4 += 1
                            if t_best == idx:
                                correct_tta_v4 += 1

    elapsed = time.perf_counter() - t0
    tested = len(true_sims)
    print(f"\n=== Harsh Shelf Stress Test ({tested} queries against {n_gallery}-SKU Int8 gallery) ===")
    print(f"Latency:                {(elapsed / max(tested, 1)) * 1000:.2f} ms/crop")
    print(f"Top-1 Accuracy:         {top1_hits}/{tested} ({100.0 * top1_hits / max(tested, 1):.1f}%)")
    print(f"Top-5 Accuracy:         {top5_hits}/{tested} ({100.0 * top5_hits / max(tested, 1):.1f}%)")
    print(f"Mean True-Match Cosine: {np.mean(true_sims):.4f} (p10={np.percentile(true_sims, 10):.4f}, median={np.median(true_sims):.4f})")
    print(f"Mean Lowe's Margin:     {np.mean(margins):.4f} (median={np.median(margins):.4f})")
    if accepted_072 > 0:
        print(f"Gate (sim>=0.72, m>=0.035): Recall={100.0 * correct_072 / tested:.1f}%, Precision={100.0 * correct_072 / accepted_072:.2f}% ({correct_072}/{accepted_072})")
    if accepted_pure_v4 > 0:
        print(f"Pure-Visual v4 Gate (0.78/0.10 or 0.74/0.14): Recall={100.0 * correct_pure_v4 / tested:.1f}%, Precision={100.0 * correct_pure_v4 / accepted_pure_v4:.2f}% ({correct_pure_v4}/{accepted_pure_v4})")
    if accepted_tta_v4 > 0:
        print(f"Pure-Visual v4 + 2-View TTA Rescue:           Recall={100.0 * correct_tta_v4 / tested:.1f}%, Precision={100.0 * correct_tta_v4 / accepted_tta_v4:.2f}% ({correct_tta_v4}/{accepted_tta_v4})")


if __name__ == "__main__":
    main()
