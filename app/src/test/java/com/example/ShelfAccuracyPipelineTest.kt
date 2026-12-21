package com.example

import com.example.domain.IndonesianProductCatalog
import com.example.domain.ShelfMathEngine
import com.example.domain.ShelfProductPostProcessor
import com.example.model.AllergenDetector
import com.example.model.AllergenOption
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
import com.example.model.ShoppingGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfAccuracyPipelineTest {

    private fun product(
        id: String,
        brand: String,
        name: String,
        price: Double,
        isPriceEstimated: Boolean = false,
        priceEvidence: String? = null,
        netValue: Double = 250.0,
        unit: NetUnit = NetUnit.ML,
        sugar: Double = 10.0,
        protein: Double = 5.0,
        kcal: Double = 120.0,
        box: BoundingBox = BoundingBox(100, 100, 500, 300),
        facingCount: Int = 1,
        confidence: DetectionConfidence = DetectionConfidence.HIGH
    ) = RawShelfProduct(
        id = id,
        brand = brand,
        name = name,
        priceIdr = price,
        isPriceEstimated = isPriceEstimated,
        priceEvidence = priceEvidence,
        netContentValue = netValue,
        netContentUnit = unit,
        promoLabelSeen = null,
        sugarGPerPack = sugar,
        proteinGPerPack = protein,
        caloriesKcalPerPack = kcal,
        isNutritionEstimated = true,
        box2d = box,
        shortInsight = "Ringkas.",
        facingCount = facingCount,
        confidence = confidence
    )

    @Test
    fun deduplicatesIdenticalFacings_andKeepsBestVerifiedInstance() {
        val facing1 = product(
            id = "p1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            price = 7500.0,
            isPriceEstimated = true,
            box = BoundingBox(100, 100, 500, 260)
        )
        val facing2 = product(
            id = "p2",
            brand = "Ultra Milk",
            name = "Ultra Milk UHT Full Cream 250 ml",
            price = 6900.0,
            isPriceEstimated = false,
            priceEvidence = "Rp 6.900",
            box = BoundingBox(100, 270, 500, 430)
        )
        val facing3 = product(
            id = "p3",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            price = 6900.0,
            isPriceEstimated = true,
            box = BoundingBox(100, 440, 500, 600)
        )

        val processed = ShelfProductPostProcessor.process(listOf(facing1, facing2, facing3))
        assertEquals(1, processed.products.size)
        assertEquals(2, processed.duplicateMergedCount)

        val kept = processed.products.single()
        assertEquals("p2", kept.id)
        assertEquals(6900.0, kept.priceIdr, 0.01)
        assertFalse(kept.isPriceEstimated)
        assertEquals(3, kept.facingCount)
    }

    @Test
    fun preservesDifferentSizesAndDifferentFlavorVariants() {
        val fullCream250 = product(
            id = "p1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            price = 6900.0,
            netValue = 250.0,
            box = BoundingBox(100, 50, 500, 200)
        )
        val fullCream1000 = product(
            id = "p2",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 1000ml",
            price = 19500.0,
            netValue = 1000.0,
            box = BoundingBox(100, 220, 500, 420)
        )
        val chocolate250 = product(
            id = "p3",
            brand = "Ultra Milk",
            name = "Ultra Milk Cokelat 250ml",
            price = 7200.0,
            netValue = 250.0,
            box = BoundingBox(100, 440, 500, 600)
        )

        val processed = ShelfProductPostProcessor.process(listOf(fullCream250, fullCream1000, chocolate250))
        assertEquals(3, processed.products.size)
        assertEquals(0, processed.duplicateMergedCount)
    }

    @Test
    fun preservesDistinctScentsAndVariantsAtSeparateShelfPositions() {
        val sereh = product(
            id = "s1",
            brand = "So Klin",
            name = "So Klin Lantai Sereh 780ml",
            price = 10000.0,
            netValue = 780.0,
            box = BoundingBox(100, 50, 500, 220)
        )
        val lavender = product(
            id = "s2",
            brand = "So Klin",
            name = "So Klin Lantai Lavender 780ml",
            price = 10500.0,
            netValue = 780.0,
            box = BoundingBox(100, 240, 500, 410)
        )
        val bali = product(
            id = "s3",
            brand = "So Klin",
            name = "So Klin Lantai Bali 780ml",
            price = 10000.0,
            netValue = 780.0,
            box = BoundingBox(100, 430, 500, 600)
        )

        val processed = ShelfProductPostProcessor.process(listOf(sereh, lavender, bali))
        assertEquals(3, processed.products.size)
        assertEquals(0, processed.duplicateMergedCount)
    }

    @Test
    fun filtersObscuredAndGenericHallucinatedItems() {
        val realItem = product(
            id = "p1",
            brand = "Teh Pucuk Harum",
            name = "Teh Pucuk Harum 350ml",
            price = 5500.0,
            netValue = 350.0
        )
        val genericHallucination = product(
            id = "p2",
            brand = "",
            name = "Minuman Botol 350ml",
            price = 5000.0,
            isPriceEstimated = true
        )
        val tinyBoxNoise = product(
            id = "p3",
            brand = "Frestea",
            name = "Frestea 350ml",
            price = 7800.0,
            box = BoundingBox(100, 100, 110, 110)
        )
        val lowConfidenceAmbiguousTiny = product(
            id = "p4",
            brand = "",
            name = "Ichitan 310ml",
            price = 9000.0,
            isPriceEstimated = true,
            confidence = DetectionConfidence.LOW
        )
        val edgeRecognizableCroppedProduct = product(
            id = "p5",
            brand = "Chiki",
            name = "Chiki Balls Keju 55g",
            price = 6000.0,
            netValue = 55.0,
            unit = NetUnit.G,
            isPriceEstimated = true,
            confidence = DetectionConfidence.LOW,
            box = BoundingBox(820, 180, 990, 420)
        )

        val processed = ShelfProductPostProcessor.process(
            rawProducts = listOf(
                realItem,
                genericHallucination,
                tinyBoxNoise,
                lowConfidenceAmbiguousTiny,
                edgeRecognizableCroppedProduct
            ),
            reportedSkippedObscured = 2
        )
        assertEquals(2, processed.products.size)
        assertEquals(setOf("p1", "p5"), processed.products.map { it.id }.toSet())
        assertEquals(5, processed.skippedObscuredCount)
    }

    @Test
    fun reconcilesZeroDroppedPriceAgainstOcrPriceEvidence() {
        val zeroDropped = product(
            id = "p1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 1000ml",
            price = 1950.0, // OCR dropped a trailing zero!
            isPriceEstimated = true,
            priceEvidence = "Rp 19.500",
            netValue = 1000.0
        )

        val discounted = product(
            id = "p2",
            brand = "Frestea",
            name = "Frestea Jasmine 350ml",
            price = 780.0,
            isPriceEstimated = true,
            priceEvidence = "DISKON Rp 8.500 -> Rp 7.800",
            netValue = 350.0
        )

        val fixed1 = ShelfProductPostProcessor.reconcilePriceWithEvidence(zeroDropped)
        assertEquals(19500.0, fixed1.priceIdr, 0.01)
        assertFalse(fixed1.isPriceEstimated)

        val fixed2 = ShelfProductPostProcessor.reconcilePriceWithEvidence(discounted)
        assertEquals(7800.0, fixed2.priceIdr, 0.01)
        assertFalse(fixed2.isPriceEstimated)
    }

    @Test
    fun calibratesBpomNutritionAccuratelyAndDistinguishesLessSugarVariant() {
        // LLM mistakenly returned per-serving (12g/8g/150kcal) for 1000ml carton -> must calibrate to 4x!
        val ultra1L = product(
            id = "p1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 1000ml",
            price = 19500.0,
            netValue = 1000.0,
            sugar = 12.0,
            protein = 8.0,
            kcal = 150.0
        )
        val calibratedMilk = IndonesianProductCatalog.calibrate(ultra1L)
        assertTrue(calibratedMilk.isNutritionVerified)
        assertFalse(calibratedMilk.isNutritionEstimated)
        assertEquals(48.0, calibratedMilk.sugarGPerPack, 0.01)
        assertEquals(32.0, calibratedMilk.proteinGPerPack, 0.01)
        assertEquals(600.0, calibratedMilk.caloriesKcalPerPack, 0.01)

        val pucukOriginal = product(
            id = "p2",
            brand = "Teh Pucuk Harum",
            name = "Teh Pucuk Harum 350ml",
            price = 5500.0,
            netValue = 350.0
        )
        val pucukLessSugar = product(
            id = "p3",
            brand = "Teh Pucuk Harum",
            name = "Teh Pucuk Harum Less Sugar 350ml",
            price = 5500.0,
            netValue = 350.0
        )

        val calOrig = IndonesianProductCatalog.calibrate(pucukOriginal)
        val calLess = IndonesianProductCatalog.calibrate(pucukLessSugar)
        assertTrue(calOrig.isNutritionVerified)
        assertTrue(calLess.isNutritionVerified)
        assertTrue("Less sugar must have substantially less sugar than original", calLess.sugarGPerPack < calOrig.sugarGPerPack - 8.0)
    }

    @Test
    fun nutritionPhysicsValidator_fixesImpossibleLowCaloriesOnUnknownProduct() {
        val unknown = product(
            id = "u1",
            brand = "Merek Baru XYZ",
            name = "Merek Baru XYZ Matcha Latte 300ml",
            price = 11000.0,
            netValue = 300.0,
            sugar = 30.0,
            protein = 5.0,
            kcal = 40.0 // Physically impossible: 30*4 + 5*4 = 140 kcal minimum!
        )

        val validated = ShelfProductPostProcessor.calibrateAndValidateNutrition(unknown)
        assertFalse(validated.isNutritionVerified)
        assertTrue(validated.caloriesKcalPerPack >= 140.0)
    }

    @Test
    fun nonFoodProducts_autoClassifiedZeroedAndNeverWinNutritionGoalsOverDrinks() {
        // Simulate LLM mistakenly tagging shampoo as food_beverage with fabricated calories
        val shampooSmall = product(
            id = "s1",
            brand = "Pantene",
            name = "Pantene Shampoo Anti Dandruff 160ml",
            price = 24000.0, // Rp 15.000 / 100ml
            netValue = 160.0,
            sugar = 5.0,
            protein = 2.0,
            kcal = 50.0,
            box = BoundingBox(100, 100, 500, 300)
        )
        val shampooLarge = product(
            id = "s2",
            brand = "Pantene",
            name = "Pantene Shampoo Anti Dandruff 340ml",
            price = 38000.0, // Rp 11.176 / 100ml (best value!)
            netValue = 340.0,
            sugar = 0.0,
            protein = 0.0,
            kcal = 0.0,
            box = BoundingBox(100, 350, 500, 600)
        )

        val processedAllNonFood = ShelfProductPostProcessor.process(listOf(shampooSmall, shampooLarge))
        assertEquals(2, processedAllNonFood.products.size)
        processedAllNonFood.products.forEach {
            assertEquals(ProductCategory.NON_FOOD, it.category)
            assertEquals(0.0, it.sugarGPerPack, 0.01)
            assertEquals(0.0, it.proteinGPerPack, 0.01)
            assertEquals(0.0, it.caloriesKcalPerPack, 0.01)
            assertFalse(it.isNutritionEstimated)
            assertFalse(it.isNutritionVerified)
        }

        // On an all-non-food shelf, RENDAH_GULA falls back honestly to cheapest per 100ml
        val nonFoodResult = ShelfMathEngine.evaluate(
            products = processedAllNonFood.products,
            goal = ShoppingGoal.RENDAH_GULA,
            aiShelfSummary = "Kemasan 340ml lebih hemat per 100ml."
        )
        assertTrue(nonFoodResult.isAllNonFood)
        assertEquals(2, nonFoodResult.nonFoodCount)
        assertEquals("s2", nonFoodResult.winner?.product?.id)
        assertTrue(nonFoodResult.heroReasonDetail.contains("Bukan makanan/minuman"))

        // On a mixed shelf (shampoo + drink), the edible drink must win RENDAH_GULA, not shampoo!
        val drink = product(
            id = "d1",
            brand = "Teh Pucuk Harum",
            name = "Teh Pucuk Harum Less Sugar 350ml",
            price = 5500.0,
            netValue = 350.0,
            box = BoundingBox(100, 650, 500, 900)
        )
        val processedMixed = ShelfProductPostProcessor.process(listOf(shampooLarge, drink))
        val mixedLowSugar = ShelfMathEngine.evaluate(
            products = processedMixed.products,
            goal = ShoppingGoal.RENDAH_GULA,
            aiShelfSummary = "Campuran."
        )
        assertFalse(mixedLowSugar.isAllNonFood)
        assertEquals(1, mixedLowSugar.nonFoodCount)
        assertEquals("d1", mixedLowSugar.winner?.product?.id)
    }

    @Test
    fun cloudCatalogOverridesBundledBpomAndPopulatesExtendedNutritionDetails() {
        val bundledProduct = product(
            id = "c1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            price = 7000.0,
            netValue = 250.0
        )
        // Bundled BPOM check: must populate NutritionDetails + ingredients + CLOUD_CATALOG source
        val fromBundled = IndonesianProductCatalog.calibrate(bundledProduct)
        assertEquals(NutritionSource.CLOUD_CATALOG, fromBundled.nutritionSource)
        assertNotNull(fromBundled.nutritionDetails.fatGPerPack)
        assertNotNull(fromBundled.nutritionDetails.ingredientsText)
        assertTrue(fromBundled.nutritionDetails.hasExtendedMacros)

        // Cloud override check: updated cloud profile takes priority over bundled values
        val cloudOverride = IndonesianProductCatalog.NutritionProfile(
            canonicalName = "Ultra Milk Full Cream (Cloud Rev 2026)",
            requiredTokens = listOf("ultra", "full", "cream"),
            unit = NetUnit.ML,
            sugarPer100 = 4.0,
            proteinPer100 = 3.5,
            caloriesPer100 = 62.0,
            fatPer100 = 3.2,
            sodiumMgPer100 = 40.0,
            ingredientsText = "Susu Sapi Segar 100% (Cloud Verified)",
            barcode = "8998009010200",
            sourceNote = "Katalog Cloud Firestore BPOM 2026"
        )
        val fromCloud = IndonesianProductCatalog.calibrate(bundledProduct, cloudEntries = listOf(cloudOverride))
        assertEquals(NutritionSource.CLOUD_CATALOG, fromCloud.nutritionSource)
        assertEquals(10.0, fromCloud.sugarGPerPack, 0.01) // 4.0 * 2.5
        assertEquals(8.8, fromCloud.proteinGPerPack, 0.1) // 3.5 * 2.5 = 8.75 -> 8.8
        assertEquals("8998009010200", fromCloud.nutritionDetails.barcode)
        assertEquals("Susu Sapi Segar 100% (Cloud Verified)", fromCloud.nutritionDetails.ingredientsText)
    }

    @Test
    fun expandedNonFoodDictionaryAndAllergenDetectorWorkAccurately() {
        val cif = product(id = "nf1", brand = "Cif", name = "Cif Cream Pembersih 500ml", price = 22000.0, netValue = 500.0)
        val superPell = product(id = "nf2", brand = "Super Pell", name = "Super Pell Apel 770ml", price = 14000.0, netValue = 770.0)
        val processed = ShelfProductPostProcessor.process(listOf(cif, superPell))
        assertEquals(2, processed.products.size)
        assertTrue(processed.products.all { it.category == ProductCategory.NON_FOOD })

        val wafer = product(
            id = "f1",
            brand = "Nabati",
            name = "Nabati Richeese Wafer Keju 50g",
            price = 3000.0,
            netValue = 50.0,
            unit = NetUnit.G
        ).copy(
            nutritionDetails = NutritionDetails(
                ingredientsText = "Tepung terigu, gula, minyak nabati, bubuk whey, bubuk keju, lesitin kedelai."
            )
        )
        val matches = AllergenDetector.findMatches(
            wafer,
            setOf(AllergenOption.MILK, AllergenOption.GLUTEN, AllergenOption.SOY, AllergenOption.NUTS)
        )
        val matchedOptions = matches.map { it.allergen }.toSet()
        assertTrue(AllergenOption.MILK in matchedOptions)
        assertTrue(AllergenOption.GLUTEN in matchedOptions)
        assertTrue(AllergenOption.SOY in matchedOptions)
        assertFalse(AllergenOption.NUTS in matchedOptions)
    }

    @Test
    fun preservesOneSidedVariantMarkersAndSlenderEdgeBottles() {
        val regularTea = product(
            id = "t1",
            brand = "Teh Pucuk Harum",
            name = "Teh Pucuk Harum 350ml",
            price = 5000.0,
            netValue = 350.0,
            box = BoundingBox(100, 100, 500, 240)
        )
        val lessSugarTea = product(
            id = "t2",
            brand = "Teh Pucuk Harum",
            name = "Teh Pucuk Harum Less Sugar 350ml",
            price = 5000.0,
            netValue = 350.0,
            box = BoundingBox(100, 260, 500, 400)
        )
        // Slender vertical edge bottle (width=20, height=220 -> area 4400 >= 400) with LOW confidence & estimated price
        val slenderEdgeBottle = product(
            id = "b1",
            brand = "Fruit Tea",
            name = "Fruit Tea Blackcurrant 350ml",
            price = 6000.0,
            isPriceEstimated = true,
            netValue = 350.0,
            confidence = DetectionConfidence.LOW,
            box = BoundingBox(200, 960, 420, 980)
        )

        val processed = ShelfProductPostProcessor.process(
            listOf(regularTea, lessSugarTea, slenderEdgeBottle)
        )
        assertEquals(3, processed.products.size)
        assertEquals(0, processed.duplicateMergedCount)
        assertEquals(setOf("t1", "t2", "b1"), processed.products.map { it.id }.toSet())
    }

    @Test
    fun retainsLowConfidenceBrandedEdgeItem_andPreservesUnlistedSubVariantAtSeparateBox() {
        // Explicit brand ("Oreo") + generic category noun ("Biskuit 133g") at edge without price tag MUST NOT be dropped
        val brandedEdgeSnack = product(
            id = "e1",
            brand = "Oreo",
            name = "Biskuit 133g",
            price = 9500.0,
            isPriceEstimated = true,
            netValue = 133.0,
            unit = NetUnit.G,
            confidence = DetectionConfidence.LOW,
            box = BoundingBox(760, 20, 960, 170)
        )

        // Two products sharing many tokens + 1 unlisted distinguishing token ("Marshmallow") at separate shelf boxes MUST stay separate
        val subVariantA = product(
            id = "v1",
            brand = "Lotte",
            name = "Lotte Choco Pie Soft Cake Fun Pack Special Edition 168g",
            price = 18500.0,
            netValue = 168.0,
            unit = NetUnit.G,
            box = BoundingBox(200, 100, 480, 280)
        )
        val subVariantB = product(
            id = "v2",
            brand = "Lotte",
            name = "Lotte Choco Pie Soft Cake Fun Pack Special Edition Marshmallow 168g",
            price = 19500.0,
            netValue = 168.0,
            unit = NetUnit.G,
            box = BoundingBox(200, 320, 480, 500)
        )

        // Meanwhile, Indonesian spelling variants ("Coklat" vs "Cokelat") of identical facings MUST still merge into 1 card!
        val coklatFacing1 = product(
            id = "c1",
            brand = "Ultra Milk",
            name = "Ultra Milk Coklat 250ml",
            price = 7200.0,
            netValue = 250.0,
            unit = NetUnit.ML,
            box = BoundingBox(100, 550, 420, 680)
        )
        val cokelatFacing2 = product(
            id = "c2",
            brand = "Ultra Milk",
            name = "Ultra Milk UHT Cokelat 250 ml",
            price = 7200.0,
            priceEvidence = "Rp 7.200",
            isPriceEstimated = false,
            netValue = 250.0,
            unit = NetUnit.ML,
            box = BoundingBox(100, 700, 420, 830)
        )

        val processed = ShelfProductPostProcessor.process(
            listOf(brandedEdgeSnack, subVariantA, subVariantB, coklatFacing1, cokelatFacing2)
        )
        assertEquals(4, processed.products.size)
        assertEquals(1, processed.duplicateMergedCount)
        assertTrue(processed.products.any { it.id == "e1" })
        assertTrue(processed.products.any { it.id == "v1" })
        assertTrue(processed.products.any { it.id == "v2" })
        val mergedMilk = processed.products.single { it.brand == "Ultra Milk" }
        assertEquals(2, mergedMilk.facingCount)
    }
}
