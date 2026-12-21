#!/usr/bin/env python3
"""
RakLens Legal Open Food Facts Indonesia Data Fetcher (ODbL / CC-BY-SA).
Uses Python standard library only (zero external pip installs required).

Fetches Indonesian retail food & beverage products with complete nutrition per 100g/100ml
and front-of-pack product photos for:
  1. Expanding Firestore /product_catalog (off_indonesia_catalog.json)
  2. Pre-seeding the MediaPipe MobileNetV3 visual embedding index (off_images/)

Usage:
  python ml_pipeline/fetch_openfoodfacts_indonesia.py --pages 5 --download-images
"""

import argparse
import json
import os
import re
import time
import urllib.error
import urllib.parse
import urllib.request

OFF_SEARCH_URL = "https://world.openfoodfacts.org/api/v2/search"
USER_AGENT = "RakLens-MLPipeline/1.0 (https://github.com/Nademmm/RakLens)"
SIZE_REGEX = re.compile(r"(\d+(?:[.,]\d+)?)\s*(ml|l|liter|g|gr|gram|kg)\b", re.IGNORECASE)
TOKEN_REGEX = re.compile(r"[a-z0-9]{3,}")
NOISE_TOKENS = {
    "dan", "yang", "rasa", "isi", "netto", "pack", "botol", "kotak", "kaleng",
    "minuman", "makanan", "snack", "original", "indonesia", "pt", "tbk"
}


def fetch_json(url: str, timeout: int = 25, retries: int = 3) -> dict:
    last_exc = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as exc:
            last_exc = exc
            if attempt + 1 < retries:
                time.sleep(2.0 * (attempt + 1))
    raise last_exc


def parse_net_unit(quantity_text: str) -> str:
    m = SIZE_REGEX.search(quantity_text or "")
    if not m:
        return "g"
    raw_unit = m.group(2).lower()
    if raw_unit in ("ml", "l", "liter"):
        return "ml"
    return "g"


def extract_required_tokens(brand: str, name: str) -> list:
    combined = f"{brand} {name}".lower()
    combined = SIZE_REGEX.sub(" ", combined)
    tokens = []
    for tok in TOKEN_REGEX.findall(combined):
        if tok.isdigit() or tok in NOISE_TOKENS:
            continue
        if tok not in tokens:
            tokens.append(tok)
    return tokens[:4]


def safe_float(val):
    try:
        f = float(val)
        return round(f, 2) if f >= 0 else None
    except (TypeError, ValueError):
        return None


def main():
    parser = argparse.ArgumentParser(description="Fetch Open Food Facts Indonesia products legally (ODbL/CC-BY-SA).")
    parser.add_argument("--pages", type=int, default=3, help="Number of 50-item pages to fetch (default: 3)")
    parser.add_argument("--output-dir", default="ml_pipeline/output", help="Output directory")
    parser.add_argument("--download-images", action="store_true", help="Download front-of-pack CC-BY-SA images")
    parser.add_argument("--max-images", type=int, default=120, help="Max front images to download")
    args = parser.parse_args()

    os.makedirs(args.output_dir, exist_ok=True)
    img_dir = os.path.join(args.output_dir, "off_images")
    if args.download_images:
        os.makedirs(img_dir, exist_ok=True)

    fields = ",".join([
        "code", "product_name", "brands", "quantity", "nutriments",
        "ingredients_text_id", "ingredients_text", "image_front_small_url", "image_front_url"
    ])

    catalog_entries = []
    seen_barcodes = set()
    downloaded_images = 0

    for page in range(1, args.pages + 1):
        params = urllib.parse.urlencode({
            "countries_tags_en": "indonesia",
            "fields": fields,
            "sort_by": "unique_scans_n",
            "page_size": 50,
            "page": page
        })
        url = f"{OFF_SEARCH_URL}?{params}"
        print(f"[Page {page}/{args.pages}] Fetching Open Food Facts Indonesia...")
        try:
            payload = fetch_json(url)
        except Exception as exc:
            print(f"  Skipped page {page} due to network error: {exc}")
            time.sleep(1.5)
            continue

        products = payload.get("products") or []
        if not products:
            break

        for prod in products:
            barcode = str(prod.get("code") or "").strip()
            name = str(prod.get("product_name") or "").strip()
            brand = str(prod.get("brands") or "").split(",")[0].strip()
            if not barcode or barcode in seen_barcodes or len(name) < 3:
                continue

            nutr = prod.get("nutriments") or {}
            kcal = safe_float(nutr.get("energy-kcal_100g"))
            sugar = safe_float(nutr.get("sugars_100g"))
            protein = safe_float(nutr.get("proteins_100g"))
            if kcal is None or (sugar is None and protein is None):
                continue

            seen_barcodes.add(barcode)
            quantity = str(prod.get("quantity") or "").strip()
            unit = parse_net_unit(quantity)
            req_tokens = extract_required_tokens(brand, name)
            if len(req_tokens) < 2:
                continue

            canonical = name if brand.lower() in name.lower() or not brand else f"{brand} {name}"
            doc_id = f"off_{barcode}"
            image_url = prod.get("image_front_small_url") or prod.get("image_front_url") or ""
            local_image_path = None

            if args.download_images and image_url and downloaded_images < args.max_images:
                dest_img = os.path.join(img_dir, f"{barcode}.jpg")
                if not os.path.exists(dest_img):
                    try:
                        img_req = urllib.request.Request(image_url, headers={"User-Agent": USER_AGENT})
                        with urllib.request.urlopen(img_req, timeout=15) as img_resp:
                            with open(dest_img, "wb") as f_out:
                                f_out.write(img_resp.read())
                        downloaded_images += 1
                        local_image_path = dest_img
                    except Exception:
                        pass
                else:
                    local_image_path = dest_img

            sodium_g = safe_float(nutr.get("sodium_100g"))
            entry = {
                "id": doc_id,
                "barcode": barcode,
                "brand": brand,
                "canonicalName": canonical[:120],
                "unit": unit,
                "requiredTokens": req_tokens,
                "anyOfTokens": [],
                "forbiddenTokens": [],
                "sugarPer100": sugar if sugar is not None else 0.0,
                "proteinPer100": protein if protein is not None else 0.0,
                "caloriesPer100": kcal,
                "fatPer100": safe_float(nutr.get("fat_100g")),
                "saturatedFatPer100": safe_float(nutr.get("saturated-fat_100g")),
                "carbsPer100": safe_float(nutr.get("carbohydrates_100g")),
                "sodiumMgPer100": round(sodium_g * 1000.0, 1) if sodium_g is not None else None,
                "fiberPer100": safe_float(nutr.get("fiber_100g")),
                "ingredientsText": (prod.get("ingredients_text_id") or prod.get("ingredients_text") or "").strip()[:800] or None,
                "imageUrl": image_url or None,
                "localImagePath": local_image_path,
                "sourceNote": "Open Food Facts (ODbL / CC-BY-SA, world.openfoodfacts.org)"
            }
            catalog_entries.append(entry)

        # Polite rate-limit for Open Food Facts public API
        time.sleep(1.0)

    out_path = os.path.join(args.output_dir, "off_indonesia_catalog.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(catalog_entries, f, ensure_ascii=False, indent=2)

    print(f"Done! Saved {len(catalog_entries)} verified Indonesian products to {out_path}")
    if args.download_images:
        print(f"Downloaded {downloaded_images} front-of-pack images to {img_dir}")


if __name__ == "__main__":
    main()
