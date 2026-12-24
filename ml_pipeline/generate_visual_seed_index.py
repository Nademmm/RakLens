#!/usr/bin/env python3
"""
RakLens Phase 2: Discriminative Metric Learning Trainer, Hard-Negative Auditor & Seed Builder (v5).

What this script does:
1. Reads sanitized catalog (`ml_pipeline/output/off_indonesia_catalog_clean.json`) with 2,310 SKUs & 1,674 clean images.
2. Extracts 9 realistic minimarket shelf camera views + 1 held-out harsh query view per SKU using Apache-2.0
   `mobilenet_v3_small.tflite` (MediaPipe).
3. Trains a Supervised Shrinkage Whitened Discriminant Projection (`W`: 1024 -> 256 dims) on the 9 training views,
   auto-tuning regularization lambda on the held-out harsh validation queries to maximize Top-1, Recall, and Lowe's Margin.
4. Runs a full NxN All-Pairs Confusion Audit across all 1,674 SKUs to flag look-alike families (`strict: true`)
   so Android enforces extra margin / OCR checks and eliminates sibling flavor swaps.
5. Exports compact production assets directly to `app/src/main/assets/`:
   - `indonesia_off_catalog.json.gz` (2,310 clean SKUs with fixed drink units + sibling forbiddenTokens)
   - `raklens_metric_proj.bin` (`RM25` little-endian Float32 centering mean[1024] + W[1024 x 256])
   - `visual_seed_embeddings.json.gz` (`mobilenet_v3_m256` Int8 quantized 256-dim vectors)
   - `visual_seed_guards.json.gz` (`hsv12` color signature + hard-negative `strict` guard per SKU)
"""

import argparse
import base64
import gzip
import json
import os
import re
import struct
import time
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


def l2_norm_rows(mat: np.ndarray) -> np.ndarray:
    norms = np.linalg.norm(mat, axis=-1, keepdims=True)
    return mat / np.maximum(norms, 1e-9)


def quantize_int8_to_base64(vec: np.ndarray) -> str:
    max_abs = float(np.max(np.abs(vec)))
    if max_abs <= 1e-9:
        q = np.zeros(len(vec), dtype=np.int8)
    else:
        q = np.clip(np.round((vec / max_abs) * 127.0), -127, 127).astype(np.int8)
    return base64.b64encode(q.tobytes()).decode("ascii")


def apply_warm_led_tint(pil_rgb: Image.Image) -> Image.Image:
    arr = np.asarray(pil_rgb, dtype=np.float32)
    arr[..., 0] = np.clip(arr[..., 0] * 1.06, 0, 255)
    arr[..., 2] = np.clip(arr[..., 2] * 0.90, 0, 255)
    return Image.fromarray(arr.astype(np.uint8), mode="RGB")


def generate_training_views(pil_rgb: Image.Image) -> list:
    w, h = pil_rgb.size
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
    return views


def make_heldout_harsh_query(pil_rgb: Image.Image) -> Image.Image:
    """Unseen camera stress condition (not in the 9 training views): 10% crop + -6 deg + 0.65x dim + blur 0.85."""
    w, h = pil_rgb.size
    dx, dy = int(w * 0.10), int(h * 0.10)
    cropped = pil_rgb.crop((dx, dy, max(dx + 24, w - dx), max(dy + 24, h - dy)))
    tilted = cropped.rotate(-6, resample=Image.Resampling.BILINEAR, fillcolor=(175, 175, 175))
    dim = ImageEnhance.Brightness(tilted).enhance(0.65)
    return dim.filter(ImageFilter.GaussianBlur(radius=0.85))


def train_shrinkage_lda_projection(
    class_centroids: np.ndarray,
    all_vecs: np.ndarray,
    all_labels: np.ndarray,
    out_dim: int,
    reg_lambda: float
):
    """
    Computes regularized Linear Discriminant projection `(mean, W)` from (C, D) centroids & (M, D) augmented samples.
    Maximizes inter-brand/flavor separation while suppressing intra-class lighting/tilt variance.
    """
    mean_vec = np.mean(class_centroids, axis=0).astype(np.float64)
    centered_centroids = class_centroids.astype(np.float64) - mean_vec

    residuals = all_vecs.astype(np.float64) - class_centroids[all_labels].astype(np.float64)
    n_samples = float(len(all_vecs))
    d = all_vecs.shape[1]

    sigma_w = (residuals.T @ residuals) / max(n_samples, 1.0)
    # Scale regularization relative to average diagonal variance
    mean_diag = float(np.mean(np.diag(sigma_w)))
    sigma_w_reg = sigma_w + (reg_lambda * max(mean_diag, 1e-6)) * np.eye(d, dtype=np.float64)

    evals_w, evecs_w = np.linalg.eigh(sigma_w_reg)
    evals_w = np.maximum(evals_w, 1e-7)
    inv_sqrt_w = (evecs_w / np.sqrt(evals_w)) @ evecs_w.T

    sigma_b = (centered_centroids.T @ centered_centroids) / max(float(len(class_centroids)), 1.0)
    whitened_sb = inv_sqrt_w @ sigma_b @ inv_sqrt_w
    evals_b, evecs_b = np.linalg.eigh(whitened_sb)
    top_idx = np.argsort(-evals_b)[:out_dim]
    w_proj = (inv_sqrt_w @ evecs_b[:, top_idx]).astype(np.float32)  # (D, out_dim)
    return mean_vec.astype(np.float32), w_proj


def eval_projection_on_heldout(centroids: np.ndarray, val_queries: np.ndarray, mean_v=None, w_proj=None):
    if w_proj is not None and mean_v is not None:
        g = l2_norm_rows((centroids - mean_v) @ w_proj)
        q = l2_norm_rows((val_queries - mean_v) @ w_proj)
    else:
        g = l2_norm_rows(centroids)
        q = l2_norm_rows(val_queries)

    sims = q @ g.T  # (N, N)
    n = sims.shape[0]
    order = np.argsort(-sims, axis=1)
    top1 = int(np.sum(order[:, 0] == np.arange(n)))
    top5 = int(sum(i in order[i, :5] for i in range(n)))
    best_sims = sims[np.arange(n), order[:, 0]]
    second_sims = sims[np.arange(n), order[:, 1]]
    margins = best_sims - second_sims

    # Recall at pure-visual high-precision gate (>=0.78 m>=0.10 or >=0.74 m>=0.14)
    acc = ((best_sims >= 0.78) & (margins >= 0.10)) | ((best_sims >= 0.74) & (margins >= 0.14))
    acc_cnt = int(np.sum(acc))
    acc_correct = int(np.sum(acc & (order[:, 0] == np.arange(n))))
    precision = (100.0 * acc_correct / acc_cnt) if acc_cnt > 0 else 100.0
    recall = 100.0 * acc_correct / n
    return {
        "top1": 100.0 * top1 / n,
        "top5": 100.0 * top5 / n,
        "mean_sim": float(np.mean(best_sims[order[:, 0] == np.arange(n)])),
        "mean_margin": float(np.mean(margins)),
        "pure_recall": recall,
        "pure_precision": precision,
        "acc_correct": acc_correct,
        "acc_total": acc_cnt
    }


def save_metric_proj_bin(path: str, mean_v: np.ndarray, w_proj: np.ndarray):
    """Binary format: 'RM25'(4B) + in_dim(int32) + out_dim(int32) + mean[in_dim](float32 LE) + W_T[out_dim, in_dim](float32 LE)."""
    in_dim, out_dim = w_proj.shape
    w_t = np.ascontiguousarray(w_proj.T, dtype="<f4")  # Row-major per output dim for cache-friendly Kotlin dot products
    mean_le = np.ascontiguousarray(mean_v, dtype="<f4")
    with open(path, "wb") as f:
        f.write(b"RM25")
        f.write(struct.pack("<ii", in_dim, out_dim))
        f.write(mean_le.tobytes())
        f.write(w_t.tobytes())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", default="ml_pipeline/output/off_indonesia_catalog_clean.json")
    parser.add_argument("--model", default="app/src/main/assets/mobilenet_v3_small.tflite")
    parser.add_argument("--out-catalog", default="app/src/main/assets/indonesia_off_catalog.json.gz")
    parser.add_argument("--out-nonfood-catalog", default="app/src/main/assets/indonesia_nonfood_catalog.json.gz")
    parser.add_argument("--out-embeddings", default="app/src/main/assets/visual_seed_embeddings.json.gz")
    parser.add_argument("--out-guards", default="app/src/main/assets/visual_seed_guards.json.gz")
    parser.add_argument("--out-proj", default="app/src/main/assets/raklens_metric_proj.bin")
    parser.add_argument("--out-dim", type=int, default=256)
    args = parser.parse_args()

    t0 = time.perf_counter()
    with open(args.catalog, "r", encoding="utf-8") as f:
        catalog = json.load(f)

    # 1. Export full sanitized Food & Beverage catalog + Non-Food catalog (Open Beauty & Open Products Facts)
    compact_catalog = []
    compact_nonfood = []
    for item in catalog:
        category = str(item.get("category") or "FOOD_BEVERAGE").strip().upper()
        if category == "NON_FOOD":
            compact_nonfood.append({
                "barcode": item.get("barcode"),
                "brand": item.get("brand", ""),
                "canonicalName": item["canonicalName"],
                "unit": item.get("unit", "ml"),
                "defaultNetValue": item.get("defaultNetValue") or 150.0,
                "requiredTokens": item.get("requiredTokens", []),
                "anyOfTokens": item.get("anyOfTokens", []),
                "forbiddenTokens": item.get("forbiddenTokens", [])
            })
        else:
            compact_catalog.append({
                "barcode": item.get("barcode"),
                "brand": item.get("brand", ""),
                "canonicalName": item["canonicalName"],
                "unit": item.get("unit", "g"),
                "defaultNetValue": item.get("defaultNetValue"),
                "requiredTokens": item.get("requiredTokens", []),
                "anyOfTokens": item.get("anyOfTokens", []),
                "forbiddenTokens": item.get("forbiddenTokens", []),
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
    print(f"Exported clean Food catalog:     {len(compact_catalog)} SKUs -> {args.out_catalog} ({os.path.getsize(args.out_catalog) // 1024} KB)")
    if compact_nonfood:
        with gzip.open(args.out_nonfood_catalog, "wt", encoding="utf-8", compresslevel=9) as f:
            json.dump(compact_nonfood, f, ensure_ascii=False, separators=(",", ":"))
        print(f"Exported clean Non-Food catalog: {len(compact_nonfood)} SKUs -> {args.out_nonfood_catalog} ({os.path.getsize(args.out_nonfood_catalog) // 1024} KB)")

    # 2. Extract 9-view training vectors + 1 unseen harsh validation vector per image SKU
    base_options = python.BaseOptions(model_asset_path=args.model)
    options = vision.ImageEmbedderOptions(base_options=base_options, l2_normalize=True, quantize=False)

    sku_meta = []
    seen_keys = set()
    train_vecs_list = []
    train_labels_list = []
    centroids_list = []
    val_vecs_list = []

    with vision.ImageEmbedder.create_from_options(options) as embedder:
        for item in catalog:
            img_path = item.get("localImagePath")
            if not img_path or not os.path.exists(img_path):
                continue
            unit = item.get("unit", "g")
            net_val = float(item.get("defaultNetValue") or (250.0 if unit == "ml" else 100.0))
            pkey = build_product_key(item.get("brand", ""), item["canonicalName"], net_val, unit)
            if pkey in seen_keys:
                continue

            try:
                with Image.open(img_path) as raw_img:
                    pil_rgb = raw_img.convert("RGB")
                    if min(pil_rgb.size) < 80:
                        continue
                    t_views = generate_training_views(pil_rgb)
                    v_img = make_heldout_harsh_query(pil_rgb)

                per_sku_vecs = []
                for vw in t_views:
                    mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(vw, dtype=np.uint8))
                    res = embedder.embed(mp_img)
                    if res.embeddings:
                        per_sku_vecs.append(np.asarray(res.embeddings[0].embedding, dtype=np.float32))

                mp_val = mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(v_img, dtype=np.uint8))
                res_val = embedder.embed(mp_val)
                if not per_sku_vecs or not res_val.embeddings:
                    continue

                seen_keys.add(pkey)
                cls_idx = len(sku_meta)
                per_sku_arr = l2_norm_rows(np.vstack(per_sku_vecs))
                centroid = l2_norm_rows(np.mean(per_sku_arr, axis=0, keepdims=True))[0]
                val_vec = l2_norm_rows(np.asarray(res_val.embeddings[0].embedding, dtype=np.float32).reshape(1, -1))[0]

                sku_meta.append((item, pkey, net_val, unit))
                centroids_list.append(centroid)
                val_vecs_list.append(val_vec)
                for tv in per_sku_arr:
                    train_vecs_list.append(tv)
                    train_labels_list.append(cls_idx)

                if len(sku_meta) % 250 == 0:
                    print(f"  Extracted 9+1 views for {len(sku_meta)} SKUs ({time.perf_counter() - t0:.1f}s)...")
            except Exception as exc:
                print(f"  Skipped {img_path}: {exc}")

    centroids = np.vstack(centroids_list)
    val_queries = np.vstack(val_vecs_list)
    train_vecs = np.vstack(train_vecs_list)
    train_labels = np.asarray(train_labels_list, dtype=np.int32)
    print(f"Feature extraction complete: {len(sku_meta)} SKUs, {len(train_vecs)} training vectors in {time.perf_counter() - t0:.1f}s")

    # 3. Benchmark baseline vs Shrinkage LDA Metric Projection across lambdas on unseen harsh queries
    base_metrics = eval_projection_on_heldout(centroids, val_queries)
    print(f"\nBaseline raw 1024-d: Top1={base_metrics['top1']:.2f}%, Margin={base_metrics['mean_margin']:.4f}, PureRecall={base_metrics['pure_recall']:.1f}%, Prec={base_metrics['pure_precision']:.2f}%")

    best_cfg = None
    best_score = -1.0
    for lam in (0.15, 0.35, 0.65, 1.1, 1.8):
        mean_v, w_proj = train_shrinkage_lda_projection(centroids, train_vecs, train_labels, args.out_dim, lam)
        metrics = eval_projection_on_heldout(centroids, val_queries, mean_v, w_proj)
        print(f"  MetricProj 256-d (lambda={lam:.2f}): Top1={metrics['top1']:.2f}%, Margin={metrics['mean_margin']:.4f}, PureRecall={metrics['pure_recall']:.1f}%, Prec={metrics['pure_precision']:.2f}% ({metrics['acc_correct']}/{metrics['acc_total']})")
        # Rank candidates favoring >=99.5% precision, highest recall, and widest margin
        composite = metrics["pure_precision"] * 2.0 + metrics["pure_recall"] + metrics["mean_margin"] * 100.0
        if metrics["pure_precision"] >= 99.3 and composite > best_score:
            best_score = composite
            best_cfg = (lam, mean_v, w_proj, metrics)

    lam, mean_v, w_proj, best_metrics = best_cfg
    print(f"\nSelected best projection: lambda={lam:.2f} -> 1024->{args.out_dim} dims (Top1={best_metrics['top1']:.2f}%, PureRecall={best_metrics['pure_recall']:.1f}%, Prec={best_metrics['pure_precision']:.2f}%)")
    save_metric_proj_bin(args.out_proj, mean_v, w_proj)
    print(f"Saved binary projection head -> {args.out_proj} ({os.path.getsize(args.out_proj) // 1024} KB)")

    # 4. Compute projected gallery & run full NxN All-Pairs Confusion Audit
    proj_gallery = l2_norm_rows((centroids - mean_v) @ w_proj)
    sim_matrix = proj_gallery @ proj_gallery.T
    np.fill_diagonal(sim_matrix, -1.0)
    max_confusion = np.max(sim_matrix, axis=1)
    strict_count = int(np.sum(max_confusion >= 0.72))
    print(f"All-Pairs Confusion Audit ({len(sku_meta)}x{len(sku_meta)}): {strict_count} look-alike SKUs flagged strictMarginRequired (max_neg_sim >= 0.72)")

    # 5. Export Int8 quantized 256-dim visual seeds + compact color/strict guards
    seed_rows = []
    guards_map = {}
    for idx, (item, pkey, net_val, unit) in enumerate(sku_meta):
        vec256 = proj_gallery[idx]
        category = str(item.get("category") or "FOOD_BEVERAGE").strip().upper()
        is_food = category != "NON_FOOD"
        seed_rows.append({
            "id": f"seed_{item['barcode']}",
            "productKey": pkey,
            "brand": item.get("brand", ""),
            "canonicalName": item["canonicalName"],
            "netContentValue": net_val,
            "netContentUnit": unit,
            "category": "FOOD_BEVERAGE" if is_food else "NON_FOOD",
            "sugarGPerPack": round(float(item.get("sugarPer100", 0.0)) * (net_val / 100.0), 1) if is_food else 0.0,
            "proteinGPerPack": round(float(item.get("proteinPer100", 0.0)) * (net_val / 100.0), 1) if is_food else 0.0,
            "caloriesKcalPerPack": round(float(item.get("caloriesPer100", 0.0)) * (net_val / 100.0), 0) if is_food else 0.0,
            "isNutritionVerified": is_food,
            "embeddingModel": "mobilenet_v3_m256",
            "vectorFormat": "int8",
            "embeddingBase64": quantize_int8_to_base64(vec256),
            "sampleCount": 9
        })
        hsv12 = item.get("hsv12")
        if hsv12 is not None or bool(max_confusion[idx] >= 0.72):
            guard_entry = {}
            if hsv12 is not None:
                guard_entry["hsv"] = hsv12
            if bool(max_confusion[idx] >= 0.72):
                guard_entry["strict"] = True
            guards_map[pkey] = guard_entry

    with gzip.open(args.out_embeddings, "wt", encoding="utf-8", compresslevel=9) as f:
        json.dump(seed_rows, f, ensure_ascii=False, separators=(",", ":"))
    with gzip.open(args.out_guards, "wt", encoding="utf-8", compresslevel=9) as f:
        json.dump(guards_map, f, ensure_ascii=False, separators=(",", ":"))

    print(f"Exported Int8 256-d seeds -> {args.out_embeddings} ({os.path.getsize(args.out_embeddings) // 1024} KB, {len(seed_rows)} SKUs)")
    print(f"Exported visual guards    -> {args.out_guards} ({os.path.getsize(args.out_guards) // 1024} KB, {len(guards_map)} SKUs)")


if __name__ == "__main__":
    main()
