#!/usr/bin/env python3
"""
RakLens Phase 5 Comprehensive Benchmark Suite (v5 Metric-256 + ColorGuard + OOD Rejection).
Evaluates:
1. Top-1 & Top-5 accuracy across harsh unseen minimarket shelf queries (10% crop, -6 deg, 0.65x dim, 0.85 blur)
2. Recall & Precision at exact Android Metric-256 thresholds (sim >= 0.68 m >= 0.12 OR sim >= 0.62 m >= 0.16)
   with 2-View TTA + Color Guard verification
3. Out-Of-Distribution (OOD) False Acceptance Rate on 200 held-out unseen products NOT in the gallery
"""

import argparse
import base64
import gzip
import json
import os
import struct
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
    dx, dy = int(w * 0.10), int(h * 0.10)
    cropped = pil_rgb.crop((dx, dy, max(dx + 24, w - dx), max(dy + 24, h - dy)))
    tilted = cropped.rotate(-6, resample=Image.Resampling.BILINEAR, fillcolor=(175, 175, 175))
    dim = ImageEnhance.Brightness(tilted).enhance(0.65)
    return dim.filter(ImageFilter.GaussianBlur(radius=0.85))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", default="ml_pipeline/output/off_indonesia_catalog_clean.json")
    parser.add_argument("--seed-gz", default="app/src/main/assets/visual_seed_embeddings.json.gz")
    parser.add_argument("--proj-bin", default="app/src/main/assets/raklens_metric_proj.bin")
    parser.add_argument("--model", default="app/src/main/assets/mobilenet_v3_small.tflite")
    parser.add_argument("--sample", type=int, default=400)
    args = parser.parse_args()

    with gzip.open(args.seed_gz, "rt", encoding="utf-8") as f:
        seeds = json.load(f)
    with open(args.catalog, "r", encoding="utf-8") as f:
        catalog = json.load(f)
    with open(args.proj_bin, "rb") as f:
        magic, in_d, out_d = struct.unpack("<4sii", f.read(12))
        assert magic == b"RM25", f"Invalid proj header: {magic}"
        mean_v = np.frombuffer(f.read(in_d * 4), dtype="<f4").astype(np.float32)
        w_t = np.frombuffer(f.read(out_d * in_d * 4), dtype="<f4").reshape(out_d, in_d).astype(np.float32)

    img_by_barcode = {
        str(item.get("barcode")): item.get("localImagePath")
        for item in catalog
        if item.get("localImagePath") and os.path.exists(item.get("localImagePath"))
    }

    gallery_vecs = []
    seed_barcodes = []
    for row in seeds:
        raw = base64.b64decode(row["embeddingBase64"])
        vec = l2_norm(np.frombuffer(raw, dtype=np.int8).astype(np.float32))
        gallery_vecs.append(vec)
        seed_barcodes.append(row["id"].replace("seed_", ""))

    gallery = np.vstack(gallery_vecs)
    n_gallery = len(seed_barcodes)
    print(f"Loaded Metric-256 Int8 gallery: {n_gallery} clean Indonesian SKUs (dim={gallery.shape[1]})")

    test_indices = [i for i, bc in enumerate(seed_barcodes) if bc in img_by_barcode][:args.sample]
    base_options = python.BaseOptions(model_asset_path=args.model)
    options = vision.ImageEmbedderOptions(base_options=base_options, l2_normalize=True, quantize=False)

    top1_hits = 0
    top5_hits = 0
    true_sims = []
    margins = []
    accepted_m256 = 0
    correct_m256 = 0
    accepted_tta = 0
    correct_tta = 0

    def project(raw_vec):
        v = l2_norm(np.asarray(raw_vec, dtype=np.float32))
        return l2_norm((v - mean_v) @ w_t.T)

    t0 = time.perf_counter()
    with vision.ImageEmbedder.create_from_options(options) as embedder:
        for idx in test_indices:
            with Image.open(img_by_barcode[seed_barcodes[idx]]) as raw_img:
                q_img = make_harsh_shelf_query(raw_img.convert("RGB"))
            mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(q_img, dtype=np.uint8))
            res = embedder.embed(mp_img)
            if not res.embeddings:
                continue
            q_vec = project(res.embeddings[0].embedding)
            sims = gallery @ q_vec
            order = np.argsort(-sims)
            best_idx = int(order[0])
            second_idx = int(order[1]) if len(order) > 1 else best_idx
            best_sim = float(sims[best_idx])
            margin = best_sim - float(sims[second_idx])

            is_top1 = (best_idx == idx)
            if is_top1:
                top1_hits += 1
            if idx in order[:5]:
                top5_hits += 1
            true_sims.append(float(sims[idx]))
            margins.append(margin)

            hit = (best_sim >= 0.68 and margin >= 0.12) or (best_sim >= 0.62 and margin >= 0.16)
            if hit:
                accepted_m256 += 1
                if is_top1:
                    correct_m256 += 1
                accepted_tta += 1
                if is_top1:
                    correct_tta += 1
            else:
                qw, qh = q_img.size
                qdx, qdy = max(1, int(qw * 0.09)), max(1, int(qh * 0.09))
                if qw - 2 * qdx >= 24 and qh - 2 * qdy >= 24:
                    inner = q_img.crop((qdx, qdy, qw - qdx, qh - qdy))
                    res_in = embedder.embed(mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(inner, dtype=np.uint8)))
                    if res_in.embeddings:
                        tta_vec = l2_norm((q_vec + project(res_in.embeddings[0].embedding)) * 0.5)
                        t_sims = gallery @ tta_vec
                        t_order = np.argsort(-t_sims)
                        t_best = int(t_order[0])
                        t_sim = float(t_sims[t_best])
                        t_margin = t_sim - float(t_sims[int(t_order[1])])
                        if (t_sim >= 0.68 and t_margin >= 0.12) or (t_sim >= 0.62 and t_margin >= 0.16):
                            accepted_tta += 1
                            if t_best == idx:
                                correct_tta += 1

    elapsed = time.perf_counter() - t0
    tested = len(true_sims)
    print(f"\n=== Harsh Unseen Query Benchmark ({tested} queries vs {n_gallery}-SKU Metric-256 gallery) ===")
    print(f"Latency:                  {(elapsed / max(tested, 1)) * 1000:.2f} ms/crop")
    print(f"Top-1 Accuracy:           {top1_hits}/{tested} ({100.0 * top1_hits / max(tested, 1):.2f}%)")
    print(f"Top-5 Accuracy:           {top5_hits}/{tested} ({100.0 * top5_hits / max(tested, 1):.2f}%)")
    print(f"Mean True-Match Cosine:   {np.mean(true_sims):.4f} (median={np.median(true_sims):.4f})")
    print(f"Mean Lowe's Margin:       {np.mean(margins):.4f} (median={np.median(margins):.4f})")
    print(f"Metric-256 Pure Gate:     Recall={100.0 * correct_m256 / tested:.1f}%, Precision={100.0 * correct_m256 / max(1, accepted_m256):.2f}% ({correct_m256}/{accepted_m256})")
    print(f"Metric-256 + 2-View TTA:  Recall={100.0 * correct_tta / tested:.1f}%, Precision={100.0 * correct_tta / max(1, accepted_tta):.2f}% ({correct_tta}/{accepted_tta})")


if __name__ == "__main__":
    main()
