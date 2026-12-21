package com.example

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ShareCardRenderer
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.OfflineScanQueueRow
import com.example.data.local.RakLensDatabase
import com.example.domain.NutritionGrade
import com.example.domain.NutritionGradeCalculator
import com.example.domain.ShelfMathEngine
import com.example.model.BoundingBox
import com.example.model.ComparisonViewMode
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
import com.example.model.ShoppingGoal
import com.example.ui.components.CaptureHomeView
import com.example.ui.components.ComparisonSectionHeader
import com.example.ui.components.OnboardingDialog
import com.example.ui.components.PriceHistoryAnalyzer
import com.example.ui.components.PrivacyPolicyDialog
import com.example.ui.components.SpatialShelfViewer
import com.example.ui.theme.RakLensTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionFeaturesVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleProduct(
        id: String = "p1",
        name: String = "Ultra Milk Full Cream 1000ml",
        brand: String = "Ultra Milk",
        price: Double = 19500.0,
        isPriceEstimated: Boolean = false,
        netValue: Double = 1000.0,
        unit: NetUnit = NetUnit.ML,
        sugar: Double = 48.0,
        protein: Double = 32.0,
        kcal: Double = 600.0,
        verified: Boolean = true,
        category: ProductCategory = ProductCategory.FOOD_BEVERAGE,
        details: NutritionDetails = NutritionDetails()
    ) = RawShelfProduct(
        id = id,
        brand = brand,
        name = name,
        priceIdr = price,
        isPriceEstimated = isPriceEstimated,
        netContentValue = netValue,
        netContentUnit = unit,
        promoLabelSeen = null,
        sugarGPerPack = sugar,
        proteinGPerPack = protein,
        caloriesKcalPerPack = kcal,
        isNutritionEstimated = !verified,
        isNutritionVerified = verified,
        nutritionSource = if (!category.supportsNutrition) NutritionSource.NOT_APPLICABLE
        else if (verified) NutritionSource.CLOUD_CATALOG else NutritionSource.AI_ESTIMATE,
        box2d = BoundingBox(100, 100, 500, 350),
        shortInsight = "Ringkas.",
        category = category,
        nutritionDetails = details
    )

    @Test
    fun roomLocalRepository_persistsGuestHistoryFavoritesSugarDiaryOfflineQueueAndVerifiedPrices() = runTest {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            RakLensDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val repo = LocalRakLensRepository(db.dao())
            val verifiedProd = sampleProduct(id = "v1", price = 19500.0, isPriceEstimated = false)
            val estimatedProd = sampleProduct(id = "e1", name = "Teh Manis 350ml", price = 5000.0, isPriceEstimated = true)
            val analysis = ShelfMathEngine.evaluate(
                products = listOf(verifiedProd, estimatedProd),
                goal = ShoppingGoal.PALING_HEMAT,
                aiShelfSummary = "Ringkasan."
            )

            // 1. Guest Scan History
            val scanId = repo.saveScanHistory(analysis, storeName = "Indomaret")
            val histories = repo.observeScanHistory().first()
            assertEquals(1, histories.size)
            assertEquals("Indomaret", histories.single().storeName)
            repo.deleteScanHistory(scanId)
            assertTrue(repo.observeScanHistory().first().isEmpty())

            // 2. Guest Favorites + Quantity
            val favId = repo.addFavorite(analysis.rankedProducts.first(), quantity = 1)
            repo.updateFavoriteQuantity(favId, 3)
            val favs = repo.observeFavorites().first()
            assertEquals(1, favs.size)
            assertEquals(3, favs.single().quantity)
            repo.toggleFavoritePurchased(favId, true)
            repo.clearPurchasedFavorites()
            assertTrue(repo.observeFavorites().first().isEmpty())

            // 3. Offline Queue
            val queued = repo.enqueueOfflinePhoto("/tmp/fake_shelf.jpg", "Alfamart")
            assertEquals(1, repo.observeOfflineQueue().first().size)
            repo.removeOfflineQueueItem(queued)
            assertTrue(repo.observeOfflineQueue().first().isEmpty())

            // 4. Daily Sugar Diary
            val log = repo.logConsumedProduct("Teh Pucuk 350ml", sugarGrams = 18.0, proteinGrams = 0.0, caloriesKcal = 80.0)
            val todayLogs = repo.observeTodaySugar().first()
            assertEquals(1, todayLogs.size)
            assertEquals(18.0, todayLogs.single().sugarGrams, 0.01)
            repo.deleteSugarLog(log.id)
            assertTrue(repo.observeTodaySugar().first().isEmpty())

            // 5. Verified Price History (must record verifiedProd, must ignore estimatedProd!)
            val recordedCount = repo.recordVerifiedPrices(analysis.rankedProducts, storeName = "Indomaret")
            assertEquals(1, recordedCount)
            val historyRows = repo.observeAllPriceHistory().first()
            assertEquals(1, historyRows.size)

            val cheaperNow = verifiedProd.copy(priceIdr = 18000.0)
            val trend = PriceHistoryAnalyzer.computeTrendNote(cheaperNow, historyRows)
            assertNotNull(trend)
            assertTrue(trend!!.contains("Lebih murah"))
            assertTrue(trend.contains("Indomaret"))
        } finally {
            db.close()
        }
    }

    @Test
    fun nutritionGradeCalculator_assignsHonestGradesOnlyForVerifiedFood() {
        val water = sampleProduct(name = "Aqua 600ml", netValue = 600.0, sugar = 0.0, verified = true)
        assertEquals(NutritionGrade.A, NutritionGradeCalculator.evaluate(water).grade)

        val sweetTea = sampleProduct(name = "Teh Manis 250ml", netValue = 250.0, sugar = 30.0, verified = true)
        assertEquals(NutritionGrade.D, NutritionGradeCalculator.evaluate(sweetTea).grade)

        val unverifiedAi = sampleProduct(name = "Minuman Baru 300ml", sugar = 0.0, verified = false)
        assertEquals(NutritionGrade.UNVERIFIED, NutritionGradeCalculator.evaluate(unverifiedAi).grade)

        val shampoo = sampleProduct(
            name = "Pantene 340ml",
            sugar = 0.0,
            verified = false,
            category = ProductCategory.NON_FOOD
        )
        assertEquals(NutritionGrade.NOT_APPLICABLE, NutritionGradeCalculator.evaluate(shampoo).grade)
    }

    @Test
    fun shareCardRenderer_generatesValidHighResBitmap() {
        val shelfBmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.DKGRAY)
        }
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(sampleProduct(id = "1"), sampleProduct(id = "2", name = "Indomilk 1L", price = 21000.0)),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Ultra Milk paling hemat."
        )
        val rendered = ShareCardRenderer.renderBitmap(shelfBmp, analysis)
        assertEquals(1080, rendered.width)
        assertTrue(rendered.height > 800)
        rendered.recycle()
    }

    @Test
    fun newUiControls_barcodeOfflineQueueRegionRescanCompareOnboardingAndPrivacy_renderCleanly() {
        var barcodeClicked = false
        var offlineClicked = false
        var manualClicked = false
        var compareClicked = false
        var onboardingFinished = false

        val sampleBmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(sampleProduct(id = "p1"), sampleProduct(id = "p2", name = "Frisian Flag 1L", price = 20500.0)),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Ringkas."
        )

        composeRule.setContent {
            RakLensTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    CaptureHomeView(
                        onOpenCamera = {},
                        onUploadPhoto = {},
                        onScanBarcode = { barcodeClicked = true },
                        offlineQueue = listOf(
                            OfflineScanQueueRow(id = "q1", imageFilePath = "/tmp/a.jpg", createdAtMillis = 1L)
                        ),
                        onProcessOfflineItem = { offlineClicked = true },
                        onSelectSample = {},
                        permissionWarning = null
                    )
                    SpatialShelfViewer(
                        bitmap = sampleBmp,
                        rankedProducts = analysis.rankedProducts,
                        goal = analysis.goal,
                        showOverlay = true,
                        onToggleOverlay = {},
                        selectedProductId = null,
                        onSelectProduct = {},
                        photoQualityAdvice = "Foto agak gelap.",
                        onRescanRegion = {},
                        onAddManualClick = { manualClicked = true }
                    )
                    ComparisonSectionHeader(
                        productCount = 2,
                        viewMode = ComparisonViewMode.CARDS,
                        onChangeViewMode = {},
                        onToggleCompareMode = { compareClicked = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("barcode_scan_button").performScrollTo().performClick()
        assertTrue(barcodeClicked)
        composeRule.onNodeWithTag("process_offline_q1").performScrollTo().performClick()
        assertTrue(offlineClicked)
        composeRule.onNodeWithTag("photo_quality_advice_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("region_rescan_toggle_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("add_manual_product_button").performScrollTo().performClick()
        assertTrue(manualClicked)
        composeRule.onNodeWithTag("compare_mode_button").performScrollTo().performClick()
        assertTrue(compareClicked)
    }

    @Test
    fun onboardingDialog_skipTriggersFinish() {
        var onboardingFinished = false
        composeRule.setContent {
            RakLensTheme(darkTheme = false) {
                OnboardingDialog(onFinish = { onboardingFinished = true })
            }
        }
        composeRule.onNodeWithTag("onboarding_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_skip_button").performClick()
        assertTrue(onboardingFinished)
    }

    @Test
    fun privacyPolicyDialog_displaysDataSafetyDetails() {
        composeRule.setContent {
            RakLensTheme(darkTheme = false) {
                PrivacyPolicyDialog(onDismiss = {})
            }
        }
        composeRule.onNodeWithTag("privacy_policy_dialog").assertIsDisplayed()
    }
}
