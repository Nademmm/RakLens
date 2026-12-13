package com.example.domain

import com.example.model.NetUnit
import com.example.model.RawShelfProduct
import kotlin.math.roundToInt

/**
 * Verified nutrition reference per 100ml or 100g from official Indonesian retail packaging (BPOM labels).
 * Used to calibrate per-pack sugar, protein, and calorie totals deterministically so LLM serving-size
 * multiplication errors never corrupt nutrition comparisons.
 *
 * Matching is intentionally strict (required + forbidden variant tokens) so a low-sugar or flavored
 * variant is never miscalibrated against a regular variant.
 */
object IndonesianProductCatalog {

    data class NutritionProfile(
        val canonicalName: String,
        val unit: NetUnit,
        val requiredTokens: List<String>,
        val anyOfTokens: List<String> = emptyList(),
        val forbiddenTokens: List<String> = emptyList(),
        val sugarPer100: Double,
        val proteinPer100: Double,
        val caloriesPer100: Double
    )

    private val entries: List<NutritionProfile> = listOf(
        // === DAIRY & UHT MILK (per 100ml) ===
        NutritionProfile(
            canonicalName = "Ultra Milk Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "strawberry", "taro", "karamel", "caramel", "moka", "mocha", "low", "fat", "rendah"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 60.0
        ),
        NutritionProfile(
            canonicalName = "Ultra Milk Low Fat Plain",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk", "low", "fat"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 44.0
        ),
        NutritionProfile(
            canonicalName = "Ultra Milk Cokelat",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk"),
            anyOfTokens = listOf("cokelat", "coklat", "chocolate"),
            forbiddenTokens = listOf("low", "fat"),
            sugarPer100 = 10.4,
            proteinPer100 = 3.2,
            caloriesPer100 = 80.0
        ),
        NutritionProfile(
            canonicalName = "Ultra Milk Stroberi",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk"),
            anyOfTokens = listOf("stroberi", "strawberry"),
            sugarPer100 = 10.0,
            proteinPer100 = 2.8,
            caloriesPer100 = 72.0
        ),
        NutritionProfile(
            canonicalName = "Indomilk UHT Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("indomilk", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "strawberry", "banana", "pisang", "melon", "vanila", "vanilla"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 60.0
        ),
        NutritionProfile(
            canonicalName = "Indomilk UHT Cokelat",
            unit = NetUnit.ML,
            requiredTokens = listOf("indomilk"),
            anyOfTokens = listOf("cokelat", "coklat", "chocolate"),
            forbiddenTokens = listOf("kental", "manis", "skm", "kaleng"),
            sugarPer100 = 9.5,
            proteinPer100 = 2.6,
            caloriesPer100 = 74.0
        ),
        NutritionProfile(
            canonicalName = "Frisian Flag UHT Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("frisian", "flag", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "strawberry", "kental", "manis"),
            sugarPer100 = 4.9,
            proteinPer100 = 3.1,
            caloriesPer100 = 62.0
        ),
        NutritionProfile(
            canonicalName = "Frisian Flag UHT Cokelat",
            unit = NetUnit.ML,
            requiredTokens = listOf("frisian", "flag"),
            anyOfTokens = listOf("cokelat", "coklat", "chocolate"),
            forbiddenTokens = listOf("kental", "manis", "low", "fat"),
            sugarPer100 = 9.8,
            proteinPer100 = 2.7,
            caloriesPer100 = 76.0
        ),
        NutritionProfile(
            canonicalName = "Bear Brand Susu Steril",
            unit = NetUnit.ML,
            requiredTokens = listOf("bear", "brand"),
            forbiddenTokens = listOf("gold", "malt", "tea"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 63.5
        ),
        NutritionProfile(
            canonicalName = "Greenfields Fresh / UHT Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("greenfields", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "low", "skimmed"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.4,
            caloriesPer100 = 64.0
        ),
        NutritionProfile(
            canonicalName = "Cimory Fresh Milk Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("cimory", "full", "cream"),
            forbiddenTokens = listOf("yogurt", "yoghurt", "squeeze", "cokelat", "coklat", "matcha", "cashew", "almond", "bebas"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 60.0
        ),
        NutritionProfile(
            canonicalName = "Milo UHT Active-Go",
            unit = NetUnit.ML,
            requiredTokens = listOf("milo"),
            forbiddenTokens = listOf("bubuk", "sachet", "kaleng", "less", "sugar", "zero"),
            sugarPer100 = 8.9,
            proteinPer100 = 2.8,
            caloriesPer100 = 78.0
        ),
        NutritionProfile(
            canonicalName = "Yakult Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("yakult"),
            forbiddenTokens = listOf("light", "less", "mangga", "mango"),
            sugarPer100 = 15.4,
            proteinPer100 = 1.2,
            caloriesPer100 = 77.0
        ),

        // === READY-TO-DRINK TEA & COFFEE (per 100ml) ===
        NutritionProfile(
            canonicalName = "Teh Pucuk Harum Less Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("pucuk", "less", "sugar"),
            sugarPer100 = 4.3,
            proteinPer100 = 0.0,
            caloriesPer100 = 17.0
        ),
        NutritionProfile(
            canonicalName = "Teh Pucuk Harum Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("pucuk"),
            forbiddenTokens = listOf("less", "sugar", "rendah"),
            sugarPer100 = 7.4,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.6
        ),
        NutritionProfile(
            canonicalName = "Frestea Jasmine / Melati / Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("frestea"),
            forbiddenTokens = listOf("apel", "apple", "lemon", "markisa", "passion", "madu", "honey", "green", "hijau", "nusantara", "less", "zero"),
            sugarPer100 = 7.1,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.6
        ),
        NutritionProfile(
            canonicalName = "Frestea Apel / Lemon / Markisa / Madu",
            unit = NetUnit.ML,
            requiredTokens = listOf("frestea"),
            anyOfTokens = listOf("apel", "apple", "lemon", "markisa", "passion", "madu", "honey", "green", "hijau"),
            forbiddenTokens = listOf("less", "zero"),
            sugarPer100 = 8.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 32.0
        ),
        NutritionProfile(
            canonicalName = "Teh Botol Sosro Tawar",
            unit = NetUnit.ML,
            requiredTokens = listOf("sosro", "tawar"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0
        ),
        NutritionProfile(
            canonicalName = "Teh Botol Sosro Less Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("sosro", "less"),
            sugarPer100 = 4.4,
            proteinPer100 = 0.0,
            caloriesPer100 = 18.0
        ),
        NutritionProfile(
            canonicalName = "Teh Botol Sosro Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("teh", "botol", "sosro"),
            forbiddenTokens = listOf("tawar", "less", "sugar", "rendah"),
            sugarPer100 = 8.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 32.0
        ),
        NutritionProfile(
            canonicalName = "Ichi Ocha Teh Hijau",
            unit = NetUnit.ML,
            requiredTokens = listOf("ichi", "ocha"),
            forbiddenTokens = listOf("tawar", "unsweetened"),
            sugarPer100 = 6.9,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.0
        ),
        NutritionProfile(
            canonicalName = "Golda Coffee Dolce Latte",
            unit = NetUnit.ML,
            requiredTokens = listOf("golda"),
            forbiddenTokens = listOf("cappuccino", "black", "americano"),
            sugarPer100 = 9.5,
            proteinPer100 = 1.0,
            caloriesPer100 = 65.0
        ),
        NutritionProfile(
            canonicalName = "Nescafe Ready To Drink Original / Latte",
            unit = NetUnit.ML,
            requiredTokens = listOf("nescafe"),
            anyOfTokens = listOf("original", "latte", "cappuccino", "caramel", "mocha"),
            forbiddenTokens = listOf("black", "ice", "americano", "sachet", "classic", "bubuk"),
            sugarPer100 = 7.7,
            proteinPer100 = 1.3,
            caloriesPer100 = 54.0
        ),

        // === WATER, ISOTONIC & JUICE (per 100ml) ===
        NutritionProfile(
            canonicalName = "Air Mineral (Aqua / Le Minerale / Cleo / Vit / Crystalin / Nestle)",
            unit = NetUnit.ML,
            requiredTokens = emptyList(),
            anyOfTokens = listOf("aqua", "minerale", "cleo", "crystalin", "pristine", "ades", "amidis"),
            forbiddenTokens = listOf("rasa", "flavor", "sparkling", "vitamin", "lemon", "jeruk", "teh", "susu"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0
        ),
        NutritionProfile(
            canonicalName = "Pocari Sweat",
            unit = NetUnit.ML,
            requiredTokens = listOf("pocari"),
            sugarPer100 = 6.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 26.0
        ),
        NutritionProfile(
            canonicalName = "Mizone",
            unit = NetUnit.ML,
            requiredTokens = listOf("mizone"),
            sugarPer100 = 3.6,
            proteinPer100 = 0.0,
            caloriesPer100 = 16.0
        ),
        NutritionProfile(
            canonicalName = "Hydro Coco Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("hydro", "coco"),
            forbiddenTokens = listOf("vita", "lemon"),
            sugarPer100 = 4.8,
            proteinPer100 = 0.0,
            caloriesPer100 = 24.0
        ),
        NutritionProfile(
            canonicalName = "Floridina Orange",
            unit = NetUnit.ML,
            requiredTokens = listOf("floridina"),
            sugarPer100 = 9.7,
            proteinPer100 = 0.0,
            caloriesPer100 = 40.0
        ),
        NutritionProfile(
            canonicalName = "Coca-Cola Zero Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("coca", "zero"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0
        ),
        NutritionProfile(
            canonicalName = "Coca-Cola Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("coca", "cola"),
            forbiddenTokens = listOf("zero", "diet", "light"),
            sugarPer100 = 10.8,
            proteinPer100 = 0.0,
            caloriesPer100 = 44.0
        ),
        NutritionProfile(
            canonicalName = "Sprite Zero",
            unit = NetUnit.ML,
            requiredTokens = listOf("sprite", "zero"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0
        ),
        NutritionProfile(
            canonicalName = "Sprite Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("sprite"),
            forbiddenTokens = listOf("zero", "waterlymon"),
            sugarPer100 = 6.8,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.0
        ),

        // === SNACKS & BISCUITS (per 100g) ===
        NutritionProfile(
            canonicalName = "Chitato Sapi Panggang / Original / Keju",
            unit = NetUnit.G,
            requiredTokens = listOf("chitato"),
            forbiddenTokens = listOf("lite"),
            sugarPer100 = 5.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 550.0
        ),
        NutritionProfile(
            canonicalName = "Chitato Lite",
            unit = NetUnit.G,
            requiredTokens = listOf("chitato", "lite"),
            sugarPer100 = 5.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 550.0
        ),
        NutritionProfile(
            canonicalName = "Qtela Singkong",
            unit = NetUnit.G,
            requiredTokens = listOf("qtela"),
            forbiddenTokens = listOf("tempe"),
            sugarPer100 = 5.0,
            proteinPer100 = 2.5,
            caloriesPer100 = 550.0
        ),
        NutritionProfile(
            canonicalName = "Qtela Tempe",
            unit = NetUnit.G,
            requiredTokens = listOf("qtela", "tempe"),
            sugarPer100 = 3.3,
            proteinPer100 = 13.3,
            caloriesPer100 = 533.0
        ),
        NutritionProfile(
            canonicalName = "Taro Net",
            unit = NetUnit.G,
            requiredTokens = listOf("taro"),
            forbiddenTokens = listOf("ultra", "milk", "susu", "latte", "drink"),
            sugarPer100 = 6.3,
            proteinPer100 = 6.3,
            caloriesPer100 = 500.0
        ),
        NutritionProfile(
            canonicalName = "Gery Wafer Roll / Chocolatos",
            unit = NetUnit.G,
            requiredTokens = listOf("gery"),
            anyOfTokens = listOf("wafer", "roll", "chocolatos", "saluut", "malkist"),
            sugarPer100 = 35.0,
            proteinPer100 = 6.0,
            caloriesPer100 = 490.0
        ),
        NutritionProfile(
            canonicalName = "Oatbits Biskuit Oat",
            unit = NetUnit.G,
            requiredTokens = listOf("oatbits"),
            sugarPer100 = 20.0,
            proteinPer100 = 7.5,
            caloriesPer100 = 475.0
        ),
        NutritionProfile(
            canonicalName = "Oreo Original / Vanilla / Cokelat",
            unit = NetUnit.G,
            requiredTokens = listOf("oreo"),
            forbiddenTokens = listOf("thins", "wafer", "ice"),
            sugarPer100 = 37.9,
            proteinPer100 = 3.4,
            caloriesPer100 = 483.0
        ),
        NutritionProfile(
            canonicalName = "Beng-Beng Wafer",
            unit = NetUnit.G,
            requiredTokens = listOf("beng"),
            anyOfTokens = listOf("beng"),
            sugarPer100 = 36.0,
            proteinPer100 = 4.0,
            caloriesPer100 = 480.0
        ),
        NutritionProfile(
            canonicalName = "SilverQueen Cashew / Almond",
            unit = NetUnit.G,
            requiredTokens = listOf("silverqueen"),
            forbiddenTokens = listOf("dark", "green", "matcha", "yogurt"),
            sugarPer100 = 44.0,
            proteinPer100 = 9.0,
            caloriesPer100 = 550.0
        ),
        NutritionProfile(
            canonicalName = "Fitbar Multigrain",
            unit = NetUnit.G,
            requiredTokens = listOf("fitbar"),
            sugarPer100 = 18.2,
            proteinPer100 = 9.1,
            caloriesPer100 = 409.0
        ),
        NutritionProfile(
            canonicalName = "Soyjoy Bar",
            unit = NetUnit.G,
            requiredTokens = listOf("soyjoy"),
            sugarPer100 = 23.3,
            proteinPer100 = 16.7,
            caloriesPer100 = 467.0
        ),
        NutritionProfile(
            canonicalName = "Indomie Mi Goreng Original",
            unit = NetUnit.G,
            requiredTokens = listOf("indomie", "goreng"),
            forbiddenTokens = listOf("jumbo", "rendang", "aceh", "pedas", "soto", "kuah"),
            sugarPer100 = 9.4,
            proteinPer100 = 9.4,
            caloriesPer100 = 447.0
        )
    )

    fun findMatch(brand: String, name: String, unit: NetUnit): NutritionProfile? {
        val tokens = tokenize("$brand $name")
        if (tokens.isEmpty()) return null

        return entries.firstOrNull { entry ->
            if (entry.unit != unit) return@firstOrNull false
            if (entry.requiredTokens.isEmpty() && entry.anyOfTokens.isEmpty()) return@firstOrNull false

            val hasAllRequired = entry.requiredTokens.all { req -> req in tokens }
            if (!hasAllRequired) return@firstOrNull false

            val hasAnyRequired = entry.anyOfTokens.isEmpty() || entry.anyOfTokens.any { opt -> opt in tokens }
            if (!hasAnyRequired) return@firstOrNull false

            val hasForbidden = entry.forbiddenTokens.any { bad -> bad in tokens }
            !hasForbidden
        }
    }

    fun calibrate(product: RawShelfProduct): RawShelfProduct {
        val match = findMatch(product.brand, product.name, product.netContentUnit) ?: return product
        val factor = product.netContentValue.coerceAtLeast(1.0) / 100.0
        val sugar = ((match.sugarPer100 * factor) * 10.0).roundToInt() / 10.0
        val protein = ((match.proteinPer100 * factor) * 10.0).roundToInt() / 10.0
        val calories = (match.caloriesPer100 * factor).roundToInt().toDouble()

        return product.copy(
            sugarGPerPack = sugar,
            proteinGPerPack = protein,
            caloriesKcalPerPack = calories,
            isNutritionEstimated = false,
            isNutritionVerified = true
        )
    }

    private fun tokenize(raw: String): Set<String> {
        return raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .toSet()
    }
}
