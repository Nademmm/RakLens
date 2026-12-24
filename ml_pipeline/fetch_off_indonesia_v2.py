#!/usr/bin/env python3
"""
RakLens v6 Legal Multi-Source Indonesian Retail Harvester (ODbL / CC-BY-SA).

Fetches and incrementally merges three verified Open Food Facts ecosystem sources:
1. Open Food Facts Indonesia (`id.openfoodfacts.org/api/v2/search?countries_tags_en=indonesia`,
   across popularity, recency, and Indonesian minimarket category slices, keeping every query <= 10 pages).
2. Open Beauty Facts Indonesia (`world.openbeautyfacts.org/api/v2/search?countries_tags_en=indonesia`)
   for Indonesian personal care, oral care, and skincare non-food SKUs.
3. Open Products Facts Indonesia (`world.openproductsfacts.org/api/v2/search?countries_tags_en=indonesia`)
   for Indonesian household, detergent, and sanitary non-food SKUs.

Preserves all existing `ml_pipeline/output/off_indonesia_catalog.json` `899*` SKUs monotonically
and downloads crisp `.400.jpg` front-of-pack images politely in parallel.
"""

import argparse
import concurrent.futures
import json
import os
import re
import time
import urllib.parse
import urllib.request

USER_AGENT = "RakLens-MLPipeline/3.0 (https://github.com/Nademmm/RakLens)"
SIZE_REGEX = re.compile(r"(\d+(?:[.,]\d+)?)\s*(ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|roll|rol|gulung|pcs|sachet|buah)\b", re.IGNORECASE)
MULTIPACK_REGEX = re.compile(r"\b([2-9]|[12]\d)\s*[xX×]\s*(\d+(?:[.,]\d+)?)\s*(ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|roll|rol|gulung|pcs|sachet)\b", re.IGNORECASE)
TOKEN_REGEX = re.compile(r"[a-z0-9]{2,}")
NOISE_TOKENS = {
    "dan", "yang", "rasa", "isi", "netto", "pack", "botol", "kotak", "kaleng",
    "minuman", "makanan", "snack", "indonesia", "pt", "tbk", "produk", "kemasan"
}


def fetch_json(url: str, timeout: int = 20, retries: int = 3) -> dict:
    last_exc = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as exc:
            last_exc = exc
            if attempt + 1 < retries:
                time.sleep(1.0 * (attempt + 1))
    raise last_exc


def safe_float(val):
    try:
        f = float(val)
        return round(f, 2) if f >= 0 else None
    except (TypeError, ValueError):
        return None


def parse_net_content(quantity_text: str):
    txt = quantity_text or ""
    mp = MULTIPACK_REGEX.search(txt)
    if mp:
        cnt = int(mp.group(1))
        raw_val = safe_float(mp.group(2).replace(",", "."))
        raw_unit = mp.group(3).lower()
        if raw_val and raw_val > 0:
            if raw_unit in ("l", "liter"):
                return cnt * (raw_val * 1000.0 if raw_val < 25.0 else raw_val), "ml"
            if raw_unit == "ml":
                return cnt * raw_val, "ml"
            if raw_unit == "kg":
                return cnt * (raw_val * 1000.0 if raw_val < 25.0 else raw_val), "g"
            if raw_unit in ("lembar", "lbr", "sheet", "sheets"):
                return cnt * raw_val, "lembar"
            if raw_unit in ("roll", "rol", "gulung"):
                return cnt * raw_val, "roll"
            if raw_unit in ("pcs", "sachet"):
                return cnt * raw_val, "pcs"
            return cnt * raw_val, "g"

    m = SIZE_REGEX.search(txt)
    if not m:
        return None, "g"
    raw_val = safe_float(m.group(1).replace(",", "."))
    raw_unit = m.group(2).lower()
    if raw_val is None or raw_val <= 0:
        return None, "g"
    if raw_unit in ("l", "liter"):
        return (raw_val * 1000.0 if raw_val < 25.0 else raw_val), "ml"
    if raw_unit == "ml":
        return raw_val, "ml"
    if raw_unit == "kg":
        return (raw_val * 1000.0 if raw_val < 25.0 else raw_val), "g"
    if raw_unit in ("lembar", "lbr", "sheet", "sheets"):
        return raw_val, "lembar"
    if raw_unit in ("roll", "rol", "gulung"):
        return raw_val, "roll"
    if raw_unit in ("pcs", "sachet", "buah"):
        return raw_val, "pcs"
    return raw_val, "g"


def clean_brand(raw_brands) -> str:
    if isinstance(raw_brands, list):
        parts = [str(x).split(":")[-1].strip() for x in raw_brands if str(x).strip()]
        return parts[0] if parts else ""
    text = str(raw_brands or "").split(",")[0].strip()
    if ":" in text:
        text = text.split(":")[-1].strip()
    return text


def extract_required_tokens(brand: str, name: str) -> list:
    combined = SIZE_REGEX.sub(" ", f"{brand} {name}".lower())
    tokens = []
    for tok in TOKEN_REGEX.findall(combined):
        if tok.isdigit() or tok in NOISE_TOKENS:
            continue
        if tok not in tokens:
            tokens.append(tok)
    return tokens[:5]


def normalize_front_url(url: str) -> str:
    u = (url or "").strip()
    if not u:
        return ""
    return u.replace(".200.jpg", ".400.jpg").replace(".100.jpg", ".400.jpg")


def download_one_image(task):
    barcode, url, dest_path = task
    if os.path.exists(dest_path) and os.path.getsize(dest_path) > 2048:
        return barcode, dest_path
    for candidate_url in (normalize_front_url(url), url):
        try:
            req = urllib.request.Request(candidate_url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=12) as resp:
                data = resp.read()
            if len(data) >= 1500:
                with open(dest_path, "wb") as f_out:
                    f_out.write(data)
                return barcode, dest_path
        except Exception:
            continue
    return barcode, None


def harvest_source(
    host: str,
    category: str,
    max_pages: int,
    page_size: int,
    seen_barcodes: set,
    seen_canon: set,
    img_dir: str,
    max_new_images: int,
    sort_by: str = "unique_scans_n",
    extra_params: dict = None,
    label: str = ""
):
    fields = "code,product_name,product_name_id,brands,quantity,nutriments,ingredients_text,ingredients_text_id,image_front_url"
    entries = []
    image_tasks = []
    tag = label or host

    for page in range(1, min(max_pages, 10) + 1):
        query_dict = {
            "sort_by": sort_by,
            "page_size": page_size,
            "page": page,
            "fields": fields
        }
        if not (extra_params and extra_params.get("_global")):
            query_dict["countries_tags_en"] = "indonesia"
        if extra_params:
            for k, v in extra_params.items():
                if not str(k).startswith("_"):
                    query_dict[k] = v
        params = urllib.parse.urlencode(query_dict)
        url = f"{host}/api/v2/search?{params}"
        try:
            payload = fetch_json(url)
        except Exception as exc:
            print(f"  [{tag}] p{page} stopped: {exc}")
            break

        products = payload.get("products") or []
        if not products:
            break

        added = 0
        for prod in products:
            barcode = str(prod.get("code") or "").strip()
            if not barcode or not barcode.isdigit() or len(barcode) < 8 or barcode in seen_barcodes:
                continue

            name = str(prod.get("product_name_id") or prod.get("product_name") or "").strip()
            if len(name) < 3:
                continue
            brand = clean_brand(prod.get("brands"))
            canonical = name if (not brand or brand.lower() in name.lower()) else f"{brand} {name}"
            norm_canon = re.sub(r"[^a-z0-9]", "", canonical.lower())
            if len(norm_canon) < 3 or norm_canon in seen_canon:
                continue

            req_tokens = extract_required_tokens(brand, name)
            if len(req_tokens) < 2:
                continue

            quantity = str(prod.get("quantity") or "").strip()
            net_val, unit = parse_net_content(quantity if quantity else name)
            image_url = normalize_front_url(prod.get("image_front_url") or "")

            if category == "FOOD_BEVERAGE":
                nutr = prod.get("nutriments") or {}
                kcal = safe_float(nutr.get("energy-kcal_100g"))
                if kcal is None:
                    kcal = safe_float(nutr.get("energy-kcal_value"))
                sugar = safe_float(nutr.get("sugars_100g"))
                protein = safe_float(nutr.get("proteins_100g"))
                if kcal is None or (sugar is None and protein is None):
                    continue
                if kcal > 950.0 or (sugar is not None and sugar > 100.0) or (protein is not None and protein > 100.0):
                    continue
                sodium_g = safe_float(nutr.get("sodium_100g"))
                entry = {
                    "id": f"off_{barcode}",
                    "barcode": barcode,
                    "brand": brand,
                    "canonicalName": canonical[:120],
                    "category": "FOOD_BEVERAGE",
                    "unit": unit,
                    "defaultNetValue": net_val if net_val is not None else (250.0 if unit == "ml" else 100.0),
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
                    "ingredientsText": (prod.get("ingredients_text_id") or prod.get("ingredients_text") or "").strip()[:450] or None,
                    "imageUrl": image_url or None,
                    "localImagePath": None,
                    "sourceNote": "Open Food Facts Indonesia (ODbL / CC-BY-SA, id.openfoodfacts.org)"
                }
            else:
                entry = {
                    "id": f"onf_{barcode}",
                    "barcode": barcode,
                    "brand": brand,
                    "canonicalName": canonical[:120],
                    "category": "NON_FOOD",
                    "unit": unit if net_val is not None else "ml",
                    "defaultNetValue": net_val if net_val is not None else 200.0,
                    "requiredTokens": req_tokens,
                    "anyOfTokens": [],
                    "forbiddenTokens": [],
                    "sugarPer100": 0.0,
                    "proteinPer100": 0.0,
                    "caloriesPer100": 0.0,
                    "imageUrl": image_url or None,
                    "localImagePath": None,
                    "sourceNote": f"Open Beauty/Products Facts Indonesia (ODbL / CC-BY-SA, {host})"
                }

            seen_barcodes.add(barcode)
            seen_canon.add(norm_canon)
            entries.append(entry)
            added += 1

            if image_url and len(image_tasks) < max_new_images:
                dest_img = os.path.join(img_dir, f"{barcode}.jpg")
                image_tasks.append((barcode, image_url, dest_img))

        if page == min(max_pages, 10) or added >= 25:
            print(f"  [{tag}] p{page}/{min(max_pages, 10)} -> +{added} SKUs (subtotal={len(entries)}, imgs={len(image_tasks)})")
        if len(products) < page_size:
            break
        time.sleep(0.25)

    return entries, image_tasks


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", default="ml_pipeline/output/off_indonesia_catalog.json")
    parser.add_argument("--img-dir", default="ml_pipeline/output/off_images")
    parser.add_argument("--max-new-images", type=int, default=2200)
    parser.add_argument("--skip-food", action="store_true", help="Skip OFF food slices and harvest Non-Food/PetFood only")
    parser.add_argument("--global-pages", type=int, default=0, help="Pages of popular global Food/Beauty/Products SKUs to include")
    args = parser.parse_args()

    os.makedirs(args.img_dir, exist_ok=True)
    existing = []
    if os.path.exists(args.catalog):
        with open(args.catalog, "r", encoding="utf-8") as f:
            existing = json.load(f)

    for item in existing:
        if "category" not in item:
            item["category"] = "FOOD_BEVERAGE"

    seen_barcodes = {str(x.get("barcode") or "") for x in existing}
    seen_canon = {re.sub(r"[^a-z0-9]", "", str(x.get("canonicalName") or "").lower()) for x in existing}
    print(f"Loaded {len(existing)} existing SKUs as baseline.")

    new_food = []
    food_imgs = []
    if not args.skip_food:
        print("\n1) Harvesting Open Food Facts Indonesia (countries_tags_en=indonesia across popularity, recency & minimarket categories)...")
        food_slices = [
            ("popular", "unique_scans_n", 10, None),
            ("recent", "last_modified_t", 10, None),
            ("beverages", "unique_scans_n", 5, {"categories_tags_en": "beverages"}),
            ("snacks", "unique_scans_n", 5, {"categories_tags_en": "snacks"}),
            ("dairies", "unique_scans_n", 5, {"categories_tags_en": "dairies"}),
            ("noodles", "unique_scans_n", 4, {"categories_tags_en": "noodles"}),
            ("biscuits", "unique_scans_n", 4, {"categories_tags_en": "biscuits-and-cakes"}),
            ("teas", "unique_scans_n", 3, {"categories_tags_en": "teas"}),
            ("coffees", "unique_scans_n", 3, {"categories_tags_en": "coffees"}),
            ("chocolates", "unique_scans_n", 3, {"categories_tags_en": "chocolates"}),
            ("sauces", "unique_scans_n", 3, {"categories_tags_en": "sauces"}),
            ("breakfasts", "unique_scans_n", 3, {"categories_tags_en": "breakfasts"}),
        ]
        for sl_name, sort_by, pages, extra in food_slices:
            rem_imgs = max(0, args.max_new_images - len(food_imgs))
            sl_entries, sl_imgs = harvest_source(
                host="https://id.openfoodfacts.org",
                category="FOOD_BEVERAGE",
                max_pages=pages,
                page_size=100,
                seen_barcodes=seen_barcodes,
                seen_canon=seen_canon,
                img_dir=args.img_dir,
                max_new_images=rem_imgs,
                sort_by=sort_by,
                extra_params=extra,
                label=f"OFF:{sl_name}"
            )
            new_food.extend(sl_entries)
            food_imgs.extend(sl_imgs)

    print("\n2) Harvesting Open Beauty Facts Indonesia (non-food personal care/skincare)...")
    new_beauty, beauty_imgs = harvest_source(
        host="https://world.openbeautyfacts.org",
        category="NON_FOOD",
        max_pages=6,
        page_size=100,
        seen_barcodes=seen_barcodes,
        seen_canon=seen_canon,
        img_dir=args.img_dir,
        max_new_images=600,
        label="OpenBeauty"
    )

    print("\n3) Harvesting Open Products Facts Indonesia (non-food household/cleaning)...")
    new_products, prod_imgs = harvest_source(
        host="https://world.openproductsfacts.org",
        category="NON_FOOD",
        max_pages=4,
        page_size=100,
        seen_barcodes=seen_barcodes,
        seen_canon=seen_canon,
        img_dir=args.img_dir,
        max_new_images=400,
        label="OpenProducts"
    )

    print("\n4) Harvesting Open Pet Food Facts Indonesia (non-food pet care: Whiskas, Me-O, Royal Canin, Pedigree)...")
    new_pet, pet_imgs = harvest_source(
        host="https://world.openpetfoodfacts.org",
        category="NON_FOOD",
        max_pages=6,
        page_size=100,
        seen_barcodes=seen_barcodes,
        seen_canon=seen_canon,
        img_dir=args.img_dir,
        max_new_images=500,
        label="OpenPetFood"
    )

    new_global_food = []
    new_global_nf = []
    global_imgs = []
    if args.global_pages > 0:
        print(f"\n5) Harvesting top popular International SKUs ({args.global_pages} pages Food + Beauty + Products, ODbL)...")
        gf, gf_imgs = harvest_source(
            host="https://world.openfoodfacts.org",
            category="FOOD_BEVERAGE",
            max_pages=args.global_pages,
            page_size=100,
            seen_barcodes=seen_barcodes,
            seen_canon=seen_canon,
            img_dir=args.img_dir,
            max_new_images=min(600, args.max_new_images),
            extra_params={"_global": True},
            label="GlobalFood"
        )
        new_global_food.extend(gf)
        global_imgs.extend(gf_imgs)

        gb, gb_imgs = harvest_source(
            host="https://world.openbeautyfacts.org",
            category="NON_FOOD",
            max_pages=min(3, args.global_pages),
            page_size=100,
            seen_barcodes=seen_barcodes,
            seen_canon=seen_canon,
            img_dir=args.img_dir,
            max_new_images=250,
            extra_params={"_global": True},
            label="GlobalBeauty"
        )
        new_global_nf.extend(gb)
        global_imgs.extend(gb_imgs)

        gp, gp_imgs = harvest_source(
            host="https://world.openproductsfacts.org",
            category="NON_FOOD",
            max_pages=min(2, args.global_pages),
            page_size=100,
            seen_barcodes=seen_barcodes,
            seen_canon=seen_canon,
            img_dir=args.img_dir,
            max_new_images=150,
            extra_params={"_global": True},
            label="GlobalProducts"
        )
        new_global_nf.extend(gp)
        global_imgs.extend(gp_imgs)

    all_new = new_food + new_beauty + new_products + new_pet + new_global_food + new_global_nf
    all_img_tasks = food_imgs + beauty_imgs + prod_imgs + pet_imgs + global_imgs
    print(f"\nDownloading {len(all_img_tasks)} crisp .400.jpg front-of-pack images (12 workers)...")
    by_barcode = {e["barcode"]: e for e in all_new}
    dl_ok = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        for bc, saved_path in pool.map(download_one_image, all_img_tasks):
            if saved_path and bc in by_barcode:
                by_barcode[bc]["localImagePath"] = saved_path
                dl_ok += 1
    print(f"Downloaded {dl_ok}/{len(all_img_tasks)} new front-of-pack images.")

    merged = existing + all_new
    with open(args.catalog, "w", encoding="utf-8") as f:
        json.dump(merged, f, ensure_ascii=False, indent=2)

    food_cnt = sum(1 for x in merged if x.get("category") != "NON_FOOD")
    nf_cnt = sum(1 for x in merged if x.get("category") == "NON_FOOD")
    print(f"\n=== Multi-Source Harvest Complete ===")
    print(f"New Food SKUs added:     {len(new_food)}")
    print(f"New Non-Food SKUs added: {len(new_beauty) + len(new_products) + len(new_pet)} (Beauty={len(new_beauty)}, Products={len(new_products)}, PetFood={len(new_pet)})")
    print(f"Total merged catalog:    {len(merged)} SKUs (Food={food_cnt}, Non-Food={nf_cnt})")


if __name__ == "__main__":
    main()
