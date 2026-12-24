#!/usr/bin/env python3
"""
Fetches verified high-frequency international retail food & beverage SKUs from Open Food Facts
(ODbL / CC-BY-SA) with front packaging images and nutrition facts per 100g/100ml so RakLens's
on-device Metric-256 visual index covers both Indonesian (899*) and global supermarket products.
"""

import argparse
import json
import os
import re
import time
import urllib.parse
import urllib.request
from pathlib import Path
from PIL import Image

USER_AGENT = "RakLensMLPipeline/1.0 (https://github.com/Nademmm/RakLens)"

GLOBAL_QUERIES = [
    ("Coca-Cola Classic", "ml"),
    ("Coca-Cola Zero Sugar", "ml"),
    ("Pepsi Cola", "ml"),
    ("Sprite Lemon Lime", "ml"),
    ("Fanta Orange", "ml"),
    ("Red Bull Energy Drink", "ml"),
    ("Monster Energy", "ml"),
    ("Gatorade", "ml"),
    ("Oatly Oat Milk", "ml"),
    ("Alpro Soya", "ml"),
    ("Evian Natural Mineral Water", "ml"),
    ("Perrier Sparkling Water", "ml"),
    ("Heineken 0.0", "ml"),
    ("Starbucks Frappuccino", "ml"),
    ("Nescafe Classic", "g"),
    ("Lay's Classic Potato Chips", "g"),
    ("Doritos Nacho Cheese", "g"),
    ("Pringles Original", "g"),
    ("Pringles Sour Cream Onion", "g"),
    ("Oreo Original", "g"),
    ("Nutella Hazelnut Spread", "g"),
    ("KitKat", "g"),
    ("Snickers", "g"),
    ("M&M's Peanut", "g"),
    ("Twix", "g"),
    ("Toblerone Milk Chocolate", "g"),
    ("Heinz Tomato Ketchup", "g"),
    ("Quaker Oats", "g"),
    ("Kellogg's Corn Flakes", "g"),
    ("Nissin Cup Noodles", "g"),
    ("Samyang Buldak Ramen", "g"),
    ("Shin Ramyun", "g"),
    ("Pocky Chocolate", "g"),
    ("Milo", "g"),
    ("Skippy Peanut Butter", "g"),
    ("Biscoff Lotus", "g"),
    ("Haribo Goldbears", "g"),
    ("Lindt Excellence 70", "g"),
    ("Barilla Spaghetti", "g"),
    ("Tropicana Orange Juice", "ml"),
]


def http_get_json(url: str, timeout: int = 12):
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_image(url: str, dest: Path, timeout: int = 12) -> bool:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            data = resp.read()
        if len(data) < 2500:
            return False
        tmp = dest.with_suffix(".tmp")
        tmp.write_bytes(data)
        with Image.open(tmp) as img:
            rgb = img.convert("RGB")
            w, h = rgb.size
            if w < 100 or h < 100:
                tmp.unlink(missing_ok=True)
                return False
            if max(w, h) > 640:
                rgb.thumbnail((640, 640), Image.Resampling.LANCZOS)
            rgb.save(dest, format="JPEG", quality=88)
        tmp.unlink(missing_ok=True)
        return True
    except Exception:
        dest.with_suffix(".tmp").unlink(missing_ok=True)
        return False


def make_tokens(text: str) -> list:
    stop = {"the", "and", "with", "for", "from", "of", "original", "classic"}
    toks = []
    for t in re.findall(r"[a-z0-9]{2,}", text.lower()):
        if len(t) >= 3 and not t.isdigit() and t not in stop and t not in toks:
            toks.append(t)
    return toks[:5]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--clean-catalog", default="ml_pipeline/output/off_indonesia_catalog_clean.json")
    parser.add_argument("--images-dir", default="ml_pipeline/output/off_images")
    parser.add_argument("--per-query", type=int, default=3)
    parser.add_argument("--merge-into-clean", action="store_true")
    args = parser.parse_args()

    clean_path = Path(args.clean_catalog)
    images_dir = Path(args.images_dir)
    images_dir.mkdir(parents=True, exist_ok=True)

    existing = json.loads(clean_path.read_text(encoding="utf-8"))
    seen_barcodes = {str(x.get("barcode", "")).strip() for x in existing}
    print(f"Existing clean catalog: {len(existing)} SKUs ({len(seen_barcodes)} barcodes)")

    added = []
    for query, default_unit in GLOBAL_QUERIES:
        params = urllib.parse.urlencode({
            "q": query,
            "page_size": str(max(args.per_query * 3, 8)),
            "fields": "code,product_name,brands,quantity,nutriments,image_front_url,image_front_small_url,ingredients_text,serving_size",
        })
        url = f"https://search.openfoodfacts.org/search?{params}"
        try:
            payload = http_get_json(url)
        except Exception as e:
            print(f"  [skip] {query}: {e}")
            time.sleep(0.4)
            continue

        hits = payload.get("hits") or payload.get("products") or []
        taken = 0
        for h in hits:
            if taken >= args.per_query:
                break
            code = str(h.get("code") or "").strip()
            if not code or len(code) < 8 or code in seen_barcodes:
                continue
            name = (h.get("product_name") or "").strip()
            raw_brands = h.get("brands")
            if isinstance(raw_brands, list):
                brand = str(raw_brands[0]).strip() if raw_brands else ""
            else:
                brand = (str(raw_brands or "").split(",")[0]).strip()
            raw_img = h.get("image_front_url") or h.get("image_front_small_url") or ""
            img_url = str(raw_img).strip()
            if not name or not img_url:
                continue

            nutr = h.get("nutriments") or {}
            kcal = nutr.get("energy-kcal_100g") or nutr.get("energy-kcal_value")
            sugar = nutr.get("sugars_100g")
            prot = nutr.get("proteins_100g")
            if kcal is None or sugar is None:
                continue
            try:
                kcal_f = float(kcal)
                sugar_f = float(sugar)
                prot_f = float(prot) if prot is not None else 0.0
            except (TypeError, ValueError):
                continue
            if kcal_f < 0 or kcal_f > 950 or sugar_f < 0 or sugar_f > 100 or prot_f < 0 or prot_f > 100:
                continue

            img_path = images_dir / f"{code}.jpg"
            if not img_path.exists():
                ok = download_image(img_url, img_path)
                if not ok:
                    continue

            req_tokens = make_tokens(f"{brand} {name}")
            if not req_tokens:
                continue

            sodium_g = nutr.get("sodium_100g")
            if sodium_g is None and nutr.get("salt_100g") is not None:
                try:
                    sodium_g = float(nutr["salt_100g"]) / 2.5
                except (TypeError, ValueError):
                    sodium_g = None

            entry = {
                "barcode": code,
                "brand": brand or query.split()[0],
                "canonicalName": name,
                "unit": default_unit,
                "requiredTokens": req_tokens,
                "anyOfTokens": [],
                "forbiddenTokens": [],
                "sugarPer100": round(sugar_f, 2),
                "proteinPer100": round(prot_f, 2),
                "caloriesPer100": round(kcal_f, 1),
                "fatPer100": float(nutr["fat_100g"]) if nutr.get("fat_100g") is not None else None,
                "saturatedFatPer100": float(nutr["saturated-fat_100g"]) if nutr.get("saturated-fat_100g") is not None else None,
                "carbsPer100": float(nutr["carbohydrates_100g"]) if nutr.get("carbohydrates_100g") is not None else None,
                "sodiumMgPer100": round(float(sodium_g) * 1000.0, 1) if sodium_g is not None else None,
                "fiberPer100": float(nutr["fiber_100g"]) if nutr.get("fiber_100g") is not None else None,
                "servingSizeMlOrG": None,
                "ingredientsText": ((h.get("ingredients_text") or "").strip()[:600] or None),
                "sourceNote": "Open Food Facts Global (ODbL / CC-BY-SA)",
                "localImagePath": str(img_path).replace("\\", "/"),
                "region": "global",
            }
            seen_barcodes.add(code)
            added.append(entry)
            taken += 1
        print(f"  [{taken}/{args.per_query}] {query}")
        time.sleep(0.25)

    out_global = Path("ml_pipeline/output/off_global_catalog.json")
    out_global.write_text(json.dumps(added, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Saved {len(added)} new verified global SKUs to {out_global}")

    if args.merge_into_clean and added:
        merged = existing + added
        clean_path.write_text(json.dumps(merged, indent=2, ensure_ascii=False), encoding="utf-8")
        print(f"Merged into {clean_path}: total={len(merged)} SKUs")


if __name__ == "__main__":
    main()
