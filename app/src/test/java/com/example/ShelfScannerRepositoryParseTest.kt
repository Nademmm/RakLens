package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.ShelfScannerRepository
import com.example.model.GeminiShelfResponse
import com.example.model.NetUnit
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
}
