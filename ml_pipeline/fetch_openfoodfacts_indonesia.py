#!/usr/bin/env python3
"""
RakLens Scale-Up Legal Open Food Facts Indonesia Harvester (ODbL / CC-BY-SA).
Targets 800-1,200+ pure Indonesian retail products (strictly GS1 Indonesia `899...` barcodes
or Indonesia country tags) across 90+ popular Indomaret/Alfamart brands + 35 broad `code:899*` pages,
plus up to 900 CC-BY-SA front-of-pack product photos for pre-training on-device MobileNetV3 vectors.

Usage:
  python -u ml_pipeline/fetch_openfoodfacts_indonesia.py --download-images --max-images 900 --id-pages 35
"""

import argparse
import concurrent.futures
import json
import os
import re
import time
import urllib.parse
import urllib.request

SEARCHALICIOUS_URL = "https://search.openfoodfacts.org/search"
USER_AGENT = "RakLens-MLPipeline/2.0 (https://github.com/Nademmm/RakLens)"
SIZE_REGEX = re.compile(r"(\d+(?:[.,]\d+)?)\s*(ml|l|liter|g|gr|gram|kg)\b", re.IGNORECASE)
TOKEN_REGEX = re.compile(r"[a-z0-9]{3,}")
NOISE_TOKENS = {
    "dan", "yang", "rasa", "isi", "netto", "pack", "botol", "kotak", "kaleng",
    "minuman", "makanan", "snack", "indonesia", "pt", "tbk", "produk", "kemasan"
}

INDONESIAN_RETAIL_QUERIES = [
    # Dairy, Milk, Yogurt, Nutrition Drinks
    "ultra milk", "indomilk", "frisian flag", "bear brand", "cimory", "milo", "yakult",
    "dancow", "hilo", "ovaltine", "anlene", "entrasol", "energen", "quaker", "koko krunch",
    "greenfields", "diamond milk", "bendera", "sgm", "bebelac", "morinaga", "v-soy", "oatside",
    # Ready-to-Drink Tea, Coffee, Juice, Water, Isotonic, Soda
    "teh pucuk", "teh botol sosro", "frestea", "nu green tea", "ichitan", "floridina",
    "pocari sweat", "hydro coco", "buavita", "good day", "golda coffee", "nescafe",
    "le minerale", "aqua", "coca cola", "sprite", "fanta", "mizone", "isoplus",
    "minute maid", "pulpy", "you c1000", "adem sari", "larutan", "teh gelas", "javana",
    "kapal api", "luwak", "torabika", "indocafe", "kopiko", "sariwangi", "tong tji",
    # Instant Noodles & Staples
    "indomie", "mie sedaap", "pop mie", "sarimi", "supermi", "lemonilo", "samyang",
    "kecap bango", "sambal abc", "indofood", "sarden", "kornet", "kraft", "prochiz",
    "blue band", "bimoli", "marjan", "sirup abc", "ceres", "morin",
    # Chips, Snacks, Nuts, Biscuits, Wafers, Chocolate, Bread
    "chitato", "potabee", "kusuka", "qtela", "taro", "lays", "pringles", "cheetos",
    "piattos", "happytos", "krisbee", "chiki", "jetz", "tictac", "sukro", "garuda", "dua kelinci",
    "oreo", "beng beng", "silverqueen", "nabati", "tango", "pocky", "roma", "better",
    "malkist", "slai olai", "good time", "nextar", "regal", "biskuat", "nissin", "khong guan",
    "sari roti", "choki choki", "chocolatos", "gery", "fullo", "astor", "kalpa", "superstar",
    "kitkat", "cadbury", "delfi", "yupi", "mentos", "relaxa", "fitbar", "soyjoy", "richeese",
    # Cooking Essentials, Condiments, Drinks, Powdered Beverages, Frozen & Sausage
    "tropicana slim", "nutrisari", "pop ice", "tebs", "nipis madu", "hemaviton", "kratingdaeng",
    "milku", "real good", "kin yogurt", "heavenly blush", "biokul", "oatbits", "belvita",
    "hatari", "monde", "so nice", "kanzler", "fiesta", "champ", "sun kara", "sasa", "gulaku",
    "rose brand", "segitiga biru", "filma", "sania", "tropical", "fortune", "sunco", "saori",
    "sajiku", "kobe", "royco", "masako", "delmonte", "jawara", "indofood racik", "bumbu bamboe",
    "milo aktiv", "kopi kenangan", "tujuh kurma", "collagena", "l-men", "wrp",
    # Expanded Indonesian Minimarket Brands (Wave 2: Drinks, Snacks, Staples, Bakery, Dairy)
    "teh kotak", "teh rio", "mountea", "ale-ale", "okky", "cleo", "pristine", "club", "vit",
    "nestle pure life", "kiranti", "tolak angin", "antangin", "fayrouz", "schweppes", "a&w",
    "kopi abc", "pikopi", "neo coffee", "top coffee", "caffeino", "tuku", "starbucks",
    "toblerone", "snickers", "hello panda", "yan yan", "roma kelapa", "sari gandum", "serena",
    "danisa", "ritz", "chips ahoy", "doritos", "chuba", "pilus garuda", "mayasi", "tong garden",
    "intermie", "gaga", "nongshim", "shin ramyun", "gekikara", "burung dara", "la fonte",
    "pronash", "maya sarden", "sedaap kecap", "lee kum kee", "kikkoman", "heinz", "ajinomoto",
    "knorr", "totole", "mamasuka", "boncabe", "forvita", "palmia", "anchor", "meg cheese",
    "emina cheese", "calpico", "ensure", "diabetasol", "prenagen", "nutrilon", "chil kid",
    "lactogrow", "pediasure", "honey stars", "corn flakes", "simba", "myroti", "mr bread",
    "paroti", "aoka", "padimas", "nyam nyam", "haribo", "fox", "kis", "ricola", "halls",
    "happydent", "xylitol", "sunquick", "jasjus", "marimas", "teajus", "kepala jenggot",
    "lipton", "gunung madu", "madu tj", "madurasa", "kunci mas", "barco", "oatly", "naraya",
    "yeo", "pokka", "ito en", "oishi", "pretz", "pepero", "lotte", "meiji", "calbee",
    "tao kae noi", "so good", "belfoods", "sunny gold", "bernardi", "cedea", "minaku"
]


def fetch_json(url: str, timeout: int = 18, retries: int = 2) -> dict:
    last_exc = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as exc:
            last_exc = exc
            if attempt + 1 < retries:
                time.sleep(0.8 * (attempt + 1))
    raise last_exc


def parse_net_content(quantity_text: str):
    m = SIZE_REGEX.search(quantity_text or "")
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
    return raw_val, "g"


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


def clean_brand(raw_brands) -> str:
    if isinstance(raw_brands, list):
        parts = [str(x).split(":")[-1].strip() for x in raw_brands if str(x).strip()]
        return parts[0] if parts else ""
    text = str(raw_brands or "").split(",")[0].strip()
    if ":" in text:
        text = text.split(":")[-1].strip()
    return text


def build_front_image_url(prod: dict) -> str:
    for key in ("image_front_small_url", "image_front_url", "image_small_url", "image_url"):
        val = str(prod.get(key) or "").strip()
        if val.startswith("http"):
            return val
    return ""


def download_one_image(task):
    barcode, url, dest_path = task
    if os.path.exists(dest_path) and os.path.getsize(dest_path) > 1024:
        return barcode, dest_path
    try:
        req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
        with urllib.request.urlopen(req, timeout=12) as resp:
            data = resp.read()
        if len(data) < 1024:
            return barcode, None
        with open(dest_path, "wb") as f_out:
            f_out.write(data)
        return barcode, dest_path
    except Exception:
        return barcode, None


def main():
    parser = argparse.ArgumentParser(description="Scale-up legal Open Food Facts Indonesia harvester (ODbL/CC-BY-SA).")
    parser.add_argument("--output-dir", default="ml_pipeline/output", help="Output directory")
    parser.add_argument("--download-images", action="store_true", help="Download front-of-pack CC-BY-SA images")
    parser.add_argument("--max-images", type=int, default=900, help="Max front images to download")
    parser.add_argument("--id-pages", type=int, default=35, help="End page of 50-item GS1 Indonesia (code:899*) queries")
    parser.add_argument("--id-start-page", type=int, default=1, help="Start page for code:899* queries")
    parser.add_argument("--country-pages", type=int, default=0, help="Additional pages of countries_tags:en:indonesia")
    parser.add_argument("--skip-brand-queries", action="store_true", help="Skip per-brand queries (incremental wave)")
    args = parser.parse_args()

    os.makedirs(args.output_dir, exist_ok=True)
    img_dir = os.path.join(args.output_dir, "off_images")
    if args.download_images:
        os.makedirs(img_dir, exist_ok=True)

    catalog_entries = []
    seen_barcodes = set()
    seen_canonical = set()
    image_tasks = []

    query_plan = [] if args.skip_brand_queries else [(f"code:899* {q}", 1, 20) for q in INDONESIAN_RETAIL_QUERIES]
    for p in range(args.id_start_page, args.id_pages + 1):
        query_plan.append(("code:899*", p, 50))
    for p in range(1, args.country_pages + 1):
        query_plan.append(('countries_tags:"en:indonesia"', p, 50))

    for q_idx, (query, page_num, page_size) in enumerate(query_plan, start=1):
        params = urllib.parse.urlencode({
            "q": query,
            "page_size": page_size,
            "page": page_num
        })
        url = f"{SEARCHALICIOUS_URL}?{params}"
        try:
            payload = fetch_json(url)
        except Exception as exc:
            print(f"  [{q_idx}/{len(query_plan)}] Skipped '{query}' p{page_num}: {exc}")
            continue

        products = payload.get("hits") or []
        added_here = 0
        for prod in products:
            barcode = str(prod.get("code") or "").strip()
            name = str(prod.get("product_name") or "").strip()
            brand = clean_brand(prod.get("brands"))
            if not barcode or barcode in seen_barcodes or len(name) < 3:
                continue

            countries = [str(c).lower() for c in (prod.get("countries") or [])]
            is_valid_id_barcode = barcode.isdigit() and 12 <= len(barcode) <= 14 and barcode.startswith("899")
            is_id_country = any("indonesia" in c for c in countries)
            if not (is_valid_id_barcode or is_id_country):
                continue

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

            quantity = str(prod.get("quantity") or "").strip()
            net_val, unit = parse_net_content(quantity if quantity else name)
            req_tokens = extract_required_tokens(brand, name)
            if len(req_tokens) < 2:
                continue

            canonical = name if (not brand or brand.lower() in name.lower()) else f"{brand} {name}"
            norm_canon = re.sub(r"[^a-z0-9]", "", canonical.lower())
            if norm_canon in seen_canonical:
                continue

            seen_barcodes.add(barcode)
            seen_canonical.add(norm_canon)
            image_url = build_front_image_url(prod)

            sodium_g = safe_float(nutr.get("sodium_100g"))
            entry = {
                "id": f"off_{barcode}",
                "barcode": barcode,
                "brand": brand,
                "canonicalName": canonical[:120],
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
                "sourceNote": "Open Food Facts Indonesia (ODbL / CC-BY-SA, world.openfoodfacts.org)"
            }
            catalog_entries.append(entry)
            added_here += 1

            if args.download_images and image_url and len(image_tasks) < args.max_images:
                dest_img = os.path.join(img_dir, f"{barcode}.jpg")
                image_tasks.append((barcode, image_url, dest_img))

        if q_idx % 10 == 0 or added_here >= 5 or q_idx == len(query_plan):
            print(f"  [{q_idx}/{len(query_plan)}] '{query}' p{page_num} -> +{added_here} SKUs (total={len(catalog_entries)}, img_queue={len(image_tasks)})")
        time.sleep(0.10)

    if args.download_images and image_tasks:
        print(f"Downloading {len(image_tasks)} CC-BY-SA front-of-pack images (10 polite workers)...")
        by_barcode = {e["barcode"]: e for e in catalog_entries}
        downloaded = 0
        with concurrent.futures.ThreadPoolExecutor(max_workers=10) as pool:
            for barcode, saved_path in pool.map(download_one_image, image_tasks):
                if saved_path:
                    by_barcode[barcode]["localImagePath"] = saved_path
                    downloaded += 1
        print(f"Downloaded {downloaded}/{len(image_tasks)} front-of-pack images.")

    out_path = os.path.join(args.output_dir, "off_indonesia_catalog.json")
    # Merge with any previously saved catalog entries so we monotonically grow coverage
    if os.path.exists(out_path):
        try:
            with open(out_path, "r", encoding="utf-8") as prev_f:
                prev_entries = json.load(prev_f)
            existing_barcodes = {str(e.get("barcode")) for e in catalog_entries}
            existing_canon = {re.sub(r"[^a-z0-9]", "", str(e.get("canonicalName", "")).lower()) for e in catalog_entries}
            preserved = 0
            for prev in prev_entries:
                bc = str(prev.get("barcode") or "")
                nc = re.sub(r"[^a-z0-9]", "", str(prev.get("canonicalName", "")).lower())
                if bc and bc not in existing_barcodes and nc not in existing_canon:
                    if prev.get("localImagePath") and not os.path.exists(prev["localImagePath"]):
                        prev["localImagePath"] = None
                    catalog_entries.append(prev)
                    existing_barcodes.add(bc)
                    existing_canon.add(nc)
                    preserved += 1
            if preserved > 0:
                print(f"Preserved {preserved} previously harvested SKUs during incremental merge.")
        except Exception as exc:
            print(f"Warning: could not merge previous catalog: {exc}")

    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(catalog_entries, f, ensure_ascii=False, indent=2)

    print(f"Done! Saved {len(catalog_entries)} verified pure-Indonesian products to {out_path}")


if __name__ == "__main__":
    main()
