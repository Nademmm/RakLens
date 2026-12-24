package com.example.domain

import com.example.model.AllergenDetector
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.model.NetUnit
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.RetailCurrency
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class PromoBundleAnalysis(
    val effectivePackPriceIdr: Double,
    val effectivePricePer100Unit: Double,
    val requiredQuantity: Int,
    val summaryLabel: String
)

data class HealthierSubstituteRecommendation(
    val substitute: RankedProduct,
    val sugarSavedPercent: Int,
    val sugarSavedGramsPer100: Double,
    val priceDiffPer100: Double
)

object ShelfMathEngine {

    private val idLocale: Locale = Locale.Builder()
        .setLanguage("id")
        .setRegion("ID")
        .build()

    // DecimalFormat is not thread-safe; keep one instance per thread.
    private val integerFormatter = ThreadLocal.withInitial {
        DecimalFormat("#,##0", DecimalFormatSymbols(idLocale).apply {
            groupingSeparator = '.'
            decimalSeparator = ','
        })
    }

    private val oneDecimalFormatter = ThreadLocal.withInitial {
        DecimalFormat("#,##0.#", DecimalFormatSymbols(idLocale).apply {
            groupingSeparator = '.'
            decimalSeparator = ','
        })
    }

    private val twoDecimalFormatter = ThreadLocal.withInitial {
        DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    }

    private val zeroDecimalUsFormatter = ThreadLocal.withInitial {
        DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    }

    fun formatIdr(amount: Double): String = formatMoney(amount, RetailCurrency.IDR)

    fun formatMoney(amount: Double, currency: RetailCurrency = RetailCurrency.IDR): String {
        val safe = if (amount.isFinite() && amount >= 0.0) amount else 0.0
        return when (currency) {
            RetailCurrency.IDR -> "Rp ${integerFormatter.get()!!.format(safe.roundToInt())}"
            RetailCurrency.JPY -> "¥${zeroDecimalUsFormatter.get()!!.format(safe.roundToInt())}"
            RetailCurrency.USD -> "$${twoDecimalFormatter.get()!!.format(safe)}"
            RetailCurrency.EUR -> "€${twoDecimalFormatter.get()!!.format(safe)}"
            RetailCurrency.GBP -> "£${twoDecimalFormatter.get()!!.format(safe)}"
            RetailCurrency.SGD -> "S$${twoDecimalFormatter.get()!!.format(safe)}"
        }
    }

    fun formatDecimal(value: Double): String {
        val safe = if (value.isFinite() && value >= 0.0) value else 0.0
        return oneDecimalFormatter.get()!!.format(safe)
    }

    fun formatNetContent(value: Double, unitSymbol: String): String {
        return "${formatDecimal(value)}$unitSymbol"
    }

    fun computeNormalizedUnitPrice(
        priceIdr: Double,
        netContentValue: Double,
        unit: NetUnit
    ): Double {
        val safePrice = if (priceIdr.isFinite()) priceIdr.coerceAtLeast(0.0) else 0.0
        val safeContent = if (netContentValue.isFinite()) netContentValue.coerceAtLeast(0.1) else 1.0
        return when (unit) {
            NetUnit.PCS, NetUnit.ROLL, NetUnit.FL_OZ, NetUnit.OZ, NetUnit.LB -> safePrice / safeContent
            NetUnit.ML, NetUnit.G, NetUnit.SHEET -> (safePrice / safeContent) * 100.0
        }
    }

    fun unitPriceDenominatorLabel(unit: NetUnit, lang: AppLanguage = AppLanguage.ID): String = when (unit) {
        NetUnit.PCS -> if (lang == AppLanguage.EN) "per 1 pc" else "per 1 pcs"
        NetUnit.ROLL -> "per 1 roll"
        NetUnit.SHEET -> if (lang == AppLanguage.EN) "per 100 sheets" else "per 100 lembar"
        NetUnit.ML -> "per 100ml"
        NetUnit.G -> "per 100g"
        NetUnit.FL_OZ -> "per 1 fl oz"
        NetUnit.OZ -> "per 1 oz"
        NetUnit.LB -> "per 1 lb"
    }

    fun unitPriceDenominatorLabel(unitSymbol: String, lang: AppLanguage = AppLanguage.ID): String =
        unitPriceDenominatorLabel(NetUnit.fromRaw(unitSymbol), lang)

    fun unitPriceShortSuffix(unit: NetUnit, lang: AppLanguage = AppLanguage.ID): String = when (unit) {
        NetUnit.PCS -> "/pcs"
        NetUnit.ROLL -> "/roll"
        NetUnit.SHEET -> if (lang == AppLanguage.EN) "/100 sht" else "/100 lbr"
        NetUnit.ML -> "/100ml"
        NetUnit.G -> "/100g"
        NetUnit.FL_OZ -> "/fl oz"
        NetUnit.OZ -> "/oz"
        NetUnit.LB -> "/lb"
    }

    fun unitPriceShortSuffix(unitSymbol: String, lang: AppLanguage = AppLanguage.ID): String =
        unitPriceShortSuffix(NetUnit.fromRaw(unitSymbol), lang)

    fun unitPriceColumnTitle(unit: NetUnit, lang: AppLanguage = AppLanguage.ID): String = when (unit) {
        NetUnit.PCS -> if (lang == AppLanguage.EN) "Price / 1 pc" else "Harga / 1 pcs"
        NetUnit.ROLL -> if (lang == AppLanguage.EN) "Price / 1 roll" else "Harga / 1 roll"
        NetUnit.SHEET -> if (lang == AppLanguage.EN) "Price / 100 sht" else "Harga / 100 lbr"
        NetUnit.ML -> if (lang == AppLanguage.EN) "Price / 100ml" else "Harga / 100ml"
        NetUnit.G -> if (lang == AppLanguage.EN) "Price / 100g" else "Harga / 100g"
        NetUnit.FL_OZ -> if (lang == AppLanguage.EN) "Price / 1 fl oz" else "Harga / 1 fl oz"
        NetUnit.OZ -> if (lang == AppLanguage.EN) "Price / 1 oz" else "Harga / 1 oz"
        NetUnit.LB -> if (lang == AppLanguage.EN) "Price / 1 lb" else "Harga / 1 lb"
    }

    private val multipackSizeRegex = Regex(
        """\b([2-9]|[12]\d)\s*[xX×]\s*(\d+(?:[.,]\d+)?)\s*(fl\s*\.?\s*oz|oz|lb|lbs|ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|roll|rol|rolls?|gulung|pcs|pc|ct|sachet)\b""",
        RegexOption.IGNORE_CASE
    )
    private val plyRegex = Regex("""\b([2-4])\s*-?\s*ply\b""", RegexOption.IGNORE_CASE)

    /**
     * Parses multipack declarations like "6 x 200ml" -> (1200.0, ML), "12 x 12 fl oz" -> (144.0, FL_OZ),
     * "5 x 85g" -> (425.0, G), or "2 x 180 sheets" -> (360.0, SHEET).
     */
    fun parseMultipackNetContent(text: String): Pair<Double, NetUnit>? {
        val m = multipackSizeRegex.find(text) ?: return null
        val count = m.groupValues[1].toIntOrNull() ?: return null
        val perUnit = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        if (count !in 2..30 || !perUnit.isFinite() || perUnit <= 0.0) return null
        val rawUnit = m.groupValues[3].lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
        val (scaledPerUnit, unit) = when {
            rawUnit == "l" || rawUnit == "liter" -> (if (perUnit < 25.0) perUnit * 1000.0 else perUnit) to NetUnit.ML
            rawUnit == "ml" -> perUnit to NetUnit.ML
            rawUnit == "kg" -> (if (perUnit < 25.0) perUnit * 1000.0 else perUnit) to NetUnit.G
            rawUnit in setOf("g", "gr", "gram") -> perUnit to NetUnit.G
            rawUnit.startsWith("fl") -> perUnit to NetUnit.FL_OZ
            rawUnit == "oz" -> perUnit to NetUnit.OZ
            rawUnit == "lb" || rawUnit == "lbs" -> perUnit to NetUnit.LB
            rawUnit in setOf("lembar", "lbr", "sheet", "sheets") -> perUnit to NetUnit.SHEET
            rawUnit in setOf("roll", "rol", "rolls", "gulung") -> perUnit to NetUnit.ROLL
            else -> perUnit to NetUnit.PCS
        }
        return (count * scaledPerUnit) to unit
    }

    /** Infers transparent packaging format cues (Refill/Pouch, Botol/Pump, 2-Ply/3-Ply, Multipack, Sachet). */
    fun inferPackFormatLabel(text: String): String? {
        val low = text.lowercase(Locale.ROOT)
        val plyMatch = plyRegex.find(low)
        if (plyMatch != null) return "${plyMatch.groupValues[1]}-Ply"
        if (multipackSizeRegex.containsMatchIn(low) || "multipack" in low || "isi 2" in low || "isi 3" in low || "banded" in low) {
            return "Multipack"
        }
        return when {
            "refill" in low || "isi ulang" in low || "pouch" in low -> "Refill / Pouch"
            "pump" in low -> "Botol Pump"
            "sachet" in low || "renceng" in low -> "Sachet"
            "botol" in low || "bottle" in low -> "Botol"
            "tube" in low -> "Tube"
            else -> null
        }
    }

    fun buildShareSummaryText(
        analysis: ShelfAnalysisResult,
        lang: AppLanguage = AppLanguage.ID
    ): String {
        val isEn = lang == AppLanguage.EN
        val cur = analysis.currency
        val winner = analysis.winner ?: return if (isEn) {
            "RakLens scan results are not available yet."
        } else {
            "Hasil scan RakLens belum tersedia."
        }
        val unit = winner.product.netContentUnit
        val suffix = unitPriceShortSuffix(unit)
        val goalLabel = when (analysis.goal) {
            ShoppingGoal.PALING_HEMAT -> if (isEn) "Best Value" else "Paling Hemat"
            ShoppingGoal.RENDAH_GULA -> if (isEn) "Low Sugar" else "Rendah Gula"
            ShoppingGoal.TINGGI_PROTEIN -> if (isEn) "High Protein" else "Tinggi Protein"
            ShoppingGoal.PILIHAN_CERDAS -> if (isEn) "Smart Pick" else "Pilihan Cerdas"
        }
        return buildString {
            appendLine(if (isEn) "RakLens Scan Result ($goalLabel)" else "Hasil Scan RakLens ($goalLabel)")
            appendLine(if (isEn) "#1 Pick: ${winner.product.name}" else "Rekomendasi #1: ${winner.product.name}")
            appendLine(
                (if (isEn) "Price: " else "Harga: ") +
                    "${formatMoney(winner.product.priceIdr, cur)} (${formatNetContent(winner.product.netContentValue, unit.symbol)}) = ${formatMoney(winner.pricePer100Unit, cur)}$suffix"
            )
            if (analysis.heroSavingsBadge.isNotBlank()) {
                appendLine((if (isEn) "Highlight: " else "Keunggulan: ") + analysis.heroSavingsBadge)
            }
            if (analysis.fakePromoCount > 0 || analysis.highSugarCount > 0) {
                val warnings = buildList {
                    if (analysis.fakePromoCount > 0) {
                        add(if (isEn) "${analysis.fakePromoCount} Promo Traps" else "${analysis.fakePromoCount} Promo Jebakan")
                    }
                    if (analysis.highSugarCount > 0) {
                        add(if (isEn) "${analysis.highSugarCount} High Sugar" else "${analysis.highSugarCount} Gula Tinggi")
                    }
                }.joinToString(", ")
                appendLine((if (isEn) "Shelf alerts: " else "Peringatan di rak: ") + warnings)
            }
            appendLine()
            appendLine(
                if (isEn) "Summary of ${analysis.rankedProducts.size} shelf items:"
                else "Ringkasan ${analysis.rankedProducts.size} produk di rak:"
            )
            analysis.rankedProducts.take(6).forEach { item ->
                val itemSuffix = unitPriceShortSuffix(item.product.netContentUnit)
                val flags = buildList {
                    if (item.isFakePromo) add(if (isEn) "Promo Trap" else "Promo Jebakan")
                    if (item.isHighSugar) add(if (isEn) "High Sugar" else "Gula Tinggi")
                    if (!item.product.category.supportsNutrition) add(if (isEn) "Non-Food" else "Non-Makanan")
                }.joinToString(", ")
                val flagText = if (flags.isNotBlank()) " [$flags]" else ""
                appendLine(
                    "#${item.rank} ${item.product.name}: ${formatMoney(item.product.priceIdr, cur)} (${formatMoney(item.pricePer100Unit, cur)}$itemSuffix)$flagText"
                )
            }
        }.trim()
    }

    private val buyXGetYRegex = Regex(
        """(?:beli|buy)\s*(\d)\s*(?:gratis|free|get)\s*(\d)|\bb(\d)g(\d)\b""",
        RegexOption.IGNORE_CASE
    )
    private val addAmountGetTwoRegex = Regex(
        """tambah\s*(?:rp\.?\s*)?(\d{1,3}(?:[.,]\d{3})+|\d{3,5})\s*(?:dapat|dpt|get)\s*2\b""",
        RegexOption.IGNORE_CASE
    )
    private val buyNForTotalRegex = Regex(
        """(?:beli\s*)?([2-6])\s*(?:pcs|buah|botol|pack|pak|bungkus)?\s*(?:lebih\s*hemat\s*)?(?:hanya\s*)?rp\.?\s*(\d{1,3}(?:[.,]\d{3})+|\d{4,6})\b""",
        RegexOption.IGNORE_CASE
    )
    private val intlBuyNForTotalRegex = Regex(
        """\b([2-6])\s*for\s*(?:us\$|s\$|[\$€£¥])\s*(\d{1,4}(?:[.,]\d{1,2})?)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Step 3.1: Evaluates real multi-buy promos (Beli X Gratis Y, Buy X Get Y,
     * Tambah Rp K Dapat 2, Beli N Rp Total, 2 for $5) into effective per-pack and normalized unit prices.
     * Returns null if no multi-buy bundle rule is present or if math is not genuinely cheaper.
     */
    fun analyzePromoBundle(
        product: RawShelfProduct,
        currency: RetailCurrency = RetailCurrency.IDR,
        lang: AppLanguage = AppLanguage.ID
    ): PromoBundleAnalysis? {
        val text = listOfNotNull(product.promoLabelSeen, product.priceEvidence)
            .joinToString(" ")
            .trim()
        if (text.isBlank() || product.priceIdr <= 0.0 || product.netContentValue <= 0.0) return null

        val unitPrice = product.priceIdr
        var effectivePack: Double? = null
        var qty = 1

        val bxgy = buyXGetYRegex.find(text)
        if (bxgy != null) {
            val buy = (bxgy.groupValues[1].ifBlank { bxgy.groupValues[3] }).toIntOrNull()
            val free = (bxgy.groupValues[2].ifBlank { bxgy.groupValues[4] }).toIntOrNull()
            if (buy != null && free != null && buy in 1..6 && free in 1..4) {
                qty = buy + free
                effectivePack = (unitPrice * buy) / qty.toDouble()
            }
        }

        if (effectivePack == null) {
            val tambah = addAmountGetTwoRegex.find(text)
            if (tambah != null) {
                val extra = tambah.groupValues[1].replace(".", "").replace(",", "").toDoubleOrNull()
                if (extra != null && extra in 100.0..(unitPrice * 0.95)) {
                    qty = 2
                    effectivePack = (unitPrice + extra) / 2.0
                }
            }
        }

        if (effectivePack == null) {
            val bundle = buyNForTotalRegex.find(text)
            if (bundle != null) {
                val n = bundle.groupValues[1].toIntOrNull()
                val total = bundle.groupValues[2].replace(".", "").replace(",", "").toDoubleOrNull()
                if (n != null && total != null && n in 2..6 && total > unitPrice * 1.05 && total < unitPrice * n * 0.98) {
                    qty = n
                    effectivePack = total / n.toDouble()
                }
            }
        }

        if (effectivePack == null) {
            val intlBundle = intlBuyNForTotalRegex.find(text)
            if (intlBundle != null) {
                val n = intlBundle.groupValues[1].toIntOrNull()
                val total = intlBundle.groupValues[2].replace(",", ".").toDoubleOrNull()
                if (n != null && total != null && n in 2..6 && total > unitPrice * 1.05 && total < unitPrice * n * 0.98) {
                    qty = n
                    effectivePack = total / n.toDouble()
                }
            }
        }

        val resolvedPack = effectivePack ?: return null
        if (!resolvedPack.isFinite() || resolvedPack <= 0.0 || resolvedPack >= unitPrice * 0.98) return null
        val effPer100 = computeNormalizedUnitPrice(resolvedPack, product.netContentValue, product.netContentUnit)
        val suffix = unitPriceShortSuffix(product.netContentUnit)
        val isEn = lang == AppLanguage.EN
        return PromoBundleAnalysis(
            effectivePackPriceIdr = resolvedPack,
            effectivePricePer100Unit = effPer100,
            requiredQuantity = qty,
            summaryLabel = if (isEn) {
                "Bundle promo ($qty pcs): ${formatMoney(resolvedPack, currency)}/ea (${formatMoney(effPer100, currency)}$suffix)"
            } else {
                "Promo paket ($qty pcs): jatuh ${formatMoney(resolvedPack, currency)}/pcs (${formatMoney(effPer100, currency)}$suffix)"
            }
        )
    }

    /**
     * Step 3.3: Finds the best lower-sugar substitute on the SAME shelf for a high-sugar product
     * (same unit, >= 25% less sugar per 100ml/g, no avoided allergens, reasonable price).
     */
    fun findHealthierSubstitute(
        target: RankedProduct,
        analysis: ShelfAnalysisResult,
        dietPreferences: DietPreferences = DietPreferences()
    ): HealthierSubstituteRecommendation? {
        if (!target.product.category.supportsNutrition) return null
        if (!target.isHighSugar && target.sugarPer100Unit <= 8.0) return null
        if (target.sugarPer100Unit <= 1.0) return null

        val candidates = analysis.rankedProducts.filter { candidate ->
            candidate.product.id != target.product.id &&
                candidate.product.category.supportsNutrition &&
                candidate.product.netContentUnit == target.product.netContentUnit &&
                !candidate.isHighSugar &&
                candidate.sugarPer100Unit <= target.sugarPer100Unit * 0.75 &&
                candidate.pricePer100Unit <= target.pricePer100Unit * 1.45 &&
                AllergenDetector.findMatches(candidate.product, dietPreferences.avoidedAllergens).isEmpty()
        }
        val best = candidates.minWithOrNull(
            compareBy<RankedProduct> { it.sugarPer100Unit }.thenBy { it.pricePer100Unit }
        ) ?: return null

        val savedGrams = (target.sugarPer100Unit - best.sugarPer100Unit).coerceAtLeast(0.0)
        val savedPct = ((savedGrams / target.sugarPer100Unit) * 100.0).roundToInt().coerceIn(1, 100)
        val priceDiff = best.pricePer100Unit - target.pricePer100Unit
        return HealthierSubstituteRecommendation(
            substitute = best,
            sugarSavedPercent = savedPct,
            sugarSavedGramsPer100 = savedGrams,
            priceDiffPer100 = priceDiff
        )
    }

    /**
     * Step 3.4: Deterministic, strictly fact-based numeric bullets explaining WHY #1 won (never LLM prose).
     */
    fun buildWinnerFactReasons(
        analysis: ShelfAnalysisResult,
        dietPreferences: DietPreferences = DietPreferences(),
        lang: AppLanguage = AppLanguage.ID
    ): List<String> {
        val isEn = lang == AppLanguage.EN
        val cur = analysis.currency
        val winner = analysis.winner ?: return emptyList()
        val unit = winner.product.netContentUnit
        val suffix = unitPriceShortSuffix(unit)
        val sameUnitPeers = analysis.rankedProducts.filter { it.product.netContentUnit == unit }
        val reasons = mutableListOf<String>()

        if (sameUnitPeers.size >= 2) {
            val avgPrice = sameUnitPeers.map { it.pricePer100Unit }.average()
            if (avgPrice > 0.0 && winner.pricePer100Unit < avgPrice * 0.97) {
                val cheaperPct = (((avgPrice - winner.pricePer100Unit) / avgPrice) * 100.0).roundToInt()
                reasons.add(
                    if (isEn) "Unit price ${formatMoney(winner.pricePer100Unit, cur)}$suffix ($cheaperPct% below shelf average)"
                    else "Harga ${formatMoney(winner.pricePer100Unit, cur)}$suffix ($cheaperPct% lebih murah dari rata-rata rak)"
                )
            } else {
                reasons.add(
                    if (isEn) "Unit price ${formatMoney(winner.pricePer100Unit, cur)}$suffix across ${sameUnitPeers.size} comparable items"
                    else "Harga satuan ${formatMoney(winner.pricePer100Unit, cur)}$suffix dari ${sameUnitPeers.size} produk sejenis"
                )
            }
        } else {
            reasons.add(
                if (isEn) "Unit price ${formatMoney(winner.pricePer100Unit, cur)}$suffix"
                else "Harga satuan ${formatMoney(winner.pricePer100Unit, cur)}$suffix"
            )
        }

        if (winner.product.category.supportsNutrition) {
            val sugarSuffix = when (unit) {
                NetUnit.FL_OZ -> "/100ml"
                NetUnit.OZ, NetUnit.LB -> "/100g"
                else -> suffix
            }
            reasons.add(
                if (isEn) {
                    "Sugar ${formatDecimal(winner.sugarPer100Unit)}g$sugarSuffix • Protein ${formatDecimal(winner.product.proteinGPerPack)}g/pack"
                } else {
                    "Gula ${formatDecimal(winner.sugarPer100Unit)}g$sugarSuffix • Protein ${formatDecimal(winner.product.proteinGPerPack)}g/kemasan"
                }
            )
            if (dietPreferences.avoidedAllergens.isNotEmpty() &&
                AllergenDetector.findMatches(winner.product, dietPreferences.avoidedAllergens).isEmpty()
            ) {
                reasons.add(
                    if (isEn) "Free from your avoided allergens"
                    else "Bebas dari alergen yang kamu hindari"
                )
            }
        } else {
            reasons.add(
                if (isEn) "Non-food product ranked purely by unit price efficiency $suffix"
                else "Produk non-makanan dinilai murni dari efisiensi harga $suffix"
            )
        }

        analyzePromoBundle(winner.product, cur, lang)?.let { bundle ->
            reasons.add(bundle.summaryLabel)
        }
        return reasons.take(3)
    }

    fun evaluate(
        products: List<RawShelfProduct>,
        goal: ShoppingGoal,
        aiShelfSummary: String,
        duplicateMergedCount: Int = 0,
        skippedObscuredCount: Int = 0,
        onDeviceMatchedCount: Int = 0,
        llmCallsMade: Int = 0,
        modelUsed: String = "",
        dietPreferences: DietPreferences = DietPreferences(),
        currency: RetailCurrency = RetailCurrency.IDR,
        lang: AppLanguage = AppLanguage.ID
    ): ShelfAnalysisResult {
        if (products.isEmpty()) {
            return ShelfAnalysisResult(
                goal = goal,
                rankedProducts = emptyList(),
                winner = null,
                worstValue = null,
                heroSavingsBadge = "",
                heroReasonDetail = "",
                aiShelfSummary = aiShelfSummary,
                fakePromoCount = 0,
                overpricedCount = 0,
                highSugarCount = 0,
                maxPricePer100 = 0.0,
                minPricePer100 = 0.0,
                maxSugarPer100 = 0.0,
                maxProteinPer10k = 0.0,
                hasMixedUnits = false,
                duplicateMergedCount = duplicateMergedCount,
                skippedObscuredCount = skippedObscuredCount,
                onDeviceMatchedCount = onDeviceMatchedCount,
                llmCallsMade = llmCallsMade,
                modelUsed = modelUsed,
                currency = currency
            )
        }

        data class RawMetrics(
            val product: RawShelfProduct,
            val pricePer100: Double,
            val sugarPer100: Double,
            val proteinPer10k: Double
        )

        val metricsList = products.map { item ->
            val safeContent = if (item.netContentValue.isFinite()) {
                item.netContentValue.coerceAtLeast(0.1)
            } else 1.0
            val minPriceFloor = if (currency.decimals > 0) 0.05 else 100.0
            val safePrice = if (item.priceIdr.isFinite()) {
                item.priceIdr.coerceAtLeast(minPriceFloor)
            } else minPriceFloor
            val safeSugar = if (item.sugarGPerPack.isFinite()) {
                item.sugarGPerPack.coerceAtLeast(0.0)
            } else 0.0
            val safeProtein = if (item.proteinGPerPack.isFinite()) {
                item.proteinGPerPack.coerceAtLeast(0.0)
            } else 0.0

            val pricePer100 = computeNormalizedUnitPrice(safePrice, safeContent, item.netContentUnit)
            val sugarPer100 = when (item.netContentUnit) {
                NetUnit.PCS, NetUnit.ROLL -> safeSugar / safeContent
                NetUnit.FL_OZ, NetUnit.OZ, NetUnit.LB -> {
                    val metricContent = item.netContentUnit.toMetricMlOrG(safeContent).coerceAtLeast(1.0)
                    (safeSugar / metricContent) * 100.0
                }
                NetUnit.ML, NetUnit.G, NetUnit.SHEET -> (safeSugar / safeContent) * 100.0
            }
            val proteinPer10k = (safeProtein / safePrice) * 10_000.0
            RawMetrics(item, pricePer100, sugarPer100, proteinPer10k)
        }

        val distinctUnits = metricsList.map { it.product.netContentUnit }.toSet()
        val hasMixedUnits = distinctUnits.size > 1
        val nonFoodCount = metricsList.count { !it.product.category.supportsNutrition }
        val isAllNonFood = nonFoodCount == metricsList.size
        val hasMixedCategories = nonFoodCount in 1 until metricsList.size

        // Group price & sugar bounds by (ProductCategory, NetUnit) so Food 100g and Non-Food 100g
        // (or tissue per 100 lembar vs body wash per 100ml) NEVER distort each other's scores or fake-promo flags.
        val cohortBoundsByKey = metricsList.groupBy { it.product.category to it.product.netContentUnit }.mapValues { (_, group) ->
            val foodGroup = group.filter { it.product.category.supportsNutrition }
            val sugarSource = foodGroup.ifEmpty { group }
            UnitBounds(
                minPrice = group.minOf { it.pricePer100 },
                maxPrice = group.maxOf { it.pricePer100 },
                minSugar = sugarSource.minOf { it.sugarPer100 },
                maxSugar = sugarSource.maxOf { it.sugarPer100 },
                cohortSize = group.size
            )
        }

        val foodMetrics = metricsList.filter { it.product.category.supportsNutrition }
        val proteinSource = foodMetrics.ifEmpty { metricsList }

        val globalMinPrice = metricsList.minOf { it.pricePer100 }
        val globalMaxPrice = metricsList.maxOf { it.pricePer100 }
        val globalMaxSugar = (foodMetrics.ifEmpty { metricsList }).maxOf { it.sugarPer100 }
        val minProtein = proteinSource.minOf { it.proteinPer10k }
        val maxProtein = proteinSource.maxOf { it.proteinPer10k }

        fun normalize(value: Double, min: Double, max: Double, invert: Boolean): Double {
            if (max - min < 1e-6) return 1.0
            val ratio = ((value - min) / (max - min)).coerceIn(0.0, 1.0)
            return if (invert) 1.0 - ratio else ratio
        }

        val computed = metricsList.map { m ->
            val bounds = cohortBoundsByKey.getValue(m.product.category to m.product.netContentUnit)
            val supportsNutrition = m.product.category.supportsNutrition
            val promoBundle = analyzePromoBundle(m.product)
            val effectivePriceForPromoCheck = promoBundle?.effectivePricePer100Unit ?: m.pricePer100
            val matchedAllergens = AllergenDetector.findMatches(m.product, dietPreferences.avoidedAllergens)
            val hasAvoidedAllergen = matchedAllergens.isNotEmpty()

            val valueScore = normalize(m.pricePer100, bounds.minPrice, bounds.maxPrice, invert = true)
            val baseSmartScore = if (supportsNutrition) {
                val sugarScore = normalize(m.sugarPer100, bounds.minSugar, bounds.maxSugar, invert = true)
                val proteinScore = normalize(m.proteinPer10k, minProtein, maxProtein, invert = false)
                var combined = (valueScore * 45.0) + (sugarScore * 35.0) + (proteinScore * 20.0)
                if (dietPreferences.dailySugarLimitG <= 25 && m.product.sugarGPerPack > 25.0) {
                    combined = (combined - 12.0).coerceAtLeast(0.0)
                }
                if (hasAvoidedAllergen) {
                    combined = (combined - 45.0).coerceAtLeast(0.0)
                }
                combined
            } else {
                // Non-food products have no sugar/protein; Smart Score is 100% unit-price efficiency.
                valueScore * 100.0
            }

            val isOverpriced = bounds.minPrice > 0.0 && m.pricePer100 > bounds.minPrice * 1.15
            val hasPromo = !m.product.promoLabelSeen.isNullOrBlank()
            // Step 3.1: Genuine multi-buy bundles (e.g. Beli 2 Gratis 1 / Tambah Rp 1.000 Dapat 2)
            // whose effective per-100ml/g price is competitive are NEVER falsely accused as fake promos!
            val isPromoCompetitivelyPriced = bounds.minPrice > 0.0 &&
                effectivePriceForPromoCheck <= bounds.minPrice * 1.15
            val isFakePromo = isOverpriced && hasPromo && !isPromoCompetitivelyPriced

            // Never flag non-food items as high sugar. For PCS food items, use per-pack threshold only.
            val isHighSugar = if (!supportsNutrition) {
                false
            } else {
                when (m.product.netContentUnit) {
                    NetUnit.ML, NetUnit.G -> m.product.sugarGPerPack > 20.0 || m.sugarPer100 > 10.0
                    NetUnit.PCS, NetUnit.SHEET, NetUnit.ROLL, NetUnit.FL_OZ, NetUnit.OZ, NetUnit.LB -> m.product.sugarGPerPack > 20.0
                }
            }

            val percentMoreExpensive = if (bounds.minPrice > 0.0) {
                (((m.pricePer100 - bounds.minPrice) / bounds.minPrice) * 100.0)
                    .roundToInt()
                    .coerceAtLeast(0)
            } else {
                0
            }
            val isBestValue = abs(m.pricePer100 - bounds.minPrice) < 0.01

            val enrichedProduct = if (promoBundle != null && !m.product.shortInsight.contains("Promo paket", ignoreCase = true)) {
                m.product.copy(shortInsight = promoBundle.summaryLabel)
            } else {
                m.product
            }

            RankedProduct(
                product = enrichedProduct,
                rank = 0,
                pricePer100Unit = m.pricePer100,
                sugarPer100Unit = m.sugarPer100,
                proteinPer10kIdr = m.proteinPer10k,
                smartScore = baseSmartScore,
                isWinnerForGoal = false,
                isBestValueOverall = isBestValue,
                isFakePromo = isFakePromo,
                isOverpriced = isOverpriced,
                isHighSugar = isHighSugar,
                percentMoreExpensiveThanBest = percentMoreExpensive
            )
        }

        val hasAnyAllergenSafeEdible = dietPreferences.avoidedAllergens.isNotEmpty() &&
            computed.any { it.product.category.supportsNutrition && AllergenDetector.findMatches(it.product, dietPreferences.avoidedAllergens).isEmpty() }

        val comparator: Comparator<RankedProduct> = when (goal) {
            ShoppingGoal.PALING_HEMAT -> if (hasMixedUnits || hasMixedCategories) {
                // Fair mixed-shelf comparison: rank by within-cohort relative savings (%) and prefer
                // larger comparable cohorts over 1-item outliers so Rp 60/lembar never unfairly crushes Rp 7.000/100ml!
                compareBy<RankedProduct> { it.percentMoreExpensiveThanBest }
                    .thenByDescending { cohortBoundsByKey[it.product.category to it.product.netContentUnit]?.cohortSize ?: 1 }
                    .thenBy { it.pricePer100Unit }
            } else {
                compareBy<RankedProduct> { it.pricePer100Unit }
                    .thenBy { it.sugarPer100Unit }
            }
            ShoppingGoal.RENDAH_GULA -> if (isAllNonFood) {
                compareBy<RankedProduct> { it.pricePer100Unit }
            } else {
                compareBy<RankedProduct> { !it.product.category.supportsNutrition }
                    .thenBy { hasAnyAllergenSafeEdible && AllergenDetector.findMatches(it.product, dietPreferences.avoidedAllergens).isNotEmpty() }
                    .thenBy { it.sugarPer100Unit }
                    .thenBy { it.pricePer100Unit }
            }
            ShoppingGoal.TINGGI_PROTEIN -> if (isAllNonFood) {
                compareBy<RankedProduct> { it.pricePer100Unit }
            } else {
                compareBy<RankedProduct> { !it.product.category.supportsNutrition }
                    .thenBy { hasAnyAllergenSafeEdible && AllergenDetector.findMatches(it.product, dietPreferences.avoidedAllergens).isNotEmpty() }
                    .thenByDescending { it.proteinPer10kIdr }
                    .thenBy { it.pricePer100Unit }
            }
            ShoppingGoal.PILIHAN_CERDAS -> compareBy<RankedProduct> {
                hasAnyAllergenSafeEdible && AllergenDetector.findMatches(it.product, dietPreferences.avoidedAllergens).isNotEmpty()
            }.thenByDescending { it.smartScore }
                .thenBy { it.pricePer100Unit }
        }

        val sorted = computed.sortedWith(comparator).mapIndexed { idx, item ->
            item.copy(
                rank = idx + 1,
                isWinnerForGoal = idx == 0
            )
        }

        val winner = sorted.firstOrNull()
        val worstValue = sorted.maxByOrNull { it.pricePer100Unit }

        val (heroBadge, heroReason) = buildHeroVerdictCopy(goal, winner, worstValue, sorted, isAllNonFood, currency, lang)

        return ShelfAnalysisResult(
            goal = goal,
            rankedProducts = sorted,
            winner = winner,
            worstValue = worstValue,
            heroSavingsBadge = heroBadge,
            heroReasonDetail = heroReason,
            aiShelfSummary = aiShelfSummary,
            fakePromoCount = sorted.count { it.isFakePromo },
            overpricedCount = sorted.count { it.isOverpriced && !it.isFakePromo },
            highSugarCount = sorted.count { it.isHighSugar },
            maxPricePer100 = globalMaxPrice,
            minPricePer100 = globalMinPrice,
            maxSugarPer100 = globalMaxSugar,
            maxProteinPer10k = maxProtein,
            hasMixedUnits = hasMixedUnits,
            duplicateMergedCount = duplicateMergedCount,
            skippedObscuredCount = skippedObscuredCount,
            nonFoodCount = nonFoodCount,
            isAllNonFood = isAllNonFood,
            onDeviceMatchedCount = onDeviceMatchedCount,
            llmCallsMade = llmCallsMade,
            modelUsed = modelUsed,
            currency = currency
        )
    }

    private data class UnitBounds(
        val minPrice: Double,
        val maxPrice: Double,
        val minSugar: Double,
        val maxSugar: Double,
        val cohortSize: Int = 1
    )

    private fun buildHeroVerdictCopy(
        goal: ShoppingGoal,
        winner: RankedProduct?,
        worstValue: RankedProduct?,
        sorted: List<RankedProduct>,
        isAllNonFood: Boolean,
        currency: RetailCurrency = RetailCurrency.IDR,
        lang: AppLanguage = AppLanguage.ID
    ): Pair<String, String> {
        if (winner == null) return "" to ""
        val unitEnum = winner.product.netContentUnit
        val denom = unitPriceDenominatorLabel(unitEnum, lang)
        val suffix = unitPriceShortSuffix(unitEnum, lang)
        val sameUnitPeers = sorted.filter {
            it.product.netContentUnit == unitEnum && it.product.category == winner.product.category
        }
        val comparableWorst = sameUnitPeers.maxByOrNull { it.pricePer100Unit } ?: worstValue
        val foodPeers = sorted.filter { it.product.category.supportsNutrition }
        val sameUnitFoodPeers = foodPeers.filter { it.product.netContentUnit == unitEnum }
        val isEn = lang == AppLanguage.EN

        if (isAllNonFood && (goal == ShoppingGoal.RENDAH_GULA || goal == ShoppingGoal.TINGGI_PROTEIN)) {
            val badge = if (comparableWorst != null && comparableWorst.product.id != winner.product.id && comparableWorst.pricePer100Unit > winner.pricePer100Unit) {
                val savings = comparableWorst.pricePer100Unit - winner.pricePer100Unit
                val pct = ((savings / comparableWorst.pricePer100Unit) * 100.0).roundToInt()
                if (isEn) "Save ${formatMoney(savings, currency)} $denom ($pct% cheaper)"
                else "Hemat ${formatMoney(savings, currency)} $denom ($pct% lebih murah)"
            } else {
                if (isEn) "Best unit price: ${formatMoney(winner.pricePer100Unit, currency)} $denom"
                else "Harga unit terbaik: ${formatMoney(winner.pricePer100Unit, currency)} $denom"
            }
            val reason = if (isEn) {
                "Non-food items have no nutrition facts, so ranking automatically focuses on best unit price $denom."
            } else {
                "Bukan makanan/minuman, sehingga gula & protein tidak berlaku. Peringkat otomatis difokuskan ke harga paling hemat $denom."
            }
            return badge to reason
        }

        return when (goal) {
            ShoppingGoal.PALING_HEMAT -> {
                if (comparableWorst != null && comparableWorst.product.id != winner.product.id && comparableWorst.pricePer100Unit > winner.pricePer100Unit) {
                    val savings = comparableWorst.pricePer100Unit - winner.pricePer100Unit
                    val pct = ((savings / comparableWorst.pricePer100Unit) * 100.0).roundToInt()
                    val badge = if (isEn) "Save ${formatMoney(savings, currency)} $denom ($pct% cheaper vs highest)"
                    else "Hemat ${formatMoney(savings, currency)} $denom ($pct% lebih murah dari opsi termahal)"
                    val reason = if (isEn) "${formatMoney(winner.pricePer100Unit, currency)}$suffix vs ${formatMoney(comparableWorst.pricePer100Unit, currency)}$suffix on ${comparableWorst.product.name}."
                    else "${formatMoney(winner.pricePer100Unit, currency)}$suffix vs ${formatMoney(comparableWorst.pricePer100Unit, currency)}$suffix pada ${comparableWorst.product.name}."
                    badge to reason
                } else {
                    (if (isEn) "Best unit price: ${formatMoney(winner.pricePer100Unit, currency)} $denom"
                    else "Harga unit terbaik: ${formatMoney(winner.pricePer100Unit, currency)} $denom") to
                        (if (isEn) "Best unit value across all detected products on this shelf."
                        else "Paling hemat dibandingkan seluruh produk yang terdeteksi di rak.")
                }
            }
            ShoppingGoal.RENDAH_GULA -> {
                val highestSugar = sameUnitFoodPeers.maxByOrNull { it.sugarPer100Unit }
                    ?: foodPeers.maxByOrNull { it.sugarPer100Unit }
                if (highestSugar != null && highestSugar.product.id != winner.product.id && highestSugar.sugarPer100Unit > winner.sugarPer100Unit) {
                    val diff = highestSugar.sugarPer100Unit - winner.sugarPer100Unit
                    val pct = ((diff / highestSugar.sugarPer100Unit) * 100.0).roundToInt()
                    val badge = if (isEn) "${formatDecimal(diff)}g less sugar $denom ($pct% lower)"
                    else "${formatDecimal(diff)}g lebih sedikit gula $denom ($pct% lebih rendah)"
                    val reason = if (isEn) "Only ${formatDecimal(winner.sugarPer100Unit)}g sugar$suffix vs ${formatDecimal(highestSugar.sugarPer100Unit)}g on ${highestSugar.product.name}."
                    else "Hanya ${formatDecimal(winner.sugarPer100Unit)}g gula$suffix vs ${formatDecimal(highestSugar.sugarPer100Unit)}g pada ${highestSugar.product.name}."
                    badge to reason
                } else {
                    (if (isEn) "Lowest sugar: ${formatDecimal(winner.sugarPer100Unit)}g $denom"
                    else "Kadar gula terendah: ${formatDecimal(winner.sugarPer100Unit)}g $denom") to
                        (if (isEn) "Safest option for keeping daily sugar intake low."
                        else "Opsi paling aman untuk menjaga asupan gula harian.")
                }
            }
            ShoppingGoal.TINGGI_PROTEIN -> {
                val lowestProt = foodPeers.minByOrNull { it.proteinPer10kIdr }
                if (lowestProt != null && lowestProt.product.id != winner.product.id && winner.proteinPer10kIdr > lowestProt.proteinPer10kIdr) {
                    val diff = winner.proteinPer10kIdr - lowestProt.proteinPer10kIdr
                    val spendUnit = if (currency.decimals > 0) 10.0 else 10_000.0
                    val spendScale = spendUnit / 10_000.0
                    val diffScaled = diff * spendScale
                    val badge = if (isEn) "+${formatDecimal(diffScaled)}g more protein per ${formatMoney(spendUnit, currency)}"
                    else "+${formatDecimal(diff)}g protein lebih banyak per Rp 10.000"
                    val reason = if (isEn) "Delivers ${formatDecimal(winner.product.proteinGPerPack)}g protein/pack at ${formatMoney(winner.pricePer100Unit, currency)}$suffix."
                    else "Menghasilkan ${formatDecimal(winner.proteinPer10kIdr)}g protein/Rp 10rb (${formatDecimal(winner.product.proteinGPerPack)}g per kemasan)."
                    badge to reason
                } else {
                    (if (isEn) "Top protein efficiency: ${formatDecimal(winner.product.proteinGPerPack)}g/pack"
                    else "Protein paling efisien: ${formatDecimal(winner.proteinPer10kIdr)}g per Rp 10.000") to
                        (if (isEn) "Contains ${formatDecimal(winner.product.proteinGPerPack)}g protein at ${formatMoney(winner.product.priceIdr, currency)}."
                        else "Mengandung ${formatDecimal(winner.product.proteinGPerPack)}g protein dengan harga ${formatMoney(winner.product.priceIdr, currency)}.")
                }
            }
            ShoppingGoal.PILIHAN_CERDAS -> {
                val pctScore = winner.smartScore.roundToInt()
                val savingsPart = if (comparableWorst != null && comparableWorst.product.id != winner.product.id && comparableWorst.pricePer100Unit > winner.pricePer100Unit) {
                    val savings = comparableWorst.pricePer100Unit - winner.pricePer100Unit
                    val pct = ((savings / comparableWorst.pricePer100Unit) * 100.0).roundToInt()
                    if (isEn) " • Save $pct% $denom" else " • Hemat $pct% $denom"
                } else ""
                if (!winner.product.category.supportsNutrition) {
                    val badge = if (isEn) "Value Score $pctScore/100$savingsPart" else "Skor Hemat $pctScore/100$savingsPart"
                    val reason = if (isEn) "Non-food product: ranked by unit-price efficiency (${formatMoney(winner.pricePer100Unit, currency)}$suffix)."
                    else "Produk non-makanan: dinilai dari efisiensi harga (${formatMoney(winner.pricePer100Unit, currency)}$suffix), tanpa perhitungan gizi."
                    badge to reason
                } else {
                    val badge = if (isEn) "Smart Score $pctScore/100$savingsPart" else "Skor Cerdas $pctScore/100$savingsPart"
                    val reason = if (isEn) "${formatMoney(winner.pricePer100Unit, currency)}$suffix, ${formatDecimal(winner.sugarPer100Unit)}g sugar$suffix, ${formatDecimal(winner.product.proteinGPerPack)}g protein."
                    else "${formatMoney(winner.pricePer100Unit, currency)}$suffix, ${formatDecimal(winner.sugarPer100Unit)}g gula$suffix, ${formatDecimal(winner.product.proteinGPerPack)}g protein."
                    badge to reason
                }
            }
        }
    }
}
