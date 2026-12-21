package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.ImageUtils
import com.example.data.OcrTextHint
import com.example.data.OnDeviceShelfMlAnalyzer
import com.example.data.OpenFoodFactsClient
import com.example.data.ShelfOcrHints
import com.example.domain.IndonesianProductCatalog
import com.example.model.BoundingBox
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.ui.buildBarcodeDraftFromOff
import com.example.ui.buildBarcodeDraftFromProfile
import com.example.ui.buildBarcodeProduct
import kotlinx.coroutines.test.runTest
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
class OnDeviceMlAndBarcodeTest {

    @Test
    fun photoQualityAnalyzer_detectsDarkAndSharpPhotos() = runTest {
        val darkBmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(18, 18, 18))
        }
        val darkReport = OnDeviceShelfMlAnalyzer.assessPhotoQuality(darkBmp)
        assertTrue(darkReport.isTooDark)
        assertTrue(darkReport.hasWarning)

        // High-contrast grid simulates sharp edges & legible shelf text
        val sharpBmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        for (y in 0 until 120) {
            for (x in 0 until 120) {
                val c = if (((x / 4) + (y / 4)) % 2 == 0) Color.rgb(210, 210, 210) else Color.rgb(70, 70, 70)
                sharpBmp.setPixel(x, y, c)
            }
        }
        val sharpReport = OnDeviceShelfMlAnalyzer.assessPhotoQuality(sharpBmp)
        assertFalse(sharpReport.isTooDark)
        assertFalse(sharpReport.isOverexposed)
        assertFalse(sharpReport.isBlurry)
        assertNull(sharpReport.adviceText)
    }

    @Test
    fun ocrHintBuilder_formatsSpatialPriceAndLabelHintsCompactly() {
        val hints = ShelfOcrHints(
            priceHints = listOf(
                OcrTextHint("Rp 19.500", BoundingBox(420, 100, 460, 210), isPriceOrPromo = true)
            ),
            productHints = listOf(
                OcrTextHint("Ultra Milk 1000ml", BoundingBox(100, 90, 400, 230), isPriceOrPromo = false)
            )
        )
        val promptBlock = hints.buildPromptHintBlock()
        assertTrue(promptBlock.contains("Rp 19.500"))
        assertTrue(promptBlock.contains("Ultra Milk 1000ml"))
        assertTrue(promptBlock.contains("[420,100,460,210]"))
    }

    @Test
    fun offlineNutritionLabelParser_extractsBpomMetricsAndScalesByServings() {
        val sampleOcr = """
            INFORMASI NILAI GIZI
            Takaran Saji : 250 ml
            4 Sajian per Kemasan
            Energi Total : 150 kkal
            Lemak Total : 8 g
            Lemak Jenuh : 5 g
            Protein : 8 g
            Karbohidrat Total : 12 g
            Gula : 12 g
            Natrium : 110 mg
            Komposisi: Susu sapi segar, penstabil nabati.
        """.trimIndent()

        val parsed = OnDeviceShelfMlAnalyzer.parseNutritionLabelFromOcrText(sampleOcr)
        assertNotNull(parsed)
        assertEquals(48.0, parsed!!.sugarGPerPack, 0.01)
        assertEquals(32.0, parsed.proteinGPerPack, 0.01)
        assertEquals(600.0, parsed.caloriesKcalPerPack, 0.01)
        assertEquals(32.0, parsed.details.fatGPerPack!!, 0.01)
        assertEquals(440.0, parsed.details.sodiumMgPerPack!!, 0.01)
        assertEquals("250 ml", parsed.details.servingSizeText)
        assertTrue(parsed.details.ingredientsText!!.contains("Susu sapi segar"))
    }

    @Test
    fun cropNormalizedRegion_andRemapBoxToFullImage_preservesFullPhotoCoordinates() {
        val full = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        val region = BoundingBox(ymin = 500, xmin = 400, ymax = 900, xmax = 800)
        val (cropped, actualCrop) = ImageUtils.cropNormalizedRegion(full, region, paddingFraction = 0.0f)

        assertEquals(400, cropped.width)
        assertEquals(400, cropped.height)
        assertEquals(region, actualCrop)

        // A box spanning 25%..75% inside the crop should map to 600..800 vertically and 500..700 horizontally
        val localBox = BoundingBox(ymin = 250, xmin = 250, ymax = 750, xmax = 750)
        val remapped = ImageUtils.remapBoxToFullImage(localBox, actualCrop)
        assertEquals(600, remapped.ymin)
        assertEquals(500, remapped.xmin)
        assertEquals(800, remapped.ymax)
        assertEquals(700, remapped.xmax)
    }

    @Test
    fun openFoodFacts_parseBarcodeProductAndQuantity_handlesIndonesianJsonAndMultipacks() {
        val client = OpenFoodFactsClient()
        assertEquals(250.0 to NetUnit.ML, client.parseQuantity("250 ml"))
        assertEquals(1500.0 to NetUnit.ML, client.parseQuantity("1,5 L"))
        assertEquals(68.0 to NetUnit.G, client.parseQuantity("68 gr"))
        assertNull(client.parseQuantity("6 x 250 ml"))

        val offJson = """
            {
              "status": 1,
              "product": {
                "code": "8998009010200",
                "product_name_id": "Ultra Milk Full Cream",
                "brands": "Ultra Jaya",
                "quantity": "250 ml",
                "serving_size": "250 ml",
                "ingredients_text_id": "Susu sapi segar.",
                "nutriments": {
                  "energy-kcal_100g": 60,
                  "sugars_100g": 4.8,
                  "proteins_100g": 3.2,
                  "fat_100g": 3.2,
                  "sodium_100g": 0.044
                }
              }
            }
        """.trimIndent()

        val info = client.parseBarcodeProduct(offJson, "8998009010200")
        assertNotNull(info)
        assertEquals("Ultra Milk Full Cream", info!!.name)
        assertEquals(250.0, info.netValue!!, 0.01)
        assertEquals(NetUnit.ML, info.netUnit)
        assertNotNull(info.nutrition)

        val draft = buildBarcodeDraftFromOff(info)
        assertNotNull(draft)
        val product = buildBarcodeProduct(draft!!, priceIdr = 6900.0, netValue = 250.0, unit = NetUnit.ML, client::applyLookupResult)
        assertNotNull(product)
        assertEquals(NutritionSource.OPEN_FOOD_FACTS, product!!.nutritionSource)
        assertEquals(12.0, product.sugarGPerPack, 0.01)
        assertEquals(8.0, product.proteinGPerPack, 0.01)
    }

    @Test
    fun barcodeLookupInCatalog_matchesCloudOrBundledProfileByBarcode() {
        val cloudProfile = IndonesianProductCatalog.NutritionProfile(
            canonicalName = "Teh Pucuk Harum",
            unit = NetUnit.ML,
            requiredTokens = listOf("pucuk"),
            sugarPer100 = 5.1,
            proteinPer100 = 0.0,
            caloriesPer100 = 23.0,
            barcode = "8996001600269"
        )
        val found = IndonesianProductCatalog.findByBarcode("8996001600269", listOf(cloudProfile))
        assertNotNull(found)
        val draft = buildBarcodeDraftFromProfile("8996001600269", found!!)
        val product = buildBarcodeProduct(
            draft = draft,
            priceIdr = 4500.0,
            netValue = 350.0,
            unit = NetUnit.ML,
            applyOff = { p, _ -> p }
        )
        assertNotNull(product)
        assertEquals(NutritionSource.CLOUD_CATALOG, product!!.nutritionSource)
        assertEquals(17.9, product.sugarGPerPack, 0.1)
    }
}
