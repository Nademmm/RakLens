package com.example.model

enum class AllergenOption(
    val id: String,
    val label: String,
    val keywords: List<String>
) {
    MILK(
        id = "milk",
        label = "Susu / Laktosa",
        keywords = listOf(
            "susu", "milk", "whey", "laktosa", "lactose", "kasein", "casein",
            "keju", "cheese", "mentega", "butter", "krim", "cream", "yogurt", "yoghurt"
        )
    ),
    NUTS(
        id = "nuts",
        label = "Kacang",
        keywords = listOf(
            "kacang", "peanut", "almond", "mede", "cashew", "hazelnut", "walnut", "pistachio"
        )
    ),
    SOY(
        id = "soy",
        label = "Kedelai",
        keywords = listOf(
            "kedelai", "soy", "soya", "lesitin kedelai", "soy lecithin", "tahu", "tempe"
        )
    ),
    GLUTEN(
        id = "gluten",
        label = "Gluten / Gandum",
        keywords = listOf(
            "gandum", "terigu", "wheat", "gluten", "barley", "oat", "malt"
        )
    ),
    EGG(
        id = "egg",
        label = "Telur",
        keywords = listOf("telur", "egg", "albumin")
    ),
    CAFFEINE(
        id = "caffeine",
        label = "Kafein",
        keywords = listOf(
            "kopi", "coffee", "kafein", "caffeine", "teh", "tea", "matcha",
            "guarana", "taurin", "kakao", "cocoa", "cokelat", "coklat"
        )
    ),
    ARTIFICIAL_SWEETENER(
        id = "sweetener",
        label = "Pemanis Buatan",
        keywords = listOf(
            "sukralosa", "sucralose", "aspartam", "aspartame", "asesulfam",
            "acesulfame", "sakarin", "saccharin", "siklamat", "cyclamate", "pemanis buatan"
        )
    )
}

data class DietPreferences(
    val dailySugarLimitG: Int = 50,
    val avoidedAllergens: Set<AllergenOption> = emptySet()
)

data class AllergenMatch(
    val allergen: AllergenOption,
    val matchedTerms: List<String>
)

object AllergenDetector {

    fun findMatches(
        product: RawShelfProduct,
        avoided: Set<AllergenOption>
    ): List<AllergenMatch> {
        if (avoided.isEmpty() || !product.category.supportsNutrition) return emptyList()
        val corpus = buildString {
            append(product.name.lowercase())
            val ingredients = product.nutritionDetails.ingredientsText
            if (!ingredients.isNullOrBlank()) {
                append(' ')
                append(ingredients.lowercase())
            }
        }
        val tokens = corpus
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .toSet()

        return avoided.mapNotNull { option ->
            val matched = option.keywords.filter { keyword ->
                if (' ' in keyword) {
                    keyword in corpus
                } else {
                    keyword in tokens
                }
            }
            if (matched.isNotEmpty()) {
                AllergenMatch(allergen = option, matchedTerms = matched.distinct().take(3))
            } else {
                null
            }
        }
    }
}
