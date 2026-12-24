package com.example.domain

import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.RawShelfProduct
import kotlin.math.roundToInt

/**
 * Verified nutrition reference per 100ml or 100g from official Indonesian retail packaging (BPOM labels).
 * Supports dynamic cloud profiles loaded from Firestore `/product_catalog` (taking priority over the
 * bundled fallback entries) so the catalog can grow without requiring an APK update.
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
        val caloriesPer100: Double,
        val fatPer100: Double? = null,
        val saturatedFatPer100: Double? = null,
        val carbsPer100: Double? = null,
        val sodiumMgPer100: Double? = null,
        val fiberPer100: Double? = null,
        val servingSizeMlOrG: Double? = null,
        val ingredientsText: String? = null,
        val barcode: String? = null,
        val sourceNote: String = "Informasi Nilai Gizi Resmi Kemasan (BPOM RI)"
    )

    // Bundled fallback profiles (used immediately offline and when Cloud /product_catalog is not seeded yet).
    // All per-100ml / per-100g figures are derived from official Indonesian retail BPOM nutrition panels.
    val bundledEntries: List<NutritionProfile> = listOf(
        // === DAIRY & UHT MILK (per 100ml) ===
        NutritionProfile(
            canonicalName = "Ultra Milk Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "strawberry", "taro", "karamel", "caramel", "moka", "mocha", "low", "fat", "rendah"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 60.0,
            fatPer100 = 3.2,
            saturatedFatPer100 = 2.0,
            carbsPer100 = 4.8,
            sodiumMgPer100 = 42.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Susu sapi segar (100%)."
        ),
        NutritionProfile(
            canonicalName = "Ultra Milk Low Fat Plain",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk", "low", "fat"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 44.0,
            fatPer100 = 1.4,
            saturatedFatPer100 = 0.8,
            carbsPer100 = 4.8,
            sodiumMgPer100 = 44.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Susu sapi segar rendah lemak, penstabil nabati."
        ),
        NutritionProfile(
            canonicalName = "Ultra Milk Cokelat",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk"),
            anyOfTokens = listOf("cokelat", "coklat", "chocolate"),
            forbiddenTokens = listOf("low", "fat"),
            sugarPer100 = 10.4,
            proteinPer100 = 3.2,
            caloriesPer100 = 80.0,
            fatPer100 = 2.8,
            saturatedFatPer100 = 1.8,
            carbsPer100 = 11.2,
            sodiumMgPer100 = 56.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Susu sapi segar, sukrosa, bubuk kakao, penstabil nabati, perisa sintetik cokelat."
        ),
        NutritionProfile(
            canonicalName = "Ultra Milk Stroberi",
            unit = NetUnit.ML,
            requiredTokens = listOf("ultra", "milk"),
            anyOfTokens = listOf("stroberi", "strawberry"),
            sugarPer100 = 10.0,
            proteinPer100 = 2.8,
            caloriesPer100 = 72.0,
            fatPer100 = 2.4,
            carbsPer100 = 10.4,
            sodiumMgPer100 = 44.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Susu sapi segar, sukrosa, penstabil nabati, perisa sintetik stroberi, pewarna alami karmin."
        ),
        NutritionProfile(
            canonicalName = "Indomilk UHT Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("indomilk", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "strawberry", "banana", "pisang", "melon", "vanila", "vanilla"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 60.0,
            fatPer100 = 3.2,
            saturatedFatPer100 = 2.0,
            carbsPer100 = 4.8,
            sodiumMgPer100 = 45.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Susu sapi segar, susu bubuk skim, lemak susu."
        ),
        NutritionProfile(
            canonicalName = "Indomilk UHT Cokelat",
            unit = NetUnit.ML,
            requiredTokens = listOf("indomilk"),
            anyOfTokens = listOf("cokelat", "coklat", "chocolate"),
            forbiddenTokens = listOf("kental", "manis", "skm", "kaleng"),
            sugarPer100 = 9.5,
            proteinPer100 = 2.6,
            caloriesPer100 = 74.0,
            fatPer100 = 2.4,
            carbsPer100 = 10.5,
            sodiumMgPer100 = 55.0,
            servingSizeMlOrG = 190.0,
            ingredientsText = "Air, susu sapi segar, gula, bubuk kakao, susu bubuk skim, penstabil nabati, perisa cokelat."
        ),
        NutritionProfile(
            canonicalName = "Frisian Flag UHT Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("frisian", "flag", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "strawberry", "kental", "manis"),
            sugarPer100 = 4.9,
            proteinPer100 = 3.1,
            caloriesPer100 = 62.0,
            fatPer100 = 3.3,
            saturatedFatPer100 = 2.2,
            carbsPer100 = 4.9,
            sodiumMgPer100 = 44.0,
            servingSizeMlOrG = 225.0,
            ingredientsText = "Susu sapi segar, air, susu bubuk skim, lemak susu, vitamin dan mineral."
        ),
        NutritionProfile(
            canonicalName = "Frisian Flag UHT Cokelat",
            unit = NetUnit.ML,
            requiredTokens = listOf("frisian", "flag"),
            anyOfTokens = listOf("cokelat", "coklat", "chocolate"),
            forbiddenTokens = listOf("kental", "manis", "low", "fat"),
            sugarPer100 = 9.8,
            proteinPer100 = 2.7,
            caloriesPer100 = 76.0,
            fatPer100 = 2.4,
            carbsPer100 = 10.7,
            sodiumMgPer100 = 53.0,
            servingSizeMlOrG = 225.0,
            ingredientsText = "Air, susu sapi segar, sukrosa, bubuk kakao, susu bubuk skim, penstabil nabati, vitamin & mineral."
        ),
        NutritionProfile(
            canonicalName = "Bear Brand Susu Steril",
            unit = NetUnit.ML,
            requiredTokens = listOf("bear", "brand"),
            forbiddenTokens = listOf("gold", "malt", "tea"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 63.5,
            fatPer100 = 3.7,
            saturatedFatPer100 = 2.1,
            carbsPer100 = 4.8,
            sodiumMgPer100 = 42.0,
            servingSizeMlOrG = 189.0,
            ingredientsText = "100% susu sapi murni steril."
        ),
        NutritionProfile(
            canonicalName = "Greenfields Fresh / UHT Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("greenfields", "full", "cream"),
            forbiddenTokens = listOf("cokelat", "coklat", "chocolate", "stroberi", "low", "skimmed"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.4,
            caloriesPer100 = 64.0,
            fatPer100 = 3.6,
            saturatedFatPer100 = 2.4,
            carbsPer100 = 4.8,
            sodiumMgPer100 = 44.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "100% susu sapi segar."
        ),
        NutritionProfile(
            canonicalName = "Cimory Fresh Milk Full Cream",
            unit = NetUnit.ML,
            requiredTokens = listOf("cimory", "full", "cream"),
            forbiddenTokens = listOf("yogurt", "yoghurt", "squeeze", "cokelat", "coklat", "matcha", "cashew", "almond", "bebas"),
            sugarPer100 = 4.8,
            proteinPer100 = 3.2,
            caloriesPer100 = 60.0,
            fatPer100 = 3.2,
            carbsPer100 = 4.8,
            sodiumMgPer100 = 44.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Susu sapi segar."
        ),
        NutritionProfile(
            canonicalName = "Milo UHT Active-Go",
            unit = NetUnit.ML,
            requiredTokens = listOf("milo"),
            forbiddenTokens = listOf("bubuk", "sachet", "kaleng", "less", "sugar", "zero"),
            sugarPer100 = 8.9,
            proteinPer100 = 2.8,
            caloriesPer100 = 78.0,
            fatPer100 = 2.2,
            carbsPer100 = 11.7,
            sodiumMgPer100 = 56.0,
            servingSizeMlOrG = 180.0,
            ingredientsText = "Air, ekstrak malt (barli), susu bubuk skim, gula, minyak nabati, bubuk kakao, vitamin & mineral."
        ),
        NutritionProfile(
            canonicalName = "Yakult Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("yakult"),
            forbiddenTokens = listOf("light", "less", "mangga", "mango"),
            sugarPer100 = 15.4,
            proteinPer100 = 1.2,
            caloriesPer100 = 77.0,
            fatPer100 = 0.0,
            carbsPer100 = 18.5,
            sodiumMgPer100 = 23.0,
            servingSizeMlOrG = 65.0,
            ingredientsText = "Air, sukrosa, susu bubuk skim, dekstrosa, perisa identik alami, kultur bakteri L. casei Shirota."
        ),

        // === READY-TO-DRINK TEA & COFFEE (per 100ml) ===
        NutritionProfile(
            canonicalName = "Teh Pucuk Harum Less Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("pucuk", "less", "sugar"),
            sugarPer100 = 4.3,
            proteinPer100 = 0.0,
            caloriesPer100 = 17.0,
            fatPer100 = 0.0,
            carbsPer100 = 4.3,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, daun teh melati, penstabil, perisa identik alami melati."
        ),
        NutritionProfile(
            canonicalName = "Teh Pucuk Harum Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("pucuk"),
            forbiddenTokens = listOf("less", "sugar", "rendah"),
            sugarPer100 = 7.4,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.6,
            fatPer100 = 0.0,
            carbsPer100 = 7.4,
            sodiumMgPer100 = 11.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, teh melati (daun teh + bunga melati), perisa identik alami melati."
        ),
        NutritionProfile(
            canonicalName = "Frestea Jasmine / Melati / Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("frestea"),
            forbiddenTokens = listOf("apel", "apple", "lemon", "markisa", "passion", "madu", "honey", "green", "hijau", "nusantara", "less", "zero"),
            sugarPer100 = 7.1,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.6,
            fatPer100 = 0.0,
            carbsPer100 = 7.1,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, daun teh melati, antioksidan asam askorbat, perisa alami."
        ),
        NutritionProfile(
            canonicalName = "Frestea Apel / Lemon / Markisa / Madu",
            unit = NetUnit.ML,
            requiredTokens = listOf("frestea"),
            anyOfTokens = listOf("apel", "apple", "lemon", "markisa", "passion", "madu", "honey", "green", "hijau"),
            forbiddenTokens = listOf("less", "zero"),
            sugarPer100 = 8.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 32.0,
            fatPer100 = 0.0,
            carbsPer100 = 8.0,
            sodiumMgPer100 = 12.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, ekstrak teh, pengatur keasaman asam sitrat, perisa buah/madu, antioksidan."
        ),
        NutritionProfile(
            canonicalName = "Teh Botol Sosro Tawar",
            unit = NetUnit.ML,
            requiredTokens = listOf("sosro", "tawar"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0,
            fatPer100 = 0.0,
            carbsPer100 = 0.0,
            sodiumMgPer100 = 5.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, teh melati (daun teh, bunga melati)."
        ),
        NutritionProfile(
            canonicalName = "Teh Botol Sosro Less Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("sosro", "less"),
            sugarPer100 = 4.4,
            proteinPer100 = 0.0,
            caloriesPer100 = 18.0,
            fatPer100 = 0.0,
            carbsPer100 = 4.4,
            sodiumMgPer100 = 8.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, teh melati."
        ),
        NutritionProfile(
            canonicalName = "Teh Botol Sosro Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("teh", "botol", "sosro"),
            forbiddenTokens = listOf("tawar", "less", "sugar", "rendah"),
            sugarPer100 = 8.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 32.0,
            fatPer100 = 0.0,
            carbsPer100 = 8.0,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula tebu, daun teh, bunga melati."
        ),
        NutritionProfile(
            canonicalName = "Ichi Ocha Teh Hijau",
            unit = NetUnit.ML,
            requiredTokens = listOf("ichi", "ocha"),
            forbiddenTokens = listOf("tawar", "unsweetened"),
            sugarPer100 = 6.9,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.0,
            fatPer100 = 0.0,
            carbsPer100 = 6.9,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, daun teh hijau, antioksidan natrium askorbat, perisa."
        ),
        NutritionProfile(
            canonicalName = "Golda Coffee Dolce Latte",
            unit = NetUnit.ML,
            requiredTokens = listOf("golda"),
            forbiddenTokens = listOf("cappuccino", "black", "americano"),
            sugarPer100 = 9.5,
            proteinPer100 = 1.0,
            caloriesPer100 = 65.0,
            fatPer100 = 2.0,
            carbsPer100 = 10.5,
            sodiumMgPer100 = 45.0,
            servingSizeMlOrG = 200.0,
            ingredientsText = "Air, gula, krimer nabati, kopi instan, susu bubuk skim, pengemulsi nabati, penstabil."
        ),
        NutritionProfile(
            canonicalName = "Nescafe Ready To Drink Original / Latte",
            unit = NetUnit.ML,
            requiredTokens = listOf("nescafe"),
            anyOfTokens = listOf("original", "latte", "cappuccino", "caramel", "mocha"),
            forbiddenTokens = listOf("black", "ice", "americano", "sachet", "classic", "bubuk"),
            sugarPer100 = 7.7,
            proteinPer100 = 1.3,
            caloriesPer100 = 54.0,
            fatPer100 = 1.6,
            carbsPer100 = 8.6,
            sodiumMgPer100 = 46.0,
            servingSizeMlOrG = 220.0,
            ingredientsText = "Air, gula, susu bubuk skim, kopi instan, krimer nabati, pengatur keasaman, penstabil."
        ),

        // === WATER, ISOTONIC & JUICE (per 100ml) ===
        NutritionProfile(
            canonicalName = "Air Mineral (Aqua / Le Minerale / Cleo / Vit / Crystalin / Pristine / Ades)",
            unit = NetUnit.ML,
            requiredTokens = emptyList(),
            anyOfTokens = listOf("aqua", "minerale", "cleo", "crystalin", "pristine", "ades", "amidis"),
            forbiddenTokens = listOf("rasa", "flavor", "sparkling", "vitamin", "lemon", "jeruk", "teh", "susu"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0,
            fatPer100 = 0.0,
            carbsPer100 = 0.0,
            sodiumMgPer100 = 0.0,
            servingSizeMlOrG = 600.0,
            ingredientsText = "Air mineral pegunungan murni."
        ),
        NutritionProfile(
            canonicalName = "Pocari Sweat",
            unit = NetUnit.ML,
            requiredTokens = listOf("pocari"),
            sugarPer100 = 6.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 26.0,
            fatPer100 = 0.0,
            carbsPer100 = 6.4,
            sodiumMgPer100 = 49.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air, gula, pengatur keasaman (asam sitrat, natrium sitrat), natrium klorida, kalium klorida, kalsium laktat, magnesium karbonat, perisa sitrus."
        ),
        NutritionProfile(
            canonicalName = "Mizone",
            unit = NetUnit.ML,
            requiredTokens = listOf("mizone"),
            sugarPer100 = 3.6,
            proteinPer100 = 0.0,
            caloriesPer100 = 16.0,
            fatPer100 = 0.0,
            carbsPer100 = 4.0,
            sodiumMgPer100 = 36.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air, gula, pengatur keasaman, elektrolit (NaCl, KCl), vitamin B3, B6, B12, perisa buah."
        ),
        NutritionProfile(
            canonicalName = "Hydro Coco Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("hydro", "coco"),
            forbiddenTokens = listOf("vita", "lemon"),
            sugarPer100 = 4.8,
            proteinPer100 = 0.0,
            caloriesPer100 = 24.0,
            fatPer100 = 0.0,
            carbsPer100 = 6.0,
            sodiumMgPer100 = 24.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air kelapa asli, konsentrat air kelapa, antioksidan asam askorbat."
        ),
        NutritionProfile(
            canonicalName = "Floridina Orange",
            unit = NetUnit.ML,
            requiredTokens = listOf("floridina"),
            sugarPer100 = 9.7,
            proteinPer100 = 0.0,
            caloriesPer100 = 40.0,
            fatPer100 = 0.0,
            carbsPer100 = 10.0,
            sodiumMgPer100 = 15.0,
            servingSizeMlOrG = 350.0,
            ingredientsText = "Air, gula, konsentrat sari buah jeruk, bulir jeruk utuh, pengatur keasaman, vitamin C."
        ),
        NutritionProfile(
            canonicalName = "Coca-Cola Zero Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("coca", "zero"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0,
            fatPer100 = 0.0,
            carbsPer100 = 0.0,
            sodiumMgPer100 = 12.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air berkarbonasi, pewarna karamel IV, pengatur keasaman asam fosfat, pemanis buatan (aspartam, asesulfam-K), kafein, perisa alami."
        ),
        NutritionProfile(
            canonicalName = "Coca-Cola Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("coca", "cola"),
            forbiddenTokens = listOf("zero", "diet", "light"),
            sugarPer100 = 10.8,
            proteinPer100 = 0.0,
            caloriesPer100 = 44.0,
            fatPer100 = 0.0,
            carbsPer100 = 10.8,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air berkarbonasi, gula, pewarna karamel IV, pengatur keasaman asam fosfat, perisa alami, kafein."
        ),
        NutritionProfile(
            canonicalName = "Sprite Zero",
            unit = NetUnit.ML,
            requiredTokens = listOf("sprite", "zero"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0,
            fatPer100 = 0.0,
            carbsPer100 = 0.0,
            sodiumMgPer100 = 14.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air berkarbonasi, pengatur keasaman, pemanis buatan, perisa lemon-jeruk nipis."
        ),
        NutritionProfile(
            canonicalName = "Sprite Original",
            unit = NetUnit.ML,
            requiredTokens = listOf("sprite"),
            forbiddenTokens = listOf("zero", "waterlymon"),
            sugarPer100 = 6.8,
            proteinPer100 = 0.0,
            caloriesPer100 = 28.0,
            fatPer100 = 0.0,
            carbsPer100 = 6.8,
            sodiumMgPer100 = 12.0,
            servingSizeMlOrG = 250.0,
            ingredientsText = "Air berkarbonasi, gula, pengatur keasaman asam sitrat, perisa lemon-jeruk nipis."
        ),

        // === SNACKS & BISCUITS (per 100g) ===
        NutritionProfile(
            canonicalName = "Chitato Sapi Panggang / Original / Keju",
            unit = NetUnit.G,
            requiredTokens = listOf("chitato"),
            forbiddenTokens = listOf("lite"),
            sugarPer100 = 5.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 550.0,
            fatPer100 = 35.0,
            saturatedFatPer100 = 15.0,
            carbsPer100 = 55.0,
            sodiumMgPer100 = 550.0,
            fiberPer100 = 5.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Kentang (65%), minyak olein kelapa sawit, bumbu rasa (mengandung penguat rasa mononatrium glutamat, gula, garam, rempah)."
        ),
        NutritionProfile(
            canonicalName = "Chitato Lite",
            unit = NetUnit.G,
            requiredTokens = listOf("chitato", "lite"),
            sugarPer100 = 5.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 550.0,
            fatPer100 = 35.0,
            saturatedFatPer100 = 15.0,
            carbsPer100 = 55.0,
            sodiumMgPer100 = 500.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Kentang, minyak olein kelapa sawit, bumbu rasa."
        ),
        NutritionProfile(
            canonicalName = "Qtela Singkong",
            unit = NetUnit.G,
            requiredTokens = listOf("qtela"),
            forbiddenTokens = listOf("tempe"),
            sugarPer100 = 5.0,
            proteinPer100 = 2.5,
            caloriesPer100 = 550.0,
            fatPer100 = 32.5,
            saturatedFatPer100 = 15.0,
            carbsPer100 = 60.0,
            sodiumMgPer100 = 525.0,
            fiberPer100 = 5.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Singkong, minyak kelapa sawit, bumbu rasa (gula, garam, penguat rasa, rempah)."
        ),
        NutritionProfile(
            canonicalName = "Qtela Tempe",
            unit = NetUnit.G,
            requiredTokens = listOf("qtela", "tempe"),
            sugarPer100 = 3.3,
            proteinPer100 = 13.3,
            caloriesPer100 = 533.0,
            fatPer100 = 33.3,
            carbsPer100 = 46.7,
            sodiumMgPer100 = 533.0,
            fiberPer100 = 6.7,
            servingSizeMlOrG = 15.0,
            ingredientsText = "Tempe kedelai, tepung tapioka, tepung beras, minyak kelapa sawit, bumbu."
        ),
        NutritionProfile(
            canonicalName = "Taro Net",
            unit = NetUnit.G,
            requiredTokens = listOf("taro"),
            forbiddenTokens = listOf("ultra", "milk", "susu", "latte", "drink"),
            sugarPer100 = 6.3,
            proteinPer100 = 6.3,
            caloriesPer100 = 500.0,
            fatPer100 = 25.0,
            carbsPer100 = 62.5,
            sodiumMgPer100 = 688.0,
            servingSizeMlOrG = 16.0,
            ingredientsText = "Tepung terigu, minyak nabati, tapioka, bumbu rasa, gula, garam, penguat rasa."
        ),
        NutritionProfile(
            canonicalName = "Gery Wafer Roll / Chocolatos",
            unit = NetUnit.G,
            requiredTokens = listOf("gery"),
            anyOfTokens = listOf("wafer", "roll", "chocolatos", "saluut", "malkist"),
            sugarPer100 = 35.0,
            proteinPer100 = 6.0,
            caloriesPer100 = 490.0,
            fatPer100 = 21.0,
            saturatedFatPer100 = 11.0,
            carbsPer100 = 69.0,
            sodiumMgPer100 = 180.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Gula, tepung terigu, minyak nabati, bubuk kakao, susu bubuk, maltodekstrin, lesitin kedelai, garam."
        ),
        NutritionProfile(
            canonicalName = "Oatbits Biskuit Oat",
            unit = NetUnit.G,
            requiredTokens = listOf("oatbits"),
            sugarPer100 = 20.0,
            proteinPer100 = 7.5,
            caloriesPer100 = 475.0,
            fatPer100 = 20.0,
            carbsPer100 = 67.5,
            sodiumMgPer100 = 275.0,
            fiberPer100 = 5.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Tepung terigu, oat (20%), minyak nabati, gula, susu bubuk, pengembang, garam."
        ),
        NutritionProfile(
            canonicalName = "Oreo Original / Vanilla / Cokelat",
            unit = NetUnit.G,
            requiredTokens = listOf("oreo"),
            forbiddenTokens = listOf("thins", "wafer", "ice"),
            sugarPer100 = 37.9,
            proteinPer100 = 3.4,
            caloriesPer100 = 483.0,
            fatPer100 = 20.7,
            saturatedFatPer100 = 10.3,
            carbsPer100 = 72.4,
            sodiumMgPer100 = 448.0,
            servingSizeMlOrG = 29.0,
            ingredientsText = "Tepung terigu, gula, minyak nabati, bubuk kakao, sirup fruktosa, pengembang, pati jagung, garam, lesitin kedelai, perisa vanila."
        ),
        NutritionProfile(
            canonicalName = "Beng-Beng Wafer",
            unit = NetUnit.G,
            requiredTokens = listOf("beng"),
            anyOfTokens = listOf("beng"),
            sugarPer100 = 36.0,
            proteinPer100 = 4.0,
            caloriesPer100 = 480.0,
            fatPer100 = 24.0,
            carbsPer100 = 64.0,
            sodiumMgPer100 = 160.0,
            servingSizeMlOrG = 25.0,
            ingredientsText = "Glukosa, gula, tepung terigu, lemak nabati, susu bubuk, beras krispi, bubuk kakao, maltodekstrin, lesitin kedelai."
        ),
        NutritionProfile(
            canonicalName = "SilverQueen Cashew / Almond",
            unit = NetUnit.G,
            requiredTokens = listOf("silverqueen"),
            forbiddenTokens = listOf("dark", "green", "matcha", "yogurt"),
            sugarPer100 = 44.0,
            proteinPer100 = 9.0,
            caloriesPer100 = 550.0,
            fatPer100 = 34.0,
            saturatedFatPer100 = 17.0,
            carbsPer100 = 52.0,
            sodiumMgPer100 = 70.0,
            servingSizeMlOrG = 25.0,
            ingredientsText = "Gula, kacang mede/almond, susu bubuk penuh, lemak kakao, massa kakao, pengemulsi lesitin kedelai, garam, perisa vanila."
        ),
        NutritionProfile(
            canonicalName = "Fitbar Multigrain",
            unit = NetUnit.G,
            requiredTokens = listOf("fitbar"),
            sugarPer100 = 18.2,
            proteinPer100 = 9.1,
            caloriesPer100 = 409.0,
            fatPer100 = 11.4,
            carbsPer100 = 68.2,
            sodiumMgPer100 = 227.0,
            fiberPer100 = 4.5,
            servingSizeMlOrG = 22.0,
            ingredientsText = "Oat, beras krispi, whole wheat, quinoa, sirup glukosa, minyak nabati, cokelat/buah, vitamin A, B12, C."
        ),
        NutritionProfile(
            canonicalName = "Soyjoy Bar",
            unit = NetUnit.G,
            requiredTokens = listOf("soyjoy"),
            sugarPer100 = 23.3,
            proteinPer100 = 16.7,
            caloriesPer100 = 467.0,
            fatPer100 = 23.3,
            carbsPer100 = 46.7,
            sodiumMgPer100 = 233.0,
            fiberPer100 = 10.0,
            servingSizeMlOrG = 30.0,
            ingredientsText = "Tepung kedelai utuh (non-GMO), buah kering, mentega, telur, gula, dekstrin, garam."
        ),
        NutritionProfile(
            canonicalName = "Indomie Mi Goreng Original",
            unit = NetUnit.G,
            requiredTokens = listOf("indomie", "goreng"),
            forbiddenTokens = listOf("jumbo", "rendang", "aceh", "pedas", "soto", "kuah"),
            sugarPer100 = 9.4,
            proteinPer100 = 9.4,
            caloriesPer100 = 447.0,
            fatPer100 = 16.5,
            saturatedFatPer100 = 7.1,
            carbsPer100 = 63.5,
            sodiumMgPer100 = 1259.0,
            fiberPer100 = 3.5,
            servingSizeMlOrG = 85.0,
            ingredientsText = "Tepung terigu, minyak nabati, tepung tapioka, garam, kecap manis, minyak bumbu, bawang goreng, saus cabai, bumbu."
        ),
        NutritionProfile(
            canonicalName = "Pringles Original",
            unit = NetUnit.G,
            requiredTokens = listOf("pringles", "original"),
            sugarPer100 = 1.4,
            proteinPer100 = 5.4,
            caloriesPer100 = 528.0,
            fatPer100 = 32.0,
            saturatedFatPer100 = 13.0,
            carbsPer100 = 54.0,
            sodiumMgPer100 = 520.0,
            fiberPer100 = 3.5,
            servingSizeMlOrG = 25.0,
            ingredientsText = "Kentang kering, minyak nabati (kelapa sawit), tepung jagung, pati gandum, maltodekstrin, pengemulsi nabati, garam, tepung beras."
        ),
        NutritionProfile(
            canonicalName = "Pringles Sour Cream & Onion",
            unit = NetUnit.G,
            requiredTokens = listOf("pringles"),
            anyOfTokens = listOf("sour", "cream", "onion"),
            sugarPer100 = 3.5,
            proteinPer100 = 5.6,
            caloriesPer100 = 520.0,
            fatPer100 = 31.0,
            saturatedFatPer100 = 13.0,
            carbsPer100 = 55.0,
            sodiumMgPer100 = 580.0,
            fiberPer100 = 3.2,
            servingSizeMlOrG = 25.0,
            ingredientsText = "Kentang kering, minyak nabati, tepung jagung, pati gandum, bumbu krim asam dan bawang (bubuk whey, bawang bombay, krim asam, peterseli), maltodekstrin, garam."
        ),
        NutritionProfile(
            canonicalName = "Pringles Cheesy Cheese",
            unit = NetUnit.G,
            requiredTokens = listOf("pringles"),
            anyOfTokens = listOf("cheesy", "cheese", "keju"),
            sugarPer100 = 3.6,
            proteinPer100 = 6.0,
            caloriesPer100 = 524.0,
            fatPer100 = 32.0,
            saturatedFatPer100 = 13.5,
            carbsPer100 = 54.0,
            sodiumMgPer100 = 620.0,
            fiberPer100 = 3.0,
            servingSizeMlOrG = 25.0,
            ingredientsText = "Kentang kering, minyak nabati, tepung jagung, pati gandum, bumbu rasa keju (bubuk keju, whey, garam, ekstrak ragi), maltodekstrin."
        ),
        NutritionProfile(
            canonicalName = "Mister Potato Crisps",
            unit = NetUnit.G,
            requiredTokens = listOf("mister", "potato"),
            sugarPer100 = 3.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 520.0,
            fatPer100 = 30.0,
            saturatedFatPer100 = 13.0,
            carbsPer100 = 58.0,
            sodiumMgPer100 = 550.0,
            fiberPer100 = 3.5,
            servingSizeMlOrG = 25.0,
            ingredientsText = "Serpihan kentang, minyak nabati, pati tapioka, gula, garam, bumbu perisa, pengemulsi nabati."
        ),
        NutritionProfile(
            canonicalName = "Potabee Potato Chips",
            unit = NetUnit.G,
            requiredTokens = listOf("potabee"),
            sugarPer100 = 5.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 550.0,
            fatPer100 = 35.0,
            saturatedFatPer100 = 15.0,
            carbsPer100 = 55.0,
            sodiumMgPer100 = 550.0,
            fiberPer100 = 4.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Kentang (60%), minyak kelapa sawit, bumbu perisa (mengandung gula, garam, penguat rasa, rumput laut/barbeque)."
        ),
        NutritionProfile(
            canonicalName = "Piattos Snack Kentang",
            unit = NetUnit.G,
            requiredTokens = listOf("piattos"),
            sugarPer100 = 5.0,
            proteinPer100 = 5.0,
            caloriesPer100 = 550.0,
            fatPer100 = 35.0,
            saturatedFatPer100 = 15.0,
            carbsPer100 = 55.0,
            sodiumMgPer100 = 600.0,
            servingSizeMlOrG = 20.0,
            ingredientsText = "Tepung kentang, minyak nabati, pati tapioka, bumbu rasa sapi panggang/rumput laut, gula, garam, penguat rasa."
        ),
        NutritionProfile(
            canonicalName = "Kusuka Keripik Singkong",
            unit = NetUnit.G,
            requiredTokens = listOf("kusuka"),
            sugarPer100 = 5.0,
            proteinPer100 = 1.7,
            caloriesPer100 = 500.0,
            fatPer100 = 26.7,
            saturatedFatPer100 = 11.7,
            carbsPer100 = 65.0,
            sodiumMgPer100 = 450.0,
            fiberPer100 = 5.0,
            servingSizeMlOrG = 30.0,
            ingredientsText = "Singkong (70%), minyak kelapa sawit, gula, garam, bumbu perisa."
        ),
        NutritionProfile(
            canonicalName = "Chuba Keripik Singkong",
            unit = NetUnit.G,
            requiredTokens = listOf("chuba"),
            sugarPer100 = 6.7,
            proteinPer100 = 1.7,
            caloriesPer100 = 500.0,
            fatPer100 = 26.7,
            saturatedFatPer100 = 11.7,
            carbsPer100 = 63.3,
            sodiumMgPer100 = 500.0,
            servingSizeMlOrG = 30.0,
            ingredientsText = "Singkong segar, minyak goreng nabati, gula, garam, bumbu rasa keju/balado."
        ),
        NutritionProfile(
            canonicalName = "Sari Roti Tawar",
            unit = NetUnit.G,
            requiredTokens = listOf("sari", "roti", "tawar"),
            sugarPer100 = 7.1,
            proteinPer100 = 8.6,
            caloriesPer100 = 271.0,
            fatPer100 = 4.3,
            saturatedFatPer100 = 2.1,
            carbsPer100 = 50.0,
            sodiumMgPer100 = 371.0,
            fiberPer100 = 2.9,
            servingSizeMlOrG = 70.0,
            ingredientsText = "Tepung terigu, air, gula pasir, lemak reroti nabati, ragi, susu bubuk, garam, pengemulsi nabati, pengawet kalsium propionat."
        ),
        NutritionProfile(
            canonicalName = "Sari Roti Manis",
            unit = NetUnit.G,
            requiredTokens = listOf("sari", "roti"),
            forbiddenTokens = listOf("tawar", "gandum"),
            sugarPer100 = 18.0,
            proteinPer100 = 8.0,
            caloriesPer100 = 320.0,
            fatPer100 = 10.0,
            saturatedFatPer100 = 4.5,
            carbsPer100 = 50.0,
            sodiumMgPer100 = 320.0,
            servingSizeMlOrG = 50.0,
            ingredientsText = "Tepung terigu, air, isian cokelat/keju, gula pasir, lemak reroti nabati, telur, ragi, susu bubuk, garam."
        ),
        NutritionProfile(
            canonicalName = "Mr Bread Roti Tawar",
            unit = NetUnit.G,
            requiredTokens = listOf("mr", "bread", "tawar"),
            sugarPer100 = 7.5,
            proteinPer100 = 8.5,
            caloriesPer100 = 270.0,
            fatPer100 = 4.0,
            saturatedFatPer100 = 2.0,
            carbsPer100 = 50.0,
            sodiumMgPer100 = 380.0,
            fiberPer100 = 2.5,
            servingSizeMlOrG = 65.0,
            ingredientsText = "Tepung terigu, air, gula, lemak nabati, ragi, susu bubuk, garam, pengemulsi, kalsium propionat."
        ),
        // === INTERNATIONAL BEVERAGES & SNACKS (per 100ml / 100g) ===
        NutritionProfile(
            canonicalName = "Coca-Cola Zero Sugar",
            unit = NetUnit.ML,
            requiredTokens = listOf("coca", "cola"),
            anyOfTokens = listOf("zero", "sugar", "diet", "light"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 355.0,
            sourceNote = "Verified Global Nutrition Reference (Coca-Cola Zero)"
        ),
        NutritionProfile(
            canonicalName = "Coca-Cola Classic",
            unit = NetUnit.ML,
            requiredTokens = listOf("coca", "cola"),
            forbiddenTokens = listOf("zero", "diet", "light"),
            sugarPer100 = 10.6,
            proteinPer100 = 0.0,
            caloriesPer100 = 42.0,
            carbsPer100 = 10.6,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 355.0,
            sourceNote = "Verified Global Nutrition Reference (Coca-Cola)"
        ),
        NutritionProfile(
            canonicalName = "Pepsi Cola",
            unit = NetUnit.ML,
            requiredTokens = listOf("pepsi"),
            forbiddenTokens = listOf("zero", "max", "diet"),
            sugarPer100 = 11.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 44.0,
            carbsPer100 = 11.0,
            sodiumMgPer100 = 10.0,
            servingSizeMlOrG = 355.0,
            sourceNote = "Verified Global Nutrition Reference (PepsiCo)"
        ),
        NutritionProfile(
            canonicalName = "Red Bull Energy Drink",
            unit = NetUnit.ML,
            requiredTokens = listOf("red", "bull"),
            forbiddenTokens = listOf("sugarfree", "zero"),
            sugarPer100 = 11.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 45.0,
            carbsPer100 = 11.0,
            sodiumMgPer100 = 40.0,
            servingSizeMlOrG = 250.0,
            sourceNote = "Verified Global Nutrition Reference (Red Bull)"
        ),
        NutritionProfile(
            canonicalName = "Monster Energy",
            unit = NetUnit.ML,
            requiredTokens = listOf("monster"),
            forbiddenTokens = listOf("ultra", "zero"),
            sugarPer100 = 11.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 47.0,
            carbsPer100 = 12.0,
            sodiumMgPer100 = 78.0,
            servingSizeMlOrG = 473.0,
            sourceNote = "Verified Global Nutrition Reference (Monster)"
        ),
        NutritionProfile(
            canonicalName = "Oatly Oat Milk",
            unit = NetUnit.ML,
            requiredTokens = listOf("oatly"),
            sugarPer100 = 4.0,
            proteinPer100 = 1.0,
            caloriesPer100 = 46.0,
            fatPer100 = 1.5,
            carbsPer100 = 6.7,
            fiberPer100 = 0.8,
            sodiumMgPer100 = 40.0,
            servingSizeMlOrG = 250.0,
            sourceNote = "Verified Global Nutrition Reference (Oatly)"
        ),
        NutritionProfile(
            canonicalName = "Evian Natural Mineral Water",
            unit = NetUnit.ML,
            requiredTokens = listOf("evian"),
            sugarPer100 = 0.0,
            proteinPer100 = 0.0,
            caloriesPer100 = 0.0,
            sodiumMgPer100 = 0.7,
            servingSizeMlOrG = 500.0,
            sourceNote = "Verified Global Nutrition Reference (Evian)"
        ),
        NutritionProfile(
            canonicalName = "Lay's Classic Potato Chips",
            unit = NetUnit.G,
            requiredTokens = listOf("lays", "classic"),
            sugarPer100 = 0.7,
            proteinPer100 = 6.5,
            caloriesPer100 = 536.0,
            fatPer100 = 34.0,
            saturatedFatPer100 = 4.5,
            carbsPer100 = 53.0,
            sodiumMgPer100 = 520.0,
            fiberPer100 = 4.3,
            servingSizeMlOrG = 28.0,
            sourceNote = "Verified Global Nutrition Reference (Frito-Lay)"
        ),
        NutritionProfile(
            canonicalName = "Doritos Nacho Cheese",
            unit = NetUnit.G,
            requiredTokens = listOf("doritos"),
            anyOfTokens = listOf("nacho", "cheese"),
            sugarPer100 = 2.0,
            proteinPer100 = 7.0,
            caloriesPer100 = 498.0,
            fatPer100 = 26.0,
            carbsPer100 = 60.0,
            sodiumMgPer100 = 640.0,
            servingSizeMlOrG = 28.0,
            sourceNote = "Verified Global Nutrition Reference (Frito-Lay)"
        ),
        NutritionProfile(
            canonicalName = "Pringles Original",
            unit = NetUnit.G,
            requiredTokens = listOf("pringles", "original"),
            sugarPer100 = 1.2,
            proteinPer100 = 4.0,
            caloriesPer100 = 536.0,
            fatPer100 = 32.0,
            carbsPer100 = 56.0,
            sodiumMgPer100 = 530.0,
            servingSizeMlOrG = 28.0,
            sourceNote = "Verified Global Nutrition Reference (Kellogg's)"
        ),
        NutritionProfile(
            canonicalName = "Nutella Hazelnut Spread",
            unit = NetUnit.G,
            requiredTokens = listOf("nutella"),
            sugarPer100 = 56.3,
            proteinPer100 = 6.3,
            caloriesPer100 = 539.0,
            fatPer100 = 30.9,
            saturatedFatPer100 = 10.6,
            carbsPer100 = 57.5,
            sodiumMgPer100 = 43.0,
            servingSizeMlOrG = 37.0,
            sourceNote = "Verified Global Nutrition Reference (Ferrero)"
        ),
        NutritionProfile(
            canonicalName = "KitKat Chocolate Wafer",
            unit = NetUnit.G,
            requiredTokens = listOf("kitkat"),
            sugarPer100 = 49.0,
            proteinPer100 = 6.7,
            caloriesPer100 = 518.0,
            fatPer100 = 26.0,
            carbsPer100 = 64.0,
            sodiumMgPer100 = 80.0,
            servingSizeMlOrG = 42.0,
            sourceNote = "Verified Global Nutrition Reference (Nestle)"
        ),
        NutritionProfile(
            canonicalName = "Snickers Chocolate Bar",
            unit = NetUnit.G,
            requiredTokens = listOf("snickers"),
            sugarPer100 = 51.0,
            proteinPer100 = 8.6,
            caloriesPer100 = 488.0,
            fatPer100 = 24.0,
            carbsPer100 = 61.0,
            sodiumMgPer100 = 230.0,
            servingSizeMlOrG = 52.0,
            sourceNote = "Verified Global Nutrition Reference (Mars)"
        ),
        NutritionProfile(
            canonicalName = "Quaker Rolled Oats",
            unit = NetUnit.G,
            requiredTokens = listOf("quaker"),
            anyOfTokens = listOf("oats", "oatmeal", "oat"),
            sugarPer100 = 1.1,
            proteinPer100 = 13.2,
            caloriesPer100 = 375.0,
            fatPer100 = 6.9,
            carbsPer100 = 67.0,
            fiberPer100 = 10.0,
            sodiumMgPer100 = 5.0,
            servingSizeMlOrG = 40.0,
            sourceNote = "Verified Global Nutrition Reference (Quaker)"
        ),
        NutritionProfile(
            canonicalName = "Nissin Cup Noodles",
            unit = NetUnit.G,
            requiredTokens = listOf("nissin", "cup"),
            sugarPer100 = 3.0,
            proteinPer100 = 9.5,
            caloriesPer100 = 453.0,
            fatPer100 = 18.0,
            carbsPer100 = 62.0,
            sodiumMgPer100 = 1750.0,
            servingSizeMlOrG = 64.0,
            sourceNote = "Verified Global Nutrition Reference (Nissin)"
        )
    )

    fun findMatch(
        brand: String,
        name: String,
        unit: NetUnit,
        cloudEntries: List<NutritionProfile> = emptyList()
    ): NutritionProfile? {
        val tokens = tokenize("$brand $name")
        if (tokens.isEmpty()) return null

        // Cloud Firestore catalog takes priority over bundled fallback entries
        val combined = if (cloudEntries.isNotEmpty()) cloudEntries + bundledEntries else bundledEntries

        val metricTargetUnit = unit.compatibleMetricUnit()
        return combined.firstOrNull { entry ->
            if (entry.unit != metricTargetUnit) return@firstOrNull false
            if (entry.requiredTokens.isEmpty() && entry.anyOfTokens.isEmpty()) return@firstOrNull false

            val hasAllRequired = entry.requiredTokens.all { req -> tokenMatchesFuzzy(req, tokens) }
            if (!hasAllRequired) return@firstOrNull false

            val hasAnyRequired = entry.anyOfTokens.isEmpty() || entry.anyOfTokens.any { opt -> tokenMatchesFuzzy(opt, tokens) }
            if (!hasAnyRequired) return@firstOrNull false

            val hasForbidden = entry.forbiddenTokens.any { bad -> tokenMatchesFuzzy(bad, tokens) }
            !hasForbidden
        }
    }

    fun calibrate(
        product: RawShelfProduct,
        cloudEntries: List<NutritionProfile> = emptyList()
    ): RawShelfProduct {
        if (!product.category.supportsNutrition) return product
        val match = findMatch(product.brand, product.name, product.netContentUnit, cloudEntries) ?: return product
        return applyProfile(product, match)
    }

    /** Exact lookup by EAN/UPC barcode (normalizing leading zero between EAN-13 and UPC-A). */
    fun findByBarcode(
        barcode: String,
        cloudEntries: List<NutritionProfile> = emptyList()
    ): NutritionProfile? {
        val code = barcode.trim()
        if (code.isBlank()) return null
        val stripped = code.trimStart('0')
        return (cloudEntries + bundledEntries).firstOrNull { entry ->
            val candidate = entry.barcode?.trim() ?: return@firstOrNull false
            candidate == code || (stripped.length >= 8 && candidate.trimStart('0') == stripped)
        }
    }

    /** Applies a verified per-100 profile to a product, scaled to its net content (with imperial-to-metric conversion). */
    fun applyProfile(product: RawShelfProduct, match: NutritionProfile): RawShelfProduct {
        val metricNet = product.netContentUnit.toMetricMlOrG(product.netContentValue.coerceAtLeast(1.0))
        val factor = metricNet / 100.0
        val unitSym = product.netContentUnit.symbol

        val sugar = round1(match.sugarPer100 * factor)
        val protein = round1(match.proteinPer100 * factor)
        val calories = (match.caloriesPer100 * factor).roundToInt().toDouble()

        val servingText = match.servingSizeMlOrG?.let { s ->
            val clean = if (s % 1.0 == 0.0) s.toInt().toString() else s.toString()
            "$clean$unitSym"
        }
        val servingsPerPack = match.servingSizeMlOrG?.takeIf { it > 0.0 }?.let { s ->
            round1(product.netContentValue / s)
        }

        val details = NutritionDetails(
            fatGPerPack = match.fatPer100?.let { round1(it * factor) },
            saturatedFatGPerPack = match.saturatedFatPer100?.let { round1(it * factor) },
            carbsGPerPack = match.carbsPer100?.let { round1(it * factor) },
            sodiumMgPerPack = match.sodiumMgPer100?.let { (it * factor).roundToInt().toDouble() },
            fiberGPerPack = match.fiberPer100?.let { round1(it * factor) },
            servingSizeText = servingText,
            servingsPerPack = servingsPerPack,
            ingredientsText = match.ingredientsText,
            barcode = match.barcode,
            sourceNote = match.sourceNote
        )

        return product.copy(
            sugarGPerPack = sugar,
            proteinGPerPack = protein,
            caloriesKcalPerPack = calories,
            isNutritionEstimated = false,
            isNutritionVerified = true,
            nutritionSource = NutritionSource.CLOUD_CATALOG,
            nutritionDetails = details
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0

    /**
     * Step 2.1: OCR-typo-resilient tokenization & matching.
     * Normalizes classic OCR digit-to-letter homoglyphs inside alphabetic words (e.g. "U1tra" -> "ultra",
     * "Mi1k" -> "milk", "P0cari" -> "pocari") and allows Levenshtein edit distance <= 1 ONLY on tokens
     * of length >= 5 (applied symmetrically to required, anyOf, and forbidden tokens so variants never collide).
     */
    internal fun tokenMatchesFuzzy(target: String, candidateTokens: Set<String>): Boolean {
        if (target in candidateTokens) return true
        if (target.length < 5) return false
        return candidateTokens.any { tok ->
            tok.length >= 5 &&
                kotlin.math.abs(tok.length - target.length) <= 1 &&
                isWithinEditDistanceOne(target, tok)
        }
    }

    private fun isWithinEditDistanceOne(a: String, b: String): Boolean {
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        if (la == lb) {
            var diffs = 0
            for (i in 0 until la) {
                if (a[i] != b[i]) {
                    diffs++
                    if (diffs > 1) return false
                }
            }
            return diffs <= 1
        }
        val shorter = if (la < lb) a else b
        val longer = if (la < lb) b else a
        var i = 0
        var j = 0
        var skipped = false
        while (i < shorter.length && j < longer.length) {
            if (shorter[i] == longer[j]) {
                i++
                j++
            } else {
                if (skipped) return false
                skipped = true
                j++
            }
        }
        return true
    }

    private fun normalizeOcrHomoglyphs(token: String): String {
        val hasLetter = token.any { it in 'a'..'z' }
        if (!hasLetter) return token
        return token
            .replace('0', 'o')
            .replace('1', 'l')
            .replace('5', 's')
    }

    private fun tokenize(raw: String): Set<String> {
        val rawTokens = raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        val out = LinkedHashSet<String>(rawTokens.size * 2)
        for (tok in rawTokens) {
            out.add(tok)
            val norm = normalizeOcrHomoglyphs(tok)
            if (norm != tok) out.add(norm)
            if ("rn" in norm) out.add(norm.replace("rn", "m"))
        }
        return out
    }
}
