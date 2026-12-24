#!/usr/bin/env python3
"""
RakLens Phase 1: Dataset Sanitizer, Unit Normalizer, Physics Validator & Auto-Forbidder.

Cleans `ml_pipeline/output/off_indonesia_catalog.json` and `ml_pipeline/output/off_images/`:
1. Filters out corrupt, tiny (< 100px), blank, or text-only nutrition-table back-label photos.
2. Fixes 400+ liquid beverage entries mislabeled with unit="g" -> unit="ml".
3. Rejects entries with physically impossible nutrition (e.g. sugar*4 + protein*4 >> kcal*1.25 + 20).
4. Fills missing `brand` fields and upgrades weak token sets so Indonesian brands never collide.
5. Auto-generates `forbiddenTokens` across same-brand sibling SKUs (e.g. Goreng vs Soto vs Rendang)
   so text/OCR catalog matching strictly blocks cross-variant swaps.

Outputs:
  - ml_pipeline/output/off_indonesia_catalog_clean.json
"""

import concurrent.futures
import json
import os
import re
import urllib.request
from collections import defaultdict
import cv2
import numpy as np

CATALOG_IN = "ml_pipeline/output/off_indonesia_catalog.json"
CATALOG_OUT = "ml_pipeline/output/off_indonesia_catalog_clean.json"
USER_AGENT = "RakLens-MLSanitizer/1.0 (https://github.com/Nademmm/RakLens)"


def upgrade_tiny_images_to_400(raw_catalog: list) -> int:
    """Upgrades any tiny (< 100px) downloaded `.200.jpg` thumbnail to `.400.jpg` when available."""
    tasks = []
    for entry in raw_catalog:
        path = entry.get("localImagePath")
        url = entry.get("imageUrl") or ""
        if not path or not os.path.exists(path) or ".200.jpg" not in url:
            continue
        im = cv2.imread(path)
        if im is not None and min(im.shape[:2]) >= 100:
            continue
        tasks.append((entry, path, url.replace(".200.jpg", ".400.jpg")))
    if not tasks:
        return 0

    upgraded = 0

    def fetch_upgrade(task):
        entry, path, hi_url = task
        try:
            req = urllib.request.Request(hi_url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=10) as resp:
                data = resp.read()
            if len(data) > 2048:
                with open(path, "wb") as f_out:
                    f_out.write(data)
                entry["imageUrl"] = hi_url
                return 1
        except Exception:
            pass
        return 0

    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        for res in pool.map(fetch_upgrade, tasks):
            upgraded += res
    return upgraded

DRINK_INCLUDE_KEYWORDS = {
    "susu", "milk", "uht", "teh", "tea", "kopi", "coffee", "latte", "cappuccino",
    "jus", "juice", "minuman", "air mineral", "mineral water", "soda", "cola",
    "fanta", "sprite", "isotonic", "isotonik", "pocari", "yogurt", "yoghurt",
    "yakult", "sirup", "syrup", "larutan", "adem sari", "floridina", "ultra milk",
    "indomilk", "frisian flag", "greenfields", "cimory", "buavita", "hydro coco",
    "mizone", "isoplus", "ichitan", "frestea", "sosro", "pucuk", "nescafe",
    "golda", "good day", "oatside", "v-soy", "calpico", "fayrouz", "schweppes",
    "tebs", "nutrisari cair", "c1000", "you c", "kratingdaeng", "hemaviton"
}

DRINK_EXCLUDE_KEYWORDS = {
    "bubuk", "powder", "serbuk", "sachet", "biskuit", "biscuit", "wafer", "cokelat batang",
    "coklat batang", "permen", "candy", "gula", "kental manis kaleng", "susu bubuk",
    "creamer", "krimer", "celup", "daun teh", "kopi biji", "ground coffee", "roti", "kue",
    "keripik", "chips", "mie", "sereal", "cereal", "oat", "pudding", "agar", "jelly",
    "ice cream", "es krim"
}

FLAVOR_MARKERS = {
    "cokelat", "coklat", "chocolate", "choco", "dark", "stroberi", "strawberry",
    "vanila", "vanilla", "karamel", "caramel", "original", "plain", "keju", "cheese",
    "velvet", "sapi", "beef", "bbq", "ayam", "chicken", "goreng", "kuah", "rebus",
    "rendang", "soto", "kari", "curry", "seafood", "jagung", "corn", "pedas", "spicy",
    "balado", "seaweed", "nori", "matcha", "taro", "moka", "mocha", "kopi", "coffee",
    "almond", "cashew", "mede", "peanut", "kacang", "lemon", "jeruk", "orange",
    "nipis", "lime", "leci", "lychee", "mangga", "mango", "apel", "apple", "anggur",
    "grape", "jambu", "guava", "markisa", "pisang", "banana", "melon", "kelapa",
    "coconut", "pandan", "melati", "jasmine", "madu", "honey", "low", "fat", "skim",
    "zero", "tawar", "less", "aren", "hazelnut", "blueberry", "blackcurrant", "mint"
}

KNOWN_BRANDS = [
    "ultra milk", "frisian flag", "bear brand", "greenfields", "indomilk", "cimory",
    "pocari sweat", "hydro coco", "teh pucuk", "teh botol sosro", "teh kotak",
    "frestea", "nu green tea", "ichitan", "floridina", "buavita", "good day",
    "golda coffee", "nescafe", "kopi kenangan", "kapal api", "torabika", "kopiko",
    "le minerale", "coca cola", "coca-cola", "sprite", "fanta", "mizone", "isoplus",
    "minute maid", "yakult", "milo", "ovaltine", "dancow", "hilo", "anlene",
    "entrasol", "energen", "quaker", "koko krunch", "oatside", "v-soy", "indomie",
    "mie sedaap", "pop mie", "sarimi", "supermi", "lemonilo", "samyang", "nongshim",
    "chitato", "potabee", "kusuka", "qtela", "taro", "lays", "pringles", "cheetos",
    "piattos", "happytos", "krisbee", "chiki", "jetz", "tictac", "sukro", "garuda",
    "dua kelinci", "oreo", "beng beng", "silverqueen", "nabati", "richeese", "tango",
    "pocky", "roma", "malkist", "slai olai", "good time", "nextar", "regal",
    "biskuat", "nissin", "khong guan", "sari roti", "choki choki", "chocolatos",
    "gery", "fullo", "astor", "kalpa", "superstar", "kitkat", "cadbury", "delfi",
    "yupi", "mentos", "relaxa", "fitbar", "soyjoy", "tropicana slim", "nutrisari",
    "bango", "sambal abc", "indofood", "kraft", "prochiz", "blue band", "bimoli",
    "sania", "tropical", "sunco", "marjan", "ceres", "morin", "kanzler", "so good",
    "fiesta", "champ", "you c1000", "adem sari", "tolak angin", "antangin", "sasa",
    "royco", "masako", "saori", "sajiku", "kobe", "boncabe", "hello panda", "danisa",
    "pokka", "ito en", "tao kae noi", "toblerone", "snickers", "haribo", "cleo", "aqua"
]

TOKEN_NOISE = {
    "dan", "yang", "rasa", "isi", "netto", "pack", "botol", "kotak", "kaleng",
    "minuman", "makanan", "snack", "indonesia", "pt", "tbk", "produk", "kemasan"
}


def inspect_image_quality(img_path: str):
    """Returns (is_clean, reason, hsv12_list_or_none)."""
    if not img_path or not os.path.exists(img_path):
        return False, "missing", None
    img = cv2.imread(img_path)
    if img is None:
        return False, "unreadable", None
    h, w = img.shape[:2]
    if min(w, h) < 100:
        return False, f"tiny({w}x{h})", None
    if max(w, h) / max(1, min(w, h)) > 4.2:
        return False, f"extreme_aspect({w}x{h})", None

    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    std_val = float(np.std(gray))
    if std_val < 14.0:
        return False, f"blank_low_contrast({std_val:.1f})", None

    hsv = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
    mean_sat = float(np.mean(hsv[:, :, 1]))
    # Detect plain grayscale/black-white back-of-pack nutrition tables or barcode closeups:
    # very low saturation (< 20) combined with sharp dense horizontal/vertical text edges.
    edges = cv2.Canny(gray, 90, 200)
    edge_density = float(np.mean(edges > 0))
    if mean_sat < 18.0 and edge_density > 0.14:
        return False, f"likely_back_label_text(sat={mean_sat:.1f},edge={edge_density:.2f})", None

    # Compute compact 12-bin center-weighted HSV color signature:
    # 8 Hue bins (weighted by saturation) + 2 Saturation brightness/neutrality cues + 2 Value bands
    cy1, cy2 = int(h * 0.12), int(h * 0.88)
    cx1, cx2 = int(w * 0.12), int(w * 0.88)
    core_hsv = hsv[cy1:cy2, cx1:cx2]
    h_vals = core_hsv[:, :, 0].astype(np.float32)  # 0..179
    s_vals = core_hsv[:, :, 1].astype(np.float32) / 255.0
    v_vals = core_hsv[:, :, 2].astype(np.float32) / 255.0

    bins = np.zeros(12, dtype=np.float32)
    h_bin = np.clip((h_vals / 180.0 * 8.0).astype(np.int32), 0, 7)
    chrom_mask = (s_vals > 0.22) & (v_vals > 0.18)
    for b in range(8):
        bins[b] = float(np.sum((h_bin == b) & chrom_mask))
    bins[8] = float(np.sum((s_vals <= 0.22) & (v_vals >= 0.72)))   # crisp white/silver background
    bins[9] = float(np.sum((s_vals <= 0.25) & (v_vals <= 0.28)))   # dark/black pack
    bins[10] = float(np.sum(v_vals >= 0.65))                       # bright tone ratio
    bins[11] = float(np.sum(s_vals >= 0.45))                       # vividness ratio

    total_px = max(1.0, float(core_hsv.shape[0] * core_hsv.shape[1]))
    bins = bins / total_px
    norm = float(np.linalg.norm(bins))
    if norm > 1e-6:
        bins = bins / norm
    hsv12 = [int(round(float(x) * 255.0)) for x in bins]
    return True, "ok", hsv12


def is_liquid_beverage(canonical_name: str, unit: str) -> bool:
    if unit == "ml":
        return True
    low = canonical_name.lower()
    if any(bad in low for bad in DRINK_EXCLUDE_KEYWORDS):
        return False
    return any(good in low for good in DRINK_INCLUDE_KEYWORDS)


def infer_brand(brand: str, canonical_name: str) -> str:
    b = (brand or "").strip()
    if b and len(b) >= 2 and b.lower() not in {"none", "null", "unknown"}:
        return b
    low = canonical_name.lower()
    for known in KNOWN_BRANDS:
        if known in low:
            return known.title()
    words = [w for w in re.split(r"[\s\-/]+", canonical_name.strip()) if len(w) >= 2 and not w.isdigit()]
    if words:
        return words[0][:40]
    return ""


def is_nutrition_physically_valid(sugar: float, protein: float, kcal: float) -> bool:
    if kcal < 0 or sugar < 0 or protein < 0:
        return False
    if kcal > 950.0 or sugar > 100.0 or protein > 100.0:
        return False
    macro_kcal = sugar * 4.0 + protein * 4.0
    if macro_kcal > (kcal * 1.25 + 22.0):
        return False
    if sugar >= 5.0 and kcal < 12.0:
        return False
    return True


def main():
    with open(CATALOG_IN, "r", encoding="utf-8") as f:
        raw_catalog = json.load(f)

    upgraded_cnt = upgrade_tiny_images_to_400(raw_catalog)
    if upgraded_cnt > 0:
        print(f"Upgraded {upgraded_cnt} tiny .200.jpg thumbnails to crisp .400.jpg images!")
        with open(CATALOG_IN, "w", encoding="utf-8") as f:
            json.dump(raw_catalog, f, ensure_ascii=False, indent=2)

    clean_entries = []
    rejected_nutrition = 0
    fixed_drink_units = 0
    filled_brands = 0
    quarantined_images = defaultdict(int)

    for entry in raw_catalog:
        category = str(entry.get("category") or "FOOD_BEVERAGE").strip().upper()
        if category != "NON_FOOD":
            category = "FOOD_BEVERAGE"
            sugar = float(entry.get("sugarPer100", 0.0) or 0.0)
            protein = float(entry.get("proteinPer100", 0.0) or 0.0)
            kcal = float(entry.get("caloriesPer100", 0.0) or 0.0)
            if not is_nutrition_physically_valid(sugar, protein, kcal):
                rejected_nutrition += 1
                continue

        item = dict(entry)
        item["category"] = category
        name = str(item.get("canonicalName") or "").strip()
        if len(name) < 3:
            continue

        # Fix mislabeled liquid beverage unit g -> ml (Food & Beverage only)
        orig_unit = item.get("unit", "g")
        if category == "FOOD_BEVERAGE" and orig_unit == "g" and is_liquid_beverage(name, orig_unit):
            item["unit"] = "ml"
            fixed_drink_units += 1
        elif category == "NON_FOOD":
            item["sugarPer100"] = 0.0
            item["proteinPer100"] = 0.0
            item["caloriesPer100"] = 0.0

        # Fill missing brand
        new_brand = infer_brand(item.get("brand", ""), name)
        if new_brand and not (item.get("brand") or "").strip():
            filled_brands += 1
        item["brand"] = new_brand

        # Rebuild clean requiredTokens
        combined_text = re.sub(r"\b\d+(?:[.,]\d+)?\s*(?:ml|l|liter|g|gr|gram|kg)\b", " ", f"{new_brand} {name}".lower())
        toks = []
        for t in re.findall(r"[a-z0-9]{2,}", combined_text):
            if t.isdigit() or t in TOKEN_NOISE:
                continue
            if t not in toks:
                toks.append(t)
        if len(toks) < 2:
            continue
        item["requiredTokens"] = toks[:5]

        # Inspect & clean local image
        img_path = item.get("localImagePath")
        if img_path:
            ok, reason, hsv12 = inspect_image_quality(img_path)
            if ok and hsv12 is not None:
                item["hsv12"] = hsv12
            else:
                quarantined_images[reason.split("(")[0]] += 1
                item["localImagePath"] = None
                item.pop("hsv12", None)

        clean_entries.append(item)

    # Auto-generate forbiddenTokens among sibling SKUs sharing the same brand
    by_brand = defaultdict(list)
    for idx, item in enumerate(clean_entries):
        b_key = re.sub(r"[^a-z0-9]", "", (item.get("brand") or "").lower())
        if len(b_key) >= 3:
            by_brand[b_key].append(idx)

    siblings_forbid_added = 0
    for b_key, idxs in by_brand.items():
        if len(idxs) < 2:
            continue
        sku_flavors = {}
        all_brand_flavors = set()
        for idx in idxs:
            tok_set = set(re.findall(r"[a-z0-9]{3,}", clean_entries[idx]["canonicalName"].lower()))
            flvs = tok_set & FLAVOR_MARKERS
            sku_flavors[idx] = flvs
            all_brand_flavors |= flvs
        for idx in idxs:
            own = sku_flavors[idx]
            if not own:
                continue
            forbid = sorted(all_brand_flavors - own)[:12]
            if forbid:
                clean_entries[idx]["forbiddenTokens"] = forbid
                siblings_forbid_added += 1

    with open(CATALOG_OUT, "w", encoding="utf-8") as f:
        json.dump(clean_entries, f, ensure_ascii=False, indent=2)

    with_clean_img = sum(1 for x in clean_entries if x.get("localImagePath"))
    food_cnt = sum(1 for x in clean_entries if x.get("category", "FOOD_BEVERAGE") == "FOOD_BEVERAGE")
    nonfood_cnt = sum(1 for x in clean_entries if x.get("category") == "NON_FOOD")
    print(f"=== Phase 1 Dataset Sanitization Complete ===")
    print(f"Input catalog SKUs:       {len(raw_catalog)}")
    print(f"Rejected nutrition anom.: {rejected_nutrition}")
    print(f"Fixed drink units g->ml:  {fixed_drink_units}")
    print(f"Filled missing brands:    {filled_brands}")
    print(f"Sibling forbiddenTokens:  {siblings_forbid_added} SKUs protected")
    print(f"Quarantined noisy imgs:   {dict(quarantined_images)}")
    print(f"Clean output SKUs:        {len(clean_entries)} (Food={food_cnt}, Non-Food={nonfood_cnt}, verified clean front images: {with_clean_img})")
    print(f"Saved -> {CATALOG_OUT}")


if __name__ == "__main__":
    main()
