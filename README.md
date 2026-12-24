# RakLens: AI Retail Shelf Scanner

**RakLens** is a native Android application (Kotlin + Jetpack Compose) that helps everyday shoppers compare true unit prices, catch misleading promo tags, and check factual nutrition facts across an entire supermarket or minimarket shelf from **one single photo**.

Instead of acting as a thin LLM API wrapper, RakLens combines **on-device ML-first visual recognition** (MediaPipe MobileNetV3 + custom-trained Shrinkage LDA Metric-256 projection + HSV-12 ColorGuard + Google ML Kit Tiled Detection & OCR), a **3,840-SKU Indonesian + Global open catalog**, **deterministic unit-price and nutrition math (`ShelfMathEngine`)**, and **selective 3-tier Gemini Vision verification** via Firebase AI Logic.

---

## Key Capabilities

1. **International & Multi-Currency Support (`EN | ID`)**
   - Instant **1-tap `EN | ID` language toggle** in the top bar (English default for global users, full Bahasa Indonesia support) covering UI copy, verdict cards, errors, and Gemini Vision summaries.
   - **Auto-detected multi-currency** (`USD $`, `EUR €`, `GBP £`, `SGD S$`, `JPY ¥`, `IDR Rp`) from shelf price tags with manual override.
   - **Metric & Imperial unit normalization** across `ml` (`/100ml`), `g` (`/100g`), `fl oz` (`/fl oz`), `oz` (`/oz`), `lb` (`/lb`), `pcs` (`/pcs`), `sheets` (`/100 sht`), and `roll` (`/roll`), plus **multipack parsing** (e.g., `6 x 200ml = 1,200ml`, `12 x 12 fl oz = 144 fl oz`).

2. **One-Photo Multi-SKU Shelf Audit & Live Sample Demo**
   - Sweeps top-to-bottom shelf rows, deduplicates identical product facings while preserving distinct flavors/sizes, highlights the `#1` winner directly on the shelf photo with pinch-to-zoom (`1.0x - 4.0x`), and supports missed-region crop rescanning.
   - Includes **1-tap Sample Shelf buttons** on the home screen that run the **real** on-device ML + Gemini Vision pipeline without needing to stand inside a physical store.

3. **Multi-Category Shelf Fairness (Food + Non-Food)**
   - Separates **Food & Beverage** from **Non-Food** aisles (skincare, hair & body care, oral care, laundry/cleaning, tissue/hygiene with `2-Ply`/`3-Ply` labels, baby/diapers, pet food, household).
   - On mixed-unit shelves, `Best Value` (`Paling Hemat`) ranks fairly within each `(category, unit)` cohort and surfaces **unit cohort filter chips**, preventing incompatible units (such as tissue per 100 sheets vs. body wash per 100ml) from distorting rankings.
   - On 100% Non-Food shelves, nutrition goals (`Low Sugar`, `High Protein`) hide automatically and cards display sub-categories and pack formats (`Refill / Pouch`, `Botol Pump`, `Multipack`).

4. **On-Device ML-First Hybrid Pipeline + LLM-as-Teacher**
   - **Detection & OCR:** Tiled Google ML Kit Multiple Object Detection with a **Row-Guided Slicer** (anchored above detected price rails) and **Vertical Gap Box Splitter**, paired with 1920px on-device OCR.
   - **Metric-256 Visual Embeddings:** MediaPipe `ImageEmbedder` (`mobilenet_v3_small.tflite`) projected through a custom **Shrinkage LDA whitening matrix** (`raklens_metric_proj.bin`, `1024 -> 256` dims, Int8 quantized) with **12-bin HSV ColorGuard** and an **All-Pairs confusion audit** (`strictMarginRequired` + `forbiddenTokens`) to prevent sibling flavor swaps.
   - **Selective 3-Tier Gemini Failover & Auto-Healing:** Routes unknown SKUs, complex promos (`Beli X Gratis Y`, `Tambah Rp K Dapat 2`), or missing price tags through `gemini-helium` -> `gemini-4-hydrogen` -> `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL` fallback + 45s overload cooldown). Every verified Cloud result auto-heals stale local embeddings and self-trains multi-facing prototypes into Room DB.

5. **Factual Nutrition, GGL Grade (A-D), Guest Mode & Cloud Sync**
   - 3-tier nutrition verification: bundled + Cloud BPOM catalog, Open Food Facts lookup, and nutrition-label OCR (`temperature = 0.0f`) with offline ML Kit fallback.
   - Full guest mode (Room DB) for local scan history, shopping list with budget, Daily Sugar Diary (25g/35g/50g WHO target), price history, and offline Food + Non-Food barcode scanning. Optional Google Sign-In syncs to Cloud Firestore.

---

## System Architecture

```mermaid
flowchart TB
    subgraph UI["Presentation (Jetpack Compose + Material 3)"]
        ScanUI["Scan Tab\n(CaptureHome, SpatialShelfViewer + Zoom,\nHeroVerdict, Cards/Table, EditSheet)"]
        TabsUI["HistoryTabScreen & FavoritesTabScreen"]
    end

    subgraph ML["On-Device ML-First Engine (Offline)"]
        Det["OnDeviceShelfDetector\n(ML Kit Tiled + Row-Guided Slicer + Gap Splitter)"]
        OCR["ML Kit OCR (1920px) + Barcode"]
        Emb["OnDeviceVisualEmbedder\n(MobileNetV3 + Shrinkage LDA Metric-256 Int8 + HSV12)"]
        Hybrid["OnDeviceHybridShelfRecognizer\n(Lowe Margin + ColorGuard + Auto-Heal)"]
    end

    subgraph Domain["Deterministic Domain Layer"]
        Post["ShelfProductPostProcessor\n(Anti-Hallucination, Price OCR, Deduplication, SubCategories)"]
        Math["ShelfMathEngine\n(Multi-Currency, Metric/Imperial Unit Price, Cohort Fairness)"]
    end

    subgraph Cloud["Firebase & Open Data"]
        AI["Firebase AI Logic (Gemini 3-Tier Failover)"]
        FS["Cloud Firestore + Auth + App Check"]
        OFF["Open Food / Beauty / Products / Pet Food Facts (ODbL)"]
    end

    ScanUI --> Det & OCR --> Hybrid
    Hybrid --> Emb
    Hybrid -->|"Unknown / Complex Promo"| AI
    AI -->|"LLM-as-Teacher Self-Train"| Hybrid
    Hybrid --> Post --> Math --> ScanUI
    TabsUI --> FS
    Post --> OFF
```

---

## Transparency: What Existed Before vs. Built During ForgeHacks Dec 2026

Per the ForgeHacks December 2026 rules (Kickoff: **December 19, 2026, 12:00 PM ET / December 20, 2026, 00:00 WIB**), here is an exact breakdown based on our git history:

| Period | What Was Built |
| :--- | :--- |
| **Pre-Hackathon (Dec 12 - Dec 16, 2026)** | Initial Android Gradle/Compose project scaffold, Firebase Auth & Firestore integration, basic Gemini Vision shelf scanner prototype, GitHub Actions APK workflow, and modular package structure (`4bb058f` through `e222d90`). |
| **Built During ForgeHacks (Dec 20 - Dec 27, 2026)** | **1.** Complete **On-Device ML-First Hybrid Pipeline**: MediaPipe MobileNetV3 integration, custom Shrinkage LDA Metric-256 projection (`raklens_metric_proj.bin`), Int8 visual seeds, HSV-12 ColorGuard, All-Pairs confusion audit, Row-Guided ML Kit Slicer, and LLM-as-Teacher auto-healing.<br>**2.** **Legal Multi-Source Open Dataset Pipeline** (`ml_pipeline/`): Harvested, sanitized, and trained across Open Food Facts, Open Beauty Facts, Open Products Facts, and Open Pet Food Facts (Indonesian + International SKUs).<br>**3.** **Multi-Category Fairness Engine**: Added `SHEET`, `ROLL`, `FL_OZ`, `OZ`, `LB` units, multipack parsing, 14 `ProductSubCategory` types, pack format labels, fair cohort-based mixed-shelf ranking, adaptive Non-Food goal bar, and offline Non-Food barcode lookup.<br>**4.** **Internationalization & Multi-Currency**: `EN | ID` language toggle, auto-detected multi-currency (`IDR`, `USD`, `EUR`, `GBP`, `SGD`, `JPY`) with manual override, and decimal price OCR reconciliation.<br>**5.** **Product Polish & Hardening**: Interactive History & Favorites workspaces, Daily Sugar Diary, Price History, 3-tier Gemini Flash Lite fallback speedup (`ThinkingLevel.MINIMAL` + 45s overload cooldown), and expanded JUnit 4 / Robolectric / Compose UI test suite. |

---

## Tech Stack

| Component | Technology |
| :--- | :--- |
| Language & UI | Kotlin `2.4.21`, Jetpack Compose Material 3 (BOM `2024.09.00`) |
| Build & SDK | Gradle `9.3.1`, AGP `9.1.1`, `minSdk 28`, `targetSdk 36`, `compileSdk 36.1` |
| On-Device ML | MediaPipe `tasks-vision` (`mobilenet_v3_small.tflite` + custom `raklens_metric_proj.bin`), Google ML Kit Object Detection, Text Recognition, Barcode Scanning |
| Cloud AI & Backend | Firebase AI Logic (`firebase-ai`), Cloud Firestore, Firebase Auth, Firebase App Check, Room DB |
| ML Training Pipeline | Python, MediaPipe, OpenCV, NumPy, scikit-learn, SciPy (`ml_pipeline/`) |
| Testing & CI | JUnit 4, Robolectric (`4.16.1`), Compose UI Test, GitHub Actions ([build-apk.yml](.github/workflows/build-apk.yml)) |

---

## Setup, Build & Test

1. **Prerequisites:** Android Studio / JDK 25, Android SDK 36.1, and your own `app/google-services.json` from Firebase Console (with Firebase AI Logic, Auth, and Firestore enabled).
2. **Run Unit & Compose UI Tests:**
   ```powershell
   gradle :app:testDebugUnitTest --offline
   ```
3. **Build & Deploy Debug APK to Connected Phone (`arm64-v8a`):**
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\fast_deploy.ps1
   ```
4. **Retrain Visual Metric-256 Index (Optional):**
   See [ml_pipeline/README.md](ml_pipeline/README.md) and [docs/DEV_GUIDE.md](docs/DEV_GUIDE.md).

---

## Open-Source & AI Tool Acknowledgments

- **Datasets (ODbL / CC-BY-SA):** [Open Food Facts](https://world.openfoodfacts.org/), [Open Beauty Facts](https://world.openbeautyfacts.org/), [Open Products Facts](https://world.openproductsfacts.org/), and [Open Pet Food Facts](https://world.openpetfoodfacts.org/).
- **Models & Libraries:** Apache-2.0 `mobilenet_v3_small.tflite` (MediaPipe / Google), Google ML Kit, Jetpack Compose, Room, OkHttp.
- **Development Tools:** AI coding assistance was used during engineering alongside manual testing and verification on physical Android hardware.
