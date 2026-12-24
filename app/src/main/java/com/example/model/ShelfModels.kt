package com.example.model

enum class ShoppingGoal(
    val title: String,
    val subtitle: String,
    val winnerBadge: String
) {
    PALING_HEMAT(
        title = "Paling Hemat",
        subtitle = "Harga termurah per 100ml/100g",
        winnerBadge = "#1 TERHEMAT"
    ),
    RENDAH_GULA(
        title = "Rendah Gula",
        subtitle = "Gula paling rendah per 100ml/100g",
        winnerBadge = "#1 RENDAH GULA"
    ),
    TINGGI_PROTEIN(
        title = "Tinggi Protein",
        subtitle = "Protein tertinggi per Rp 10.000",
        winnerBadge = "#1 TINGGI PROTEIN"
    ),
    PILIHAN_CERDAS(
        title = "Pilihan Cerdas",
        subtitle = "Skor seimbang: hemat + lebih sehat",
        winnerBadge = "#1 PILIHAN CERDAS"
    )
}

enum class NetUnit(val symbol: String) {
    ML("ml"),
    G("g"),
    PCS("pcs"),
    SHEET("lembar"),
    ROLL("roll"),
    FL_OZ("fl oz"),
    OZ("oz"),
    LB("lb");

    fun compatibleMetricUnit(): NetUnit = when (this) {
        FL_OZ -> ML
        OZ, LB -> G
        else -> this
    }

    fun toMetricMlOrG(value: Double): Double = when (this) {
        FL_OZ -> value * 29.5735
        OZ -> value * 28.3495
        LB -> value * 453.592
        else -> value
    }

    companion object {
        fun fromRaw(raw: String?): NetUnit = when (raw?.trim()?.lowercase()) {
            "ml", "l", "liter" -> ML
            "g", "gr", "gram", "kg" -> G
            "fl oz", "fl. oz", "floz", "fl_oz" -> FL_OZ
            "oz", "ounce", "ounces" -> OZ
            "lb", "lbs", "pound", "pounds" -> LB
            "lembar", "lbr", "sheet", "sheets", "helai" -> SHEET
            "roll", "rol", "rolls", "gulung" -> ROLL
            "pcs", "pc", "buah", "biji", "sachet", "pak", "pack", "ct", "count" -> PCS
            else -> ML
        }
    }
}

data class BoundingBox(
    val ymin: Int,
    val xmin: Int,
    val ymax: Int,
    val xmax: Int
) {
    val safeYmin: Int get() = ymin.coerceIn(0, 999)
    val safeXmin: Int get() = xmin.coerceIn(0, 999)
    val safeYmax: Int get() = ymax.coerceIn(safeYmin + 1, 1000)
    val safeXmax: Int get() = xmax.coerceIn(safeXmin + 1, 1000)

    val topFraction: Float get() = safeYmin / 1000f
    val leftFraction: Float get() = safeXmin / 1000f
    val heightFraction: Float get() = (safeYmax - safeYmin) / 1000f
    val widthFraction: Float get() = (safeXmax - safeXmin) / 1000f
}

enum class NutritionSource(val displayLabel: String) {
    CLOUD_CATALOG("Katalog Resmi BPOM"),
    OPEN_FOOD_FACTS("Open Food Facts"),
    SCANNED_LABEL("Foto Tabel Gizi"),
    AI_ESTIMATE("Estimasi AI"),
    NOT_APPLICABLE("Tidak Berlaku")
}

data class NutritionDetails(
    val fatGPerPack: Double? = null,
    val saturatedFatGPerPack: Double? = null,
    val carbsGPerPack: Double? = null,
    val sodiumMgPerPack: Double? = null,
    val fiberGPerPack: Double? = null,
    val servingSizeText: String? = null,
    val servingsPerPack: Double? = null,
    val ingredientsText: String? = null,
    val barcode: String? = null,
    val sourceNote: String? = null
) {
    val hasExtendedMacros: Boolean
        get() = fatGPerPack != null || saturatedFatGPerPack != null ||
            carbsGPerPack != null || sodiumMgPerPack != null || fiberGPerPack != null
}

enum class ProductCategory(
    val displayLabel: String,
    val supportsNutrition: Boolean
) {
    FOOD_BEVERAGE("Makanan & Minuman", supportsNutrition = true),
    NON_FOOD("Non-Makanan", supportsNutrition = false);

    companion object {
        fun fromRaw(raw: String?): ProductCategory = when (raw?.trim()?.lowercase()) {
            "non_food", "non-food", "nonfood", "household", "personal_care", "toiletries", "non_makanan" -> NON_FOOD
            else -> FOOD_BEVERAGE
        }
    }
}

enum class DetectionConfidence {
    HIGH,
    MEDIUM,
    LOW;

    companion object {
        fun fromRaw(raw: String?): DetectionConfidence = when (raw?.trim()?.lowercase()) {
            "high", "tinggi" -> HIGH
            "low", "rendah" -> LOW
            else -> MEDIUM
        }
    }
}

enum class ProductSubCategory(val displayLabel: String) {
    BEVERAGE("Minuman"),
    DAIRY("Susu & Olahan"),
    SNACK("Camilan"),
    NOODLE("Mi & Instan"),
    PANTRY("Bahan Masak"),
    SKINCARE("Skincare"),
    HAIR_BODY("Perawatan Tubuh & Rambut"),
    ORAL_CARE("Perawatan Gigi"),
    LAUNDRY_CLEANING("Deterjen & Kebersihan"),
    TISSUE_HYGIENE("Tisu & Kebersihan Diri"),
    BABY_DIAPERS("Bayi & Popok"),
    PET_FOOD("Makanan Hewan"),
    HOUSEHOLD("Rumah Tangga"),
    OTHER("Lainnya");

    companion object {
        fun infer(brand: String, name: String, category: ProductCategory): ProductSubCategory {
            val text = "$brand $name".lowercase()
            if (category == ProductCategory.NON_FOOD) {
                return when {
                    listOf("whiskas", "me-o", "meo", "pedigree", "royal canin", "royalcanin", "friskies", "felibite", "kucing", "anjing", "cat food", "dog food", "pet").any { it in text } -> PET_FOOD
                    listOf("paseo", "nice", "jolly", "tessa", "montiss", "livi", "mitu", "tisu", "tissue", "pembalut", "laurier", "charm", "softex", "protex").any { it in text } -> TISSUE_HYGIENE
                    listOf("mamypoko", "sweety", "merries", "pampers", "makuku", "baby happy", "popok", "diaper", "zwitsal", "cussons", "my baby", "telon").any { it in text } -> BABY_DIAPERS
                    listOf("pepsodent", "sensodyne", "closeup", "close up", "ciptadent", "formula", "listerine", "oral-b", "oral b", "pasta gigi", "sikat gigi", "odol").any { it in text } -> ORAL_CARE
                    listOf("wardah", "garnier", "skintific", "glad2glow", "emina", "hanasui", "kahf", "ponds", "pond's", "scarlett", "sunscreen", "serum", "micellar", "facial", "face wash", "toner", "moisturizer").any { it in text } -> SKINCARE
                    listOf("pantene", "sunsilk", "clear", "head & shoulders", "zinc", "rejoice", "tresemme", "serasoft", "emeron", "ellips", "lifebuoy", "dettol", "biore", "nuvo", "shinzui", "lux", "giv", "dove", "rexona", "nivea", "vaseline", "citra", "marina", "axe", "posh", "gatsby", "shampoo", "sampo", "sabun", "body wash", "lotion", "deodorant").any { it in text } -> HAIR_BODY
                    listOf("rinso", "attack", "jaz1", "daia", "soklin", "so klin", "molto", "downy", "kispray", "rapika", "sunlight", "mama lemon", "mama lime", "wipol", "super pell", "vixal", "harpic", "porstex", "mr muscle", "cling", "sos", "gentle gen", "sayang", "boom", "royale", "deterjen", "pelembut", "pewangi", "cuci piring", "pembersih").any { it in text } -> LAUNDRY_CLEANING
                    else -> HOUSEHOLD
                }
            }
            return when {
                listOf("susu", "milk", "uht", "yogurt", "yoghurt", "yakult", "cimory", "ultra", "frisian", "indomilk", "greenfields", "bear brand", "dancow", "oatside", "keju", "cheese").any { it in text } -> DAIRY
                listOf("indomie", "sedaap", "pop mie", "sarimi", "supermi", "lemonilo", "samyang", "nongshim", "mie", "mi goreng", "bihun").any { it in text } -> NOODLE
                listOf("teh", "tea", "kopi", "coffee", "air mineral", "aqua", "le minerale", "cleo", "pocari", "mizone", "isoplus", "hydro coco", "buavita", "floridina", "coca", "sprite", "fanta", "jus", "juice", "minuman", "soda", "sirup").any { it in text } -> BEVERAGE
                listOf("kecap", "sambal", "saos", "saus", "minyak goreng", "bimoli", "sania", "tropical", "sunco", "bango", "royco", "masako", "saori", "sajiku", "tepung", "gula pasir", "beras", "margarin", "blue band").any { it in text } -> PANTRY
                else -> SNACK
            }
        }
    }
}

data class RawShelfProduct(
    val id: String,
    val name: String,
    val priceIdr: Double,
    val isPriceEstimated: Boolean,
    val netContentValue: Double,
    val netContentUnit: NetUnit,
    val promoLabelSeen: String?,
    val sugarGPerPack: Double,
    val proteinGPerPack: Double,
    val caloriesKcalPerPack: Double,
    val isNutritionEstimated: Boolean,
    val box2d: BoundingBox,
    val shortInsight: String,
    val isUserEdited: Boolean = false,
    val brand: String = "",
    val priceEvidence: String? = null,
    val facingCount: Int = 1,
    val isNutritionVerified: Boolean = false,
    val confidence: DetectionConfidence = DetectionConfidence.HIGH,
    val category: ProductCategory = ProductCategory.FOOD_BEVERAGE,
    val nutritionSource: NutritionSource = NutritionSource.AI_ESTIMATE,
    val nutritionDetails: NutritionDetails = NutritionDetails(),
    val subCategory: ProductSubCategory = ProductSubCategory.OTHER,
    val packFormatLabel: String? = null
)

data class GeminiShelfResponse(
    val products: List<RawShelfProduct>,
    val shelfSummary: String,
    val duplicateMergedCount: Int = 0,
    val skippedObscuredCount: Int = 0,
    val onDeviceMatchedCount: Int = 0,
    val llmCallsMade: Int = 0,
    val modelUsed: String = "",
    val detectorBoxesFound: Int = 0,
    val detectedCurrency: RetailCurrency? = null
)

data class RankedProduct(
    val product: RawShelfProduct,
    val rank: Int,
    val pricePer100Unit: Double,
    val sugarPer100Unit: Double,
    val proteinPer10kIdr: Double,
    val smartScore: Double,
    val isWinnerForGoal: Boolean,
    val isBestValueOverall: Boolean,
    val isFakePromo: Boolean,
    val isOverpriced: Boolean,
    val isHighSugar: Boolean,
    val percentMoreExpensiveThanBest: Int
) {
    val isTrapOrWarning: Boolean get() = isFakePromo || isOverpriced || isHighSugar
}

data class ShelfAnalysisResult(
    val goal: ShoppingGoal,
    val rankedProducts: List<RankedProduct>,
    val winner: RankedProduct?,
    val worstValue: RankedProduct?,
    val heroSavingsBadge: String,
    val heroReasonDetail: String,
    val aiShelfSummary: String,
    val fakePromoCount: Int,
    val overpricedCount: Int,
    val highSugarCount: Int,
    val maxPricePer100: Double,
    val minPricePer100: Double,
    val maxSugarPer100: Double,
    val maxProteinPer10k: Double,
    val hasMixedUnits: Boolean = false,
    val duplicateMergedCount: Int = 0,
    val skippedObscuredCount: Int = 0,
    val nonFoodCount: Int = 0,
    val isAllNonFood: Boolean = false,
    val onDeviceMatchedCount: Int = 0,
    val llmCallsMade: Int = 0,
    val modelUsed: String = "",
    val currency: RetailCurrency = RetailCurrency.IDR
)

enum class ComparisonViewMode {
    CARDS,
    TABLE
}

enum class ProductFilter(val label: String) {
    SEMUA("Semua"),
    PROMO_JEBAKAN("Promo Jebakan"),
    RENDAH_GULA("Rendah Gula"),
    TERVERIFIKASI("Gizi Terverifikasi")
}
