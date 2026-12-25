package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.OcrTextHint
import com.example.data.ShelfOcrHints
import com.example.data.ShelfScannerRepository
import com.example.model.BoundingBox
import com.example.model.GeminiShelfResponse
import com.example.model.NetUnit
import com.example.model.RawShelfProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketException
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShelfScannerRepositoryParseTest {

    private val repository = ShelfScannerRepository()

    @Test
    fun parseResponse_handlesMarkdownFencesDuplicateIdsUnitConversionAndInvertedBoxes() {
        val rawJson = """
            ```json
            {
              "shelf_summary": "Susu 1.5L paling hemat.",
              "products": [
                {
                  "id": "prod_1",
                  "name": "Susu Botol Besar 1.5L",
                  "price_idr": 24000,
                  "is_price_estimated": false,
                  "net_content_value": 1.5,
                  "net_content_unit": "l",
                  "promo_label_seen": "null",
                  "sugar_g_per_pack": 45,
                  "protein_g_per_pack": 36,
                  "calories_kcal_per_pack": 720,
                  "is_nutrition_estimated": false,
                  "box_2d": [600, 500, 120, 200],
                  "short_insight": "Ukuran besar lebih ekonomis."
                },
                {
                  "id": "prod_1",
                  "name": "Beras Mini 0.5kg",
                  "price_idr": 12000,
                  "is_price_estimated": false,
                  "net_content_value": 0.5,
                  "net_content_unit": "kg",
                  "promo_label_seen": "Hemat 10%",
                  "sugar_g_per_pack": 0,
                  "protein_g_per_pack": 15,
                  "calories_kcal_per_pack": 1700,
                  "is_nutrition_estimated": true,
                  "box_2d": [100, 600, 450, 900],
                  "short_insight": "Cocok untuk stok."
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = repository.parseResponse(rawJson)
        assertEquals(2, parsed.products.size)

        val first = parsed.products[0]
        val second = parsed.products[1]

        // Duplicate IDs must be deduplicated to prevent Compose LazyColumn crashes
        assertEquals("prod_1", first.id)
        assertEquals("prod_1_2", second.id)

        // Liter & kilogram values converted to ml / g
        assertEquals(NetUnit.ML, first.netContentUnit)
        assertEquals(1500.0, first.netContentValue, 0.01)
        assertEquals(NetUnit.G, second.netContentUnit)
        assertEquals(500.0, second.netContentValue, 0.01)

        // String "null" promo sanitized to real null
        assertNull(first.promoLabelSeen)
        assertEquals("Hemat 10%", second.promoLabelSeen)

        // Inverted bounding box normalized
        assertEquals(120, first.box2d.ymin)
        assertEquals(200, first.box2d.xmin)
        assertEquals(600, first.box2d.ymax)
        assertEquals(500, first.box2d.xmax)
    }

    @Test
    fun parseResponse_recoversCompleteProductsFromTruncatedJsonStream() {
        val truncatedJson = """
            {
              "shelf_summary": "Rak snack lengkap.",
              "products": [
                {
                  "id": "p1",
                  "brand": "Pringles",
                  "name": "Pringles Original 107g",
                  "product_category": "food_beverage",
                  "price_idr": 24500,
                  "is_price_estimated": false,
                  "net_content_value": 107,
                  "net_content_unit": "g",
                  "sugar_g_per_pack": 2,
                  "protein_g_per_pack": 6,
                  "calories_kcal_per_pack": 560,
                  "is_nutrition_estimated": false,
                  "box_2d": [100, 100, 500, 350],
                  "short_insight": "Keripik kentang kaleng."
                },
                {
                  "id": "p2",
                  "brand": "Potabee",
                  "name": "Potabee Seaweed 68g",
                  "price_idr": 11500
        """.trimIndent()

        val parsed = repository.parseResponse(truncatedJson)
        assertEquals(1, parsed.products.size)
        assertEquals("Pringles Original 107g", parsed.products.single().name)
    }

    @Test
    fun isTransientAiFailure_retriesNetworkAnd503ButNotAppCheck403() {
        assertTrue(repository.isTransientAiFailure(SocketException("Software caused connection abort")))
        assertTrue(repository.isTransientAiFailure(IOException("HTTP 503 Service Unavailable")))
        assertTrue(repository.isTransientAiFailure(RuntimeException("RESOURCE_EXHAUSTED 429 quota")))
        assertFalse(repository.isTransientAiFailure(RuntimeException("HTTP 403 App Check token invalid")))
        assertFalse(repository.isTransientAiFailure(RuntimeException("HTTP 401 Unauthorized")))
        assertTrue(repository.isTransientAiFailure(RuntimeException("HTTP 404 Model not found")))
    }

    @Test
    fun bitmapFingerprintCache_matchesIdenticalImagesAndDistinguishesDifferentImages() {
        val bmpA1 = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val bmpA2 = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val bmpB = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }

        val fpA1 = repository.computeBitmapFingerprint(bmpA1)
        val fpA2 = repository.computeBitmapFingerprint(bmpA2)
        val fpB = repository.computeBitmapFingerprint(bmpB)

        assertEquals(fpA1, fpA2)
        assertNotEquals(fpA1, fpB)

        val dummy = GeminiShelfResponse(products = emptyList(), shelfSummary = "Cached")
        repository.putCachedShelfResponse(fpA1, dummy)
        assertNotNull(repository.getCachedShelfResponse(fpA2))
        assertNull(repository.getCachedShelfResponse(fpB))
    }

    @Test
    fun parseResponse_supportsProductsFirstSchemaAndSynthesizesOptionalFields() {
        val productsFirstTruncated = """
            {
              "products": [
                {
                  "brand": "Indomie",
                  "name": "Indomie Goreng 85g",
                  "product_category": "food_beverage",
                  "price_idr": 3100,
                  "price_evidence": "Rp 3.100",
                  "is_price_estimated": false,
                  "net_content_value": 85,
                  "net_content_unit": "g",
                  "sugar_g_per_pack": 6,
                  "protein_g_per_pack": 8,
                  "calories_kcal_per_pack": 380,
                  "box_2d": [100, 80, 420, 280]
                },
                {
                  "brand": "Mie Sedaap",
                  "name": "Mie Sedaap Goreng 90g",
                  "price_idr": 3200
        """.trimIndent()

        val parsed = repository.parseResponse(productsFirstTruncated)
        assertEquals(1, parsed.products.size)
        assertEquals("prod_1", parsed.products.single().id)
        assertTrue(parsed.shelfSummary.contains("1 produk unik"))
        assertTrue(parsed.products.single().shortInsight.isNotBlank())
    }

    @Test
    fun lowRecallRescue_mergesMissedBrandsWithoutDuplicatingExistingSkus() {
        val initialJson = """
            {
              "products": [
                {
                  "id": "p1",
                  "brand": "Ultra Milk",
                  "name": "Ultra Milk Full Cream 250ml",
                  "product_category": "food_beverage",
                  "price_idr": 6900,
                  "price_evidence": "Rp 6.900",
                  "is_price_estimated": false,
                  "net_content_value": 250,
                  "net_content_unit": "ml",
                  "sugar_g_per_pack": 12,
                  "protein_g_per_pack": 8,
                  "calories_kcal_per_pack": 150,
                  "box_2d": [100, 100, 450, 260]
                },
                {
                  "id": "p2",
                  "brand": "Teh Pucuk Harum",
                  "name": "Teh Pucuk Harum 350ml",
                  "product_category": "food_beverage",
                  "price_idr": 5000,
                  "is_price_estimated": false,
                  "net_content_value": 350,
                  "net_content_unit": "ml",
                  "sugar_g_per_pack": 18,
                  "protein_g_per_pack": 0,
                  "calories_kcal_per_pack": 80,
                  "box_2d": [100, 280, 450, 430]
                }
              ],
              "skipped_obscured_count": 3,
              "shelf_summary": "Baru 2 produk."
            }
        """.trimIndent()

        val base = repository.parseResponse(initialJson)
        assertEquals(2, base.products.size)
        assertTrue(repository.shouldTriggerLowRecallRescue(base, usedFallback = true))
        assertTrue(repository.shouldTriggerLowRecallRescue(base, usedFallback = false))

        val rescueJson = """
            {
              "products": [
                {
                  "id": "p1",
                  "brand": "Ultra Milk",
                  "name": "Ultra Milk Full Cream 250ml",
                  "product_category": "food_beverage",
                  "price_idr": 6900,
                  "is_price_estimated": false,
                  "net_content_value": 250,
                  "net_content_unit": "ml",
                  "sugar_g_per_pack": 12,
                  "protein_g_per_pack": 8,
                  "calories_kcal_per_pack": 150,
                  "box_2d": [105, 102, 448, 258]
                },
                {
                  "id": "p_new_1",
                  "brand": "Pocari Sweat",
                  "name": "Pocari Sweat 500ml",
                  "product_category": "food_beverage",
                  "price_idr": 8500,
                  "is_price_estimated": true,
                  "net_content_value": 500,
                  "net_content_unit": "ml",
                  "sugar_g_per_pack": 27,
                  "protein_g_per_pack": 0,
                  "calories_kcal_per_pack": 110,
                  "box_2d": [500, 120, 860, 280]
                },
                {
                  "id": "p_new_2",
                  "brand": "Sosro",
                  "name": "Fruit Tea Apple 350ml",
                  "product_category": "food_beverage",
                  "price_idr": 5500,
                  "is_price_estimated": true,
                  "net_content_value": 350,
                  "net_content_unit": "ml",
                  "sugar_g_per_pack": 20,
                  "protein_g_per_pack": 0,
                  "calories_kcal_per_pack": 80,
                  "box_2d": [500, 520, 860, 700]
                }
              ],
              "skipped_obscured_count": 0,
              "shelf_summary": "Total 4 produk unik terdeteksi di seluruh rak."
            }
        """.trimIndent()

        val merged = repository.mergeRescueProducts(base, rescueJson)
        assertEquals(4, merged.products.size)
        assertTrue(merged.products.any { it.name.contains("Pocari Sweat") })
        assertTrue(merged.products.any { it.name.contains("Fruit Tea Apple") })
    }

    @Test
    fun isQuotaLimitFailure_distinguishes429FromServerOverloaded() {
        assertTrue(repository.isQuotaLimitFailure(RuntimeException("HTTP 429 RESOURCE_EXHAUSTED quota")))
        assertFalse(repository.isQuotaLimitFailure(RuntimeException("Gemini Developer API is overloaded. Please try again later.")))
        assertTrue(repository.isTransientAiFailure(RuntimeException("Gemini Developer API is overloaded. Please try again later.")))
        assertTrue(repository.isTransientAiFailure(RuntimeException("Content generation stopped. Reason: MAX_TOKENS")))
        assertTrue(repository.isModelUnavailableFailure(RuntimeException("HTTP 404 Model gemini-helium not found")))
        assertFalse(repository.isModelUnavailableFailure(RuntimeException("Gemini Developer API is overloaded.")))
    }

    @Test
    fun gapFillSweep_triggersOnDenseSkippedCountAndUncoveredOcrClusters_ignoringMultiFacingSiblings() {
        val products = (1..8).map { idx ->
            RawShelfProduct(
                id = "p_$idx",
                brand = "Ultra Milk",
                name = "Ultra Milk Varian$idx 250ml",
                priceIdr = 6900.0,
                isPriceEstimated = false,
                netContentValue = 250.0,
                netContentUnit = NetUnit.ML,
                promoLabelSeen = null,
                sugarGPerPack = 12.0,
                proteinGPerPack = 8.0,
                caloriesKcalPerPack = 150.0,
                isNutritionEstimated = false,
                box2d = BoundingBox(100, (idx - 1) * 100 + 20, 420, (idx - 1) * 100 + 100),
                shortInsight = "Susu UHT.",
                facingCount = if (idx == 8) 2 else 1
            )
        }

        // Case 1: 8 products detected on primary model, but AI reported skippedObscuredCount = 5 -> MUST trigger sweep!
        val skippedDense = GeminiShelfResponse(
            products = products,
            shelfSummary = "8 produk.",
            skippedObscuredCount = 5
        )
        assertTrue(repository.shouldTriggerLowRecallRescue(skippedDense, usedFallback = false, uncoveredOcrClusterCount = 0))

        // Case 2: 0 reported skipped, OCR only sees text inside p_1 and adjacent 2nd facing of p_8 -> 0 uncovered clusters!
        val coveredHints = ShelfOcrHints(
            productHints = listOf(
                OcrTextHint("Ultra Milk", BoundingBox(150, 35, 220, 90), isPriceOrPromo = false),
                OcrTextHint("Ultra Milk", BoundingBox(150, 815, 220, 875), isPriceOrPromo = false)
            )
        )
        val uncoveredZero = repository.findUncoveredOcrProductClusters(coveredHints, products)
        assertEquals(0, uncoveredZero.size)
        val cleanBase = skippedDense.copy(skippedObscuredCount = 0)
        assertFalse(repository.shouldTriggerLowRecallRescue(cleanBase, usedFallback = false, uncoveredOcrClusterCount = uncoveredZero.size))

        // Case 3: OCR reads a visible bottom-row brand ("Chitato Sapi Panggang") outside all detected boxes -> 1 uncovered cluster -> triggers sweep!
        val missedRowHints = ShelfOcrHints(
            productHints = listOf(
                OcrTextHint("Chitato", BoundingBox(620, 140, 680, 240), isPriceOrPromo = false),
                OcrTextHint("Sapi Panggang", BoundingBox(690, 145, 735, 245), isPriceOrPromo = false)
            )
        )
        val uncoveredBottom = repository.findUncoveredOcrProductClusters(missedRowHints, products)
        assertEquals(1, uncoveredBottom.size)
        assertTrue(repository.shouldTriggerLowRecallRescue(cleanBase, usedFallback = false, uncoveredOcrClusterCount = uncoveredBottom.size))
    }

    @Test
    fun flagshipTierPriority_alwaysPrefersHydrogenBeforeFlashLite_andCooldownSkipsDeadTiers() {
        assertEquals(
            listOf("gemini-helium", "gemini-4-hydrogen", "gemini-3.5-flash-lite"),
            repository.buildAuditTierOrder(hasHelium = true, hasHydrogen = true)
        )
        assertEquals(
            listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite"),
            repository.buildAuditTierOrder(hasHelium = false, hasHydrogen = true)
        )

        repository.markModelCooldown("gemini-helium", durationMs = 60_000L, nowMs = 1_000L)
        assertTrue(repository.isModelOnCooldown("gemini-helium", nowMs = 30_000L))
        assertFalse(repository.isModelOnCooldown("gemini-helium", nowMs = 62_000L))
    }

    @Test
    fun parseQuotaCooldownMs_parsesRetryDelayAndDailyLimit() {
        val dailyErr = RuntimeException(
            "Quota exceeded for metric: generate_content_free_tier_requests, limit: 20, " +
                "Generate content requests per day limit exceeded on Free Tier. Please retry in 2h30m15.5s."
        )
        assertEquals((2 * 3600L + 30 * 60L + 16L) * 1000L, repository.parseQuotaCooldownMs(dailyErr))

        val dailyNoDelay = RuntimeException("Requests per day limit exceeded on Free Tier")
        assertEquals(60 * 60 * 1000L, repository.parseQuotaCooldownMs(dailyNoDelay))

        val rpmErr = RuntimeException("HTTP 429 Too Many Requests")
        assertEquals(60 * 1000L, repository.parseQuotaCooldownMs(rpmErr))

        val fallbackDense = GeminiShelfResponse(
            products = (1..8).map { i ->
                RawShelfProduct(
                    id = "p_$i",
                    name = "Produk $i",
                    brand = "Brand $i",
                    netContentValue = 250.0,
                    netContentUnit = NetUnit.ML,
                    priceIdr = 5000.0,
                    isPriceEstimated = false,
                    promoLabelSeen = null,
                    sugarGPerPack = 5.0,
                    proteinGPerPack = 1.0,
                    caloriesKcalPerPack = 100.0,
                    isNutritionEstimated = false,
                    box2d = BoundingBox(100, (i - 1) * 100, 300, i * 100),
                    shortInsight = ""
                )
            },
            shelfSummary = "8 produk."
        )
        assertTrue(repository.shouldTriggerLowRecallRescue(fallbackDense, usedFallback = true, uncoveredOcrClusterCount = 0))
    }
}
