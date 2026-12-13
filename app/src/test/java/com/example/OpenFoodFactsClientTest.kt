package com.example

import com.example.data.OpenFoodFactsClient
import com.example.model.BoundingBox
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.RawShelfProduct
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenFoodFactsClientTest {

    private val client = OpenFoodFactsClient()

    private fun baseProduct(
        brand: String = "Oatside",
        name: String = "Oatside Barista Blend 200ml",
        netMl: Double = 200.0
    ) = RawShelfProduct(
        id = "off_1",
        brand = brand,
        name = name,
        priceIdr = 9500.0,
        isPriceEstimated = false,
        netContentValue = netMl,
        netContentUnit = NetUnit.ML,
        promoLabelSeen = null,
        sugarGPerPack = 5.0,
        proteinGPerPack = 1.0,
        caloriesKcalPerPack = 90.0,
        isNutritionEstimated = true,
        box2d = BoundingBox(100, 100, 400, 300),
        shortInsight = "Susu oat."
    )

    @Test
    fun parseBestCandidate_extractsFactualMacrosSodiumIngredientsAndScalesPerPack() {
        val sampleJson = """
            {
              "products": [
                {
                  "code": "8885019250012",
                  "product_name": "Oatside Barista Blend Oat Milk",
                  "brands": "Oatside",
                  "serving_size": "200 ml",
                  "ingredients_text_id": "Air, Oat (10%), Minyak Kanola, Pengatur Keasaman, Kalsium Karbonat, Garam Laut.",
                  "nutriments": {
                    "energy-kcal_100g": 65,
                    "sugars_100g": 3.0,
                    "proteins_100g": 1.2,
                    "fat_100g": 3.5,
                    "saturated-fat_100g": 0.4,
                    "carbohydrates_100g": 7.1,
                    "fiber_100g": 0.8,
                    "sodium_100g": 0.045
                  }
                }
              ]
            }
        """.trimIndent()

        val match = client.parseBestCandidate(
            jsonBody = sampleJson,
            targetBrand = "Oatside",
            targetName = "Oatside Barista Blend 200ml"
        )
        assertNotNull(match)
        assertEquals("8885019250012", match!!.barcode)
        assertEquals(45.0, match.sodiumMgPer100!!, 0.1)
        assertEquals("200 ml", match.servingSizeText)
        assertTrue(match.ingredientsText!!.contains("Oat (10%)"))

        val enriched = client.applyLookupResult(baseProduct(netMl = 200.0), match)
        assertTrue(enriched.isNutritionVerified)
        assertFalse(enriched.isNutritionEstimated)
        assertEquals(NutritionSource.OPEN_FOOD_FACTS, enriched.nutritionSource)
        assertEquals(6.0, enriched.sugarGPerPack, 0.01) // 3.0 * 2
        assertEquals(2.4, enriched.proteinGPerPack, 0.01) // 1.2 * 2
        assertEquals(130.0, enriched.caloriesKcalPerPack, 0.01) // 65 * 2
        assertEquals(7.0, enriched.nutritionDetails.fatGPerPack!!, 0.01)
        assertEquals(90.0, enriched.nutritionDetails.sodiumMgPerPack!!, 0.5)
        assertEquals("8885019250012", enriched.nutritionDetails.barcode)
    }

    @Test
    fun parseBestCandidate_rejectsBrandMismatchAndImpossibleNutritionValues() {
        val mismatchedAndCorruptJson = """
            {
              "products": [
                {
                  "code": "1111111111111",
                  "product_name": "Different Brand Barista Blend",
                  "brands": "OtherBrand",
                  "nutriments": {
                    "energy-kcal_100g": 50,
                    "sugars_100g": 4.0,
                    "proteins_100g": 1.0
                  }
                },
                {
                  "code": "2222222222222",
                  "product_name": "Oatside Barista Blend",
                  "brands": "Oatside",
                  "nutriments": {
                    "energy-kcal_100g": 5000,
                    "sugars_100g": 180.0,
                    "proteins_100g": 1.0
                  }
                }
              ]
            }
        """.trimIndent()

        val match = client.parseBestCandidate(
            jsonBody = mismatchedAndCorruptJson,
            targetBrand = "Oatside",
            targetName = "Oatside Barista Blend 200ml"
        )
        assertNull(match)
    }

    @Test
    fun enrichProduct_neverThrowsNullPointerExceptionOnHttp503OrEmptyResult() = runBlocking {
        val failing503Client = OpenFoodFactsClient(
            httpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("".toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()
        )
        val empty200Client = OpenFoodFactsClient(
            httpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"products":[]}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()
        )

        val item = baseProduct(brand = "MerekUnik", name = "MerekUnik Keripik 100g", netMl = 100.0)
            .copy(netContentUnit = NetUnit.G)

        val after503 = failing503Client.enrichProduct(item)
        assertEquals(item, after503)

        val afterEmpty1 = empty200Client.enrichProduct(item)
        val afterEmpty2 = empty200Client.enrichProduct(item) // hits cached Miss entry
        assertEquals(item, afterEmpty1)
        assertEquals(item, afterEmpty2)
    }
}
