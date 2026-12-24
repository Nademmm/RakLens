package com.example.domain

import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductSubCategory
import com.example.model.RawShelfProduct
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Deterministic accuracy and anti-hallucination pipeline applied to every Gemini Vision shelf response:
 * 1. Filters out low-confidence / obscured / generic hallucinated detections.
 * 2. Cross-checks numeric price_idr against raw OCR price_evidence to eliminate 10x/1000x zero-drop errors.
 * 3. Deduplicates identical SKU facings (same brand + variant + net size, or overlapping box IoU >= 0.65)
 *    while preserving distinct variants and sizes.
 * 4. Calibrates nutrition against official Indonesian BPOM reference profiles and validates physical bounds.
 */
object ShelfProductPostProcessor {

    data class ProcessedShelf(
        val products: List<RawShelfProduct>,
        val duplicateMergedCount: Int,
        val skippedObscuredCount: Int
    )

    private val genericOnlyWords = setOf(
        "produk", "product", "minuman", "drink", "beverage", "makanan", "food",
        "snack", "cemilan", "camilan", "botol", "bottle", "kotak", "box",
        "kaleng", "can", "kemasan", "pack", "bungkus", "sachet", "susu", "milk",
        "teh", "tea", "kopi", "coffee", "keripik", "chips", "biskuit", "biscuit",
        "wafer", "roti", "bread", "tidak", "diketahui", "unknown", "lainnya",
        "item", "barang", "ritel", "minimarket", "jelas", "buram"
    )

    private val skuNoiseWords = setOf(
        "uht", "botol", "kotak", "kaleng", "kemasan", "pack", "pak", "pcs",
        "buah", "sachet", "minuman", "makanan", "snack", "biskuit", "keripik",
        "rasa", "flavor", "flavour", "isi", "netto", "net", "ml", "l", "liter",
        "g", "gr", "gram", "kg", "promo", "diskon", "hemat", "baru", "new",
        "family", "jumbo", "mini", "kecil", "besar"
    )

    // Each set represents ONE single semantic flavor/variant/scent/color (with its EN/ID synonyms ONLY).
    // Distinct flavors MUST be in separate sets so Indomie Rendang vs Soto, SilverQueen Almond vs Cashew,
    // or Buavita Mangga vs Leci are NEVER merged into the same variant group!
    private val variantGroups: List<Set<String>> = listOf(
        // Milk & Dairy variants
        setOf("fullcream", "full", "cream"),
        setOf("lowfat", "low", "skimmed", "skim"),
        setOf("plain"),
        setOf("original", "ori", "classic", "klasik"),
        setOf("less", "rendah", "light", "lite"),
        setOf("zero", "tawar", "unsweetened", "sugarfree"),
        setOf("mimi"),
        setOf("ion"),
        // Sweet & Dessert flavors
        setOf("cokelat", "coklat", "chocolate", "choco"),
        setOf("dark"),
        setOf("stroberi", "strawberry"),
        setOf("vanila", "vanilla"),
        setOf("karamel", "caramel"),
        setOf("taro"),
        setOf("pisang", "banana"),
        setOf("melon"),
        setOf("madu", "honey"),
        setOf("matcha", "greentea"),
        setOf("hijau", "green"),
        setOf("melati", "jasmine"),
        setOf("moka", "mocha"),
        setOf("kopi", "coffee"),
        setOf("latte"),
        setOf("cappuccino"),
        setOf("americano"),
        setOf("hazelnut"),
        setOf("gulaaren", "aren"),
        setOf("tarik"),
        setOf("kelapa", "coconut"),
        setOf("pandan"),
        setOf("almond"),
        setOf("cashew", "mede"),
        setOf("peanut", "kacang"),
        setOf("velvet"),
        setOf("cookies"),
        setOf("raisin", "kismis"),
        setOf("keju", "cheese"),
        // Fruit flavors
        setOf("apel", "apple"),
        setOf("lemon"),
        setOf("jeruk", "orange"),
        setOf("nipis", "lime"),
        setOf("leci", "lychee"),
        setOf("mangga", "mango"),
        setOf("markisa", "passion"),
        setOf("anggur", "grape"),
        setOf("blackcurrant"),
        setOf("blueberry"),
        setOf("jambu", "guava"),
        setOf("peach", "persik"),
        setOf("yuzu"),
        // Savory, Noodle & Snack flavors
        setOf("goreng", "fried"),
        setOf("kuah", "rebus", "soup"),
        setOf("sapi", "beef"),
        setOf("panggang", "bbq", "barbeque", "barbecue"),
        setOf("ayam", "chicken"),
        setOf("bawang", "onion"),
        setOf("pedas", "spicy", "hot"),
        setOf("balado"),
        setOf("cabai", "cabe", "chili"),
        setOf("rumput", "seaweed", "nori", "rumputlaut"),
        setOf("rendang"),
        setOf("soto"),
        setOf("kari", "curry"),
        setOf("kaldu"),
        setOf("seafood"),
        setOf("jagung", "corn"),
        setOf("tempe"),
        setOf("singkong", "cassava"),
        setOf("asin", "salted", "salt"),
        setOf("teriyaki"),
        setOf("matah"),
        setOf("geprek"),
        setOf("rica"),
        setOf("extra", "ekstra", "double", "max"),
        // Personal Care, Scent & Color line variants
        setOf("rose", "mawar"),
        setOf("lavender"),
        setOf("sereh", "lemongrass"),
        setOf("pine", "cemara"),
        setOf("mint", "menthol", "cool", "ice"),
        setOf("sakura"),
        setOf("dandruff"),
        setOf("hairfall"),
        setOf("damage"),
        setOf("smooth", "silky"),
        setOf("hijab"),
        setOf("gentle", "sensitive"),
        setOf("charcoal"),
        setOf("gold"),
        setOf("black", "hitam"),
        setOf("white", "putih"),
        setOf("pink"),
        setOf("blue", "biru"),
        setOf("red", "merah"),
        setOf("purple", "ungu"),
        setOf("kids", "junior")
    )

    private val tokenSpellingAliases: Map<String, String> = mapOf(
        "coklat" to "cokelat",
        "stroberi" to "strawberry",
        "vanila" to "vanilla",
        "klasik" to "classic",
        "mie" to "mi",
        "pedes" to "pedas",
        "barbeque" to "bbq",
        "barbecue" to "bbq",
        "yoghurt" to "yogurt"
    )

    private val sizeTokenRegex = Regex("""\b\d+(?:[.,]\d+)?\s*(?:fl\s*\.?\s*oz|oz|lb|lbs|ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|roll|rol|rolls?|pcs)\b""")
    private val priceCandidateRegex = Regex("""(?:rp\.?\s*|us\$\s*|s\$\s*|[\$€£¥]\s*)?(\d{1,3}(?:[.,]\d{3})+|\d{1,7}(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)

    // Deterministic safety net for common Indonesian minimarket non-food toiletries & household items.
    private val nonFoodTokens = setOf(
        "sampo", "shampoo", "conditioner", "kondisioner", "sabun", "soap", "bodywash",
        "deterjen", "detergent", "pewangi", "pelembut", "softener", "pembersih", "karbol",
        "disinfektan", "pemutih", "rinso", "daia", "attack", "soklin", "molto", "downy",
        "sunlight", "wipol", "vixal", "harpic", "cif", "baygon", "pepsodent", "ciptadent",
        "sensodyne", "closeup", "formula", "odol", "lifebuoy", "dettol", "nuvo", "biore",
        "shinzui", "dove", "lux", "giv", "pantene", "sunsilk", "tresemme", "rejoice",
        "serasoft", "clear", "zinc", "rexona", "nivea", "garnier", "wardah", "kahf",
        "ponds", "vaseline", "citra", "scarlett", "emina", "maybelline", "gatsby", "axe",
        "posh", "sunscreen", "deodorant", "deodoran", "lotion", "micellar", "serum",
        "paseo", "nice", "jolly", "tessa", "mitu", "tisu", "tissue", "mamypoko", "sweety",
        "pampers", "popok", "diapers", "pembalut", "laurier", "charm", "autan", "soffell",
        "stella", "glade", "bayfresh", "kispray", "rapika", "zwitsal", "cussons",
        "parfum", "cologne", "baterai", "alkaline", "energizer", "pulpen", "pensil",
        "jaz1", "boom", "ekonomi", "sayang", "bagus", "swallow",
        "whiskas", "meo", "pedigree", "friskies", "felibite", "hanasui", "skintific", "glad2glow"
    )

    private val nonFoodPhrases = listOf(
        "pasta gigi", "sikat gigi", "cuci piring", "mama lemon", "mama lime",
        "pembersih lantai", "super pell", "so klin", "gentle gen", "close up",
        "oral b", "oral-b", "make over", "my baby", "kapur barus", "force magic",
        "obat nyamuk", "body wash", "facial wash", "face wash", "head shoulders",
        "head & shoulders", "minyak kayu putih", "minyak telon", "sabun cair",
        "sabun mandi", "hand wash", "hand sanitizer", "tisu basah", "tisu wajah",
        "pengharum ruangan", "pelicin pakaian", "royal canin", "makanan kucing",
        "makanan anjing", "cat food", "dog food", "me-o"
    )

    fun process(
        rawProducts: List<RawShelfProduct>,
        reportedSkippedObscured: Int = 0,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    ): ProcessedShelf {
        var skippedCount = reportedSkippedObscured.coerceAtLeast(0)

        // Step 1: Anti-hallucination filter, price OCR reconciliation, category & BPOM calibration
        val filtered = mutableListOf<RawShelfProduct>()
        for (item in rawProducts) {
            if (isLikelyHallucinatedOrObscured(item)) {
                skippedCount++
                continue
            }
            val reconciledPrice = reconcilePriceWithEvidence(item)
            val categorized = classifyCategory(reconciledPrice)
            val calibratedNutrition = calibrateAndValidateNutrition(categorized, cloudProfiles)
            val enrichedMeta = calibratedNutrition.copy(
                subCategory = if (calibratedNutrition.subCategory == ProductSubCategory.OTHER) {
                    ProductSubCategory.infer(
                        calibratedNutrition.brand,
                        calibratedNutrition.name,
                        calibratedNutrition.category
                    )
                } else {
                    calibratedNutrition.subCategory
                },
                packFormatLabel = calibratedNutrition.packFormatLabel
                    ?: ShelfMathEngine.inferPackFormatLabel("${calibratedNutrition.brand} ${calibratedNutrition.name}")
            )
            filtered.add(enrichedMeta)
        }

        // Step 2: Multi-layer deduplication of identical SKU facings
        val (deduped, mergedCount) = deduplicateIdenticalProducts(filtered)

        return ProcessedShelf(
            products = deduped,
            duplicateMergedCount = mergedCount,
            skippedObscuredCount = skippedCount
        )
    }

    internal fun isLikelyHallucinatedOrObscured(item: RawShelfProduct): Boolean {
        val boxW = item.box2d.safeXmax - item.box2d.safeXmin
        val boxH = item.box2d.safeYmax - item.box2d.safeYmin
        if (boxW < 14 || boxH < 14) return true

        val trimmedName = item.name.trim()
        if (trimmedName.length < 3) return true

        val nameWithoutSizes = trimmedName.lowercase().replace(sizeTokenRegex, " ")
        val nameTokens = tokenizePlain(nameWithoutSizes)
            .filterNot { it.matches(Regex("""^\d+$""")) || it in setOf("ml", "g", "gr", "kg", "l", "pcs") }
        val specificNameTokens = nameTokens.filter { it !in genericOnlyWords }
        val specificBrandTokens = tokenizePlain(item.brand).filter { it !in genericOnlyWords }
        val hasSpecificIdentity = specificNameTokens.isNotEmpty() || specificBrandTokens.isNotEmpty()

        if (!hasSpecificIdentity) return true

        val uncertainHedgeWords = setOf(
            "mungkin", "mirip", "sepertinya", "kemungkinan", "terpotong", "tertutup",
            "possibly", "unclear", "blurry", "unreadable", "obscured", "cut", "partial"
        )
        if (nameTokens.any { it in uncertainHedgeWords }) return true

        // Strict anti-bias filter for LOW-confidence detections:
        // Reject tiny specks, heavily cut-off border slivers, or unbranded unverified-price guesses
        // so unreadable items go to skippedObscuredCount while real branded edge bottles stay preserved.
        if (item.confidence == DetectionConfidence.LOW) {
            val isTinyBox = boxW < 16 || boxH < 16 || (boxW * boxH) < 700
            val isEdgeSliver = ((item.box2d.safeXmin <= 4 || item.box2d.safeXmax >= 996) && boxW < 36) ||
                ((item.box2d.safeYmin <= 4 || item.box2d.safeYmax >= 996) && boxH < 36)
            val isWeakUnverifiedGuess = item.isPriceEstimated &&
                specificBrandTokens.isEmpty() && specificNameTokens.size <= 1
            if (isTinyBox || isEdgeSliver || isWeakUnverifiedGuess) {
                return true
            }
        }

        return false
    }

    internal fun reconcilePriceWithEvidence(item: RawShelfProduct): RawShelfProduct {
        val evidence = item.priceEvidence?.trim().orEmpty()
        if (evidence.isBlank()) return item

        // Remove percentages (15%) and unit sizes (250ml, 1000ml, 68g) before extracting IDR numbers
        val cleaned = evidence
            .replace(Regex("""\d+(?:[.,]\d+)?\s*%"""), " ")
            .replace(sizeTokenRegex, " ")

        val parsedPrices = priceCandidateRegex.findAll(cleaned)
            .mapNotNull { match -> parsePriceToken(match.groupValues[1], evidence) }
            .filter { it in 0.05..2_000_000.0 }
            .toList()

        if (parsedPrices.isEmpty()) return item

        // If model's price_idr already matches one of the evidence prices closely, keep it and mark verified.
        val exactMatch = parsedPrices.firstOrNull { abs(it - item.priceIdr) <= 0.05 }
        if (exactMatch != null) {
            return item.copy(priceIdr = exactMatch, isPriceEstimated = false)
        }

        val resolvedFromEvidence = parsedPrices.last()
        return item.copy(
            priceIdr = resolvedFromEvidence,
            isPriceEstimated = false
        )
    }

    private fun parsePriceToken(rawDigits: String, fullEvidence: String): Double? {
        val isInternationalDecimal = Regex("""[\$€£]|USD|EUR|GBP|SGD""", RegexOption.IGNORE_CASE).containsMatchIn(fullEvidence)
        val normalized = when {
            rawDigits.matches(Regex("""^\d{1,3}(?:\.\d{3})+$""")) && !isInternationalDecimal -> rawDigits.replace(".", "")
            rawDigits.matches(Regex("""^\d{1,3}(?:,\d{3})+$""")) -> rawDigits.replace(",", "")
            rawDigits.matches(Regex("""^\d+,\d{1,2}$""")) && isInternationalDecimal -> rawDigits.replace(",", ".")
            else -> rawDigits
        }
        return normalized.toDoubleOrNull()
    }

    internal fun deduplicateIdenticalProducts(
        items: List<RawShelfProduct>
    ): Pair<List<RawShelfProduct>, Int> {
        if (items.size <= 1) return items to 0

        val clusters = mutableListOf<MutableList<RawShelfProduct>>()
        for (item in items) {
            val existingCluster = clusters.firstOrNull { cluster ->
                cluster.any { existing -> areSameSkuFacing(existing, item) }
            }
            if (existingCluster != null) {
                existingCluster.add(item)
            } else {
                clusters.add(mutableListOf(item))
            }
        }

        var mergedDuplicates = 0
        val result = clusters.map { cluster ->
            if (cluster.size == 1) {
                cluster.first()
            } else {
                mergedDuplicates += (cluster.size - 1)
                val best = cluster.maxBy { candidateQualityScore(it) }
                val totalFacings = max(
                    cluster.sumOf { it.facingCount.coerceAtLeast(1) },
                    cluster.size
                )
                val bestPromo = best.promoLabelSeen ?: cluster.firstNotNullOfOrNull { it.promoLabelSeen }
                val bestEvidence = best.priceEvidence ?: cluster.firstNotNullOfOrNull { it.priceEvidence }
                best.copy(
                    facingCount = totalFacings,
                    promoLabelSeen = bestPromo,
                    priceEvidence = bestEvidence
                )
            }
        }

        return result to mergedDuplicates
    }

    internal fun areSameSkuFacing(a: RawShelfProduct, b: RawShelfProduct): Boolean {
        // Different measurement unit => different SKU
        if (a.netContentUnit != b.netContentUnit) return false

        // Different pack size (> 3% difference, e.g. 250ml vs 1000ml) => different SKU!
        val maxSize = max(a.netContentValue, b.netContentValue).coerceAtLeast(1.0)
        val sizeDiffRatio = abs(a.netContentValue - b.netContentValue) / maxSize
        if (sizeDiffRatio > 0.03) return false

        // Check conflicting flavor/variant markers (e.g. Full Cream vs Cokelat, Original vs Less Sugar)
        val tokensA = extractSkuCoreTokens(a)
        val tokensB = extractSkuCoreTokens(b)
        if (hasConflictingVariants(tokensA, tokensB)) return false

        // Exact normalized SKU match or very high token overlap (Jaccard >= 0.85 without differing variant words)
        if (tokensA.isNotEmpty() && tokensA == tokensB) return true
        val jaccard = jaccardSimilarity(tokensA, tokensB)
        val iou = computeIoU(a.box2d, b.box2d)

        // If either item has any distinct non-noise token absent from the other (e.g. an unlisted sub-variant,
        // flavor, or product line) and they sit at separate physical locations (IoU < 0.45), keep both SKUs!
        val onlyInA = tokensA - tokensB
        val onlyInB = tokensB - tokensA
        if ((onlyInA.isNotEmpty() || onlyInB.isNotEmpty()) && iou < 0.45) {
            return false
        }

        if (jaccard >= 0.90) return true

        // Physical bounding box overlap on the same bottle/pack (IoU >= 0.65) with shared brand token
        if (iou >= 0.65 && jaccard >= 0.45) return true

        return false
    }

    private fun extractSkuCoreTokens(item: RawShelfProduct): Set<String> {
        val combined = "${item.brand} ${item.name}"
            .lowercase()
            .replace(sizeTokenRegex, " ")
        return tokenizePlain(combined)
            .map { tokenSpellingAliases[it] ?: it }
            .filterNot { it in skuNoiseWords || it.matches(Regex("""^\d+$""")) }
            .toSet()
    }

    private fun hasConflictingVariants(tokensA: Set<String>, tokensB: Set<String>): Boolean {
        val groupsA = variantGroups.indices.filter { idx -> variantGroups[idx].any { it in tokensA } }.toSet()
        val groupsB = variantGroups.indices.filter { idx -> variantGroups[idx].any { it in tokensB } }.toSet()
        // Prevent merging whenever declared flavor/variant/scent/color markers differ (including one-sided Less Sugar / Low Fat).
        return groupsA != groupsB
    }

    private fun jaccardSimilarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.intersect(b).size.toDouble()
        val union = a.union(b).size.toDouble()
        return if (union > 0.0) intersection / union else 0.0
    }

    private fun computeIoU(a: BoundingBox, b: BoundingBox): Double {
        val interLeft = max(a.safeXmin, b.safeXmin)
        val interTop = max(a.safeYmin, b.safeYmin)
        val interRight = min(a.safeXmax, b.safeXmax)
        val interBottom = min(a.safeYmax, b.safeYmax)

        val interW = (interRight - interLeft).coerceAtLeast(0)
        val interH = (interBottom - interTop).coerceAtLeast(0)
        val interArea = interW.toDouble() * interH.toDouble()
        if (interArea <= 0.0) return 0.0

        val areaA = (a.safeXmax - a.safeXmin).toDouble() * (a.safeYmax - a.safeYmin).toDouble()
        val areaB = (b.safeXmax - b.safeXmin).toDouble() * (b.safeYmax - b.safeYmin).toDouble()
        val unionArea = areaA + areaB - interArea
        return if (unionArea > 0.0) interArea / unionArea else 0.0
    }

    private fun candidateQualityScore(item: RawShelfProduct): Double {
        var score = 0.0
        if (!item.isPriceEstimated) score += 100.0
        if (!item.priceEvidence.isNullOrBlank()) score += 20.0
        score += when (item.confidence) {
            DetectionConfidence.HIGH -> 30.0
            DetectionConfidence.MEDIUM -> 15.0
            DetectionConfidence.LOW -> 0.0
        }
        val boxAreaFraction = item.box2d.widthFraction.toDouble() * item.box2d.heightFraction.toDouble()
        score += boxAreaFraction * 25.0
        return score
    }

    internal fun classifyCategory(item: RawShelfProduct): RawShelfProduct {
        if (item.category == ProductCategory.NON_FOOD) return item
        val combinedLower = "${item.brand} ${item.name}".lowercase()
        val tokens = tokenizePlain(combinedLower)
        val matchedNonFood = tokens.any { it in nonFoodTokens } ||
            nonFoodPhrases.any { phrase -> phrase in combinedLower }
        return if (matchedNonFood) {
            item.copy(category = ProductCategory.NON_FOOD)
        } else {
            item
        }
    }

    internal fun calibrateAndValidateNutrition(
        item: RawShelfProduct,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    ): RawShelfProduct {
        // Non-food products (shampoo, soap, detergent, tissue, etc.) have no nutritional values.
        if (!item.category.supportsNutrition) {
            return item.copy(
                sugarGPerPack = 0.0,
                proteinGPerPack = 0.0,
                caloriesKcalPerPack = 0.0,
                isNutritionEstimated = false,
                isNutritionVerified = false,
                nutritionSource = NutritionSource.NOT_APPLICABLE
            )
        }

        // 1. Try Cloud Firestore `/product_catalog` + bundled Indonesian BPOM nutrition catalog
        val calibrated = IndonesianProductCatalog.calibrate(item, cloudProfiles)
        if (calibrated.isNutritionVerified) return calibrated

        // 2. Fallback: apply physical sanity bounds to AI-reported per-pack nutrition
        val safeContent = item.netContentValue.coerceAtLeast(1.0)
        var sugar = if (item.sugarGPerPack.isFinite()) item.sugarGPerPack.coerceAtLeast(0.0) else 0.0
        var protein = if (item.proteinGPerPack.isFinite()) item.proteinGPerPack.coerceAtLeast(0.0) else 0.0
        var calories = if (item.caloriesKcalPerPack.isFinite()) item.caloriesKcalPerPack.coerceAtLeast(0.0) else 0.0
        var downgradedConfidence = item.confidence
        var forcedEstimated = item.isNutritionEstimated

        // Anti-hallucination physics check: if macros blatantly exceed reported calories before clamping,
        // flag as estimated/low-confidence so users never mistake corrupted macros for verified data.
        val rawMacroKcal = (sugar * 4.0) + (protein * 4.0)
        if (calories > 0.0 && rawMacroKcal > (calories * 1.45 + 25.0)) {
            downgradedConfidence = DetectionConfidence.LOW
            forcedEstimated = true
        }

        when (item.netContentUnit) {
            NetUnit.ML -> {
                sugar = sugar.coerceAtMost(safeContent * 0.60)
                protein = protein.coerceAtMost(safeContent * 0.20)
                val minKcal = (sugar * 4.0) + (protein * 4.0)
                if (calories < minKcal * 0.85) {
                    calories = minKcal.roundToInt().toDouble()
                }
                calories = calories.coerceAtMost(safeContent * 4.0)
            }
            NetUnit.G -> {
                sugar = sugar.coerceAtMost(safeContent * 0.95)
                protein = protein.coerceAtMost(safeContent * 0.85)
                val minKcal = (sugar * 4.0) + (protein * 4.0)
                if (calories < minKcal * 0.85) {
                    calories = minKcal.roundToInt().toDouble()
                }
                calories = calories.coerceAtMost(safeContent * 9.0)
            }
            NetUnit.PCS, NetUnit.SHEET, NetUnit.ROLL, NetUnit.FL_OZ, NetUnit.OZ, NetUnit.LB -> {
                val minKcal = (sugar * 4.0) + (protein * 4.0)
                if (calories < minKcal * 0.85) {
                    calories = minKcal.roundToInt().toDouble()
                }
            }
        }

        return item.copy(
            sugarGPerPack = (sugar * 10.0).roundToInt() / 10.0,
            proteinGPerPack = (protein * 10.0).roundToInt() / 10.0,
            caloriesKcalPerPack = calories.roundToInt().toDouble(),
            isNutritionEstimated = forcedEstimated,
            confidence = downgradedConfidence,
            nutritionSource = NutritionSource.AI_ESTIMATE
        )
    }

    private fun tokenizePlain(raw: String): List<String> {
        return raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }
}
