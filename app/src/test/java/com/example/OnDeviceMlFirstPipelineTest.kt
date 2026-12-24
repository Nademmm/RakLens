package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ImageUtils
import com.example.data.OcrTextHint
import com.example.data.ShelfOcrHints
import com.example.data.ShelfScannerRepository
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.RakLensDatabase
import com.example.data.local.ScanTelemetryRow
import com.example.data.local.VisualProductEmbeddingRow
import com.example.data.ml.BundledMlSeedLoader
import com.example.data.ml.DetectedShelfRegion
import com.example.data.ml.GeminiNanoAvailability
import com.example.data.ml.HybridRecognitionResult
import com.example.data.ml.HybridRouteStrategy
import com.example.data.ml.MetricProjectionMatrix
import com.example.data.ml.OnDeviceHybridShelfRecognizer
import com.example.data.ml.OnDeviceShelfDetector
import com.example.data.ml.OnDeviceVisualEmbedder
import com.example.domain.IndonesianProductCatalog
import com.example.domain.NonFoodIndonesianCatalog
import com.example.domain.ShelfMathEngine
import com.example.domain.ShelfProductPostProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.example.model.AllergenOption
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.DietPreferences
import com.example.model.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductSubCategory
import com.example.model.RetailCurrency
import com.example.model.RawShelfProduct
import com.example.model.ShoppingGoal
import com.example.ui.components.HeroVerdictCard
import com.example.ui.components.MlDiagnosticsContent
import com.example.ui.theme.RakLensTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnDeviceMlFirstPipelineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: RakLensDatabase
    private lateinit var localRepo: LocalRakLensRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            RakLensDatabase::class.java
        ).allowMainThreadQueries().build()
        localRepo = LocalRakLensRepository(db.dao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun makeColoredPackageBitmap(width: Int, height: Int, bgColor: Int, stripeColor: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        val stripeTop = (height * 0.30f).toInt()
        val stripeBottom = (height * 0.65f).toInt()
        for (y in 0 until height) {
            val rowColor = if (y in stripeTop until stripeBottom) stripeColor else bgColor
            val rowStart = y * width
            for (x in 0 until width) {
                pixels[rowStart + x] = rowColor
            }
        }
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp
    }

    @Test
    fun phase0_roomTelemetryTracksOnDeviceMatchesAndUserCorrections() = runTest {
        val scanId = localRepo.recordScanTelemetry(
            totalProducts = 12,
            onDeviceMatchedCount = 9,
            llmResolvedCount = 3,
            llmCallsMade = 1,
            modelUsed = "hybrid-ml+cloud",
            detectorBoxesFound = 12,
            durationMs = 4200L
        )
        localRepo.incrementScanUserCorrection(scanId)

        val rows = localRepo.observeScanTelemetry().first()
        assertEquals(1, rows.size)
        assertEquals(12, rows.single().totalProducts)
        assertEquals(9, rows.single().onDeviceMatchedCount)
        assertEquals(1, rows.single().llmCallsMade)
        assertEquals(1, rows.single().userCorrectionsCount)
    }

    @Test
    fun phase1_embedderVectorMathAndRoundTripSerializationAreAccurate() = runTest {
        val embedder = OnDeviceVisualEmbedder(context = null)
        val bluePackA = makeColoredPackageBitmap(120, 200, Color.rgb(18, 72, 180), Color.WHITE)
        val bluePackB = makeColoredPackageBitmap(120, 200, Color.rgb(20, 75, 178), Color.WHITE)
        val redPack = makeColoredPackageBitmap(120, 200, Color.rgb(210, 30, 35), Color.YELLOW)

        val vecA = embedder.embed(bluePackA)
        val vecB = embedder.embed(bluePackB)
        val vecRed = embedder.embed(redPack)
        assertNotNull(vecA)
        assertNotNull(vecB)
        assertNotNull(vecRed)

        val simSame = OnDeviceVisualEmbedder.cosineSimilarity(vecA!!.values, vecB!!.values)
        val simDiff = OnDeviceVisualEmbedder.cosineSimilarity(vecA.values, vecRed!!.values)
        assertTrue("Identical-look packs must have high cosine similarity ($simSame)", simSame > 0.98)
        assertTrue("Different-color packs must have lower similarity ($simDiff < $simSame)", simDiff < simSame - 0.15)

        // ByteArray & Base64 round-trip
        val bytes = OnDeviceVisualEmbedder.toByteArray(vecA.values)
        val b64 = OnDeviceVisualEmbedder.toBase64(bytes)
        val restored = OnDeviceVisualEmbedder.fromByteArray(OnDeviceVisualEmbedder.fromBase64(b64))
        assertEquals(vecA.values.size, restored.size)
        assertEquals(1.0, OnDeviceVisualEmbedder.cosineSimilarity(vecA.values, restored), 0.0001)
    }

    @Test
    fun phase2_shelfDetectorNmsAndOcrClusterProposalsWorkDeterministically() {
        val overlapping = listOf(
            DetectedShelfRegion(BoundingBox(100, 100, 420, 280), score = 0.85f, source = "mlkit"),
            DetectedShelfRegion(BoundingBox(108, 106, 418, 276), score = 0.72f, source = "mlkit"),
            DetectedShelfRegion(BoundingBox(100, 320, 420, 500), score = 0.80f, source = "mlkit")
        )
        val nms = OnDeviceShelfDetector.applyNms(overlapping, iouThreshold = 0.48)
        assertEquals(2, nms.size)

        // Giant full-shelf box & tiny speck must be rejected
        assertFalse(OnDeviceShelfDetector.isReasonableProductBox(BoundingBox(0, 0, 950, 950)))
        assertFalse(OnDeviceShelfDetector.isReasonableProductBox(BoundingBox(100, 100, 120, 120)))
        assertTrue(OnDeviceShelfDetector.isReasonableProductBox(BoundingBox(120, 120, 420, 260)))

        // OCR packaging text outside all detector boxes adds a new proposal
        val ocrHints = ShelfOcrHints(
            productHints = listOf(
                OcrTextHint("Ultra Milk", BoundingBox(160, 130, 210, 250), isPriceOrPromo = false),
                OcrTextHint("Chitato", BoundingBox(600, 580, 650, 700), isPriceOrPromo = false),
                OcrTextHint("Sapi Panggang", BoundingBox(660, 585, 700, 710), isPriceOrPromo = false)
            )
        )
        val merged = OnDeviceShelfDetector.mergeWithOcrProposals(nms, ocrHints)
        assertEquals(3, merged.size)
        assertTrue(merged.any { it.source == "ocr_cluster_proposal" })
    }

    @Test
    fun phase3_twoFactorGateBlocksConflictingFlavorsAndLearnsZeroCloudMatch() = runTest {
        val embedder = OnDeviceVisualEmbedder(context = null)
        val detector = OnDeviceShelfDetector(context = null)
        val recognizer = OnDeviceHybridShelfRecognizer(embedder = embedder, detector = detector)

        // Create a shelf bitmap with 1 distinct blue pack on the left using direct pixel writes
        val shelfBmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        val shelfPixels = IntArray(400 * 400) { Color.LTGRAY }
        val packColor = Color.rgb(15, 68, 175)
        for (y in 40 until 260) {
            val rowOffset = y * 400
            for (x in 40 until 180) {
                shelfPixels[rowOffset + x] = packColor
            }
        }
        shelfBmp.setPixels(shelfPixels, 0, 400, 0, 0, 400, 400)

        val resolvedProduct = RawShelfProduct(
            id = "p1",
            brand = "Ultra Milk",
            name = "Ultra Milk Cokelat 250ml",
            priceIdr = 7200.0,
            isPriceEstimated = false,
            priceEvidence = "Rp 7.200",
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 26.0,
            proteinGPerPack = 8.0,
            caloriesKcalPerPack = 200.0,
            isNutritionEstimated = false,
            isNutritionVerified = true,
            box2d = BoundingBox(100, 100, 650, 450),
            shortInsight = "Susu UHT.",
            confidence = DetectionConfidence.HIGH,
            category = ProductCategory.FOOD_BEVERAGE
        )

        // Self-learning step saves visual embedding into Room
        val learnedCount = recognizer.learnFromResolvedShelf(shelfBmp, listOf(resolvedProduct), localRepo)
        assertEquals(1, learnedCount)
        assertEquals(1, localRepo.observeActiveEmbeddingCount().first())

        val storedRows = localRepo.getActiveEmbeddingsForModel(embedder.activeModelName)
        assertEquals(1, storedRows.size)
        val storedVec = OnDeviceVisualEmbedder.fromByteArray(storedRows.single().embeddingBytes)

        // Conflicting flavor in OCR ("Stroberi") MUST BE REJECTED even with 1.0 visual similarity!
        val conflictingOcr = ShelfOcrHints(
            productHints = listOf(
                OcrTextHint("Ultra Milk Stroberi", BoundingBox(200, 140, 280, 410), isPriceOrPromo = false)
            )
        )
        val rejected = recognizer.findVerifiedLocalMatch(
            queryVec = storedVec,
            box2d = BoundingBox(100, 100, 650, 450),
            ocrHints = conflictingOcr,
            decodedIndex = listOf(storedRows.single() to storedVec)
        )
        assertNull("Conflicting flavor token in OCR must block false visual match", rejected)

        // Matching brand/flavor in OCR + live shelf price tag below box MUST SUCCEED with 0 LLM calls!
        val confirmingOcr = ShelfOcrHints(
            priceHints = listOf(
                OcrTextHint("Rp 7.500", BoundingBox(670, 160, 720, 380), isPriceOrPromo = true)
            ),
            productHints = listOf(
                OcrTextHint("Ultra Milk Cokelat", BoundingBox(200, 140, 280, 410), isPriceOrPromo = false)
            )
        )
        val matched = recognizer.findVerifiedLocalMatch(
            queryVec = storedVec,
            box2d = BoundingBox(100, 100, 650, 450),
            ocrHints = confirmingOcr,
            decodedIndex = listOf(storedRows.single() to storedVec)
        )
        assertNotNull(matched)
        assertEquals("Ultra Milk Cokelat 250ml", matched!!.first.canonicalName)

        val livePrice = recognizer.findAlignedPriceBelowBox(
            BoundingBox(100, 100, 650, 450),
            confirmingOcr.priceHints
        )
        assertNotNull(livePrice)
        assertEquals(7500.0, livePrice!!.first, 0.01)

        // Phase 5 anti-poisoning invalidation removes the bad embedding cleanly
        localRepo.invalidateVisualEmbeddingsForProduct("Ultra Milk", "Ultra Milk Cokelat 250ml", 250.0, "ml")
        assertEquals(0, localRepo.observeActiveEmbeddingCount().first())
    }

    @Test
    fun phase0And5_mlDiagnosticsSheetRendersHonestMetricsAndInteractiveControls() {
        var shareToggled: Boolean? = null
        var syncClicked = false
        val sampleTelemetry = listOf(
            ScanTelemetryRow(
                id = "t1",
                timestampMillis = 1_700_000_000_000L,
                totalProducts = 10,
                onDeviceMatchedCount = 10,
                llmResolvedCount = 0,
                llmCallsMade = 0,
                modelUsed = "on-device-ml",
                detectorBoxesFound = 10,
                durationMs = 900L
            ),
            ScanTelemetryRow(
                id = "t2",
                timestampMillis = 1_700_000_100_000L,
                totalProducts = 8,
                onDeviceMatchedCount = 3,
                llmResolvedCount = 5,
                llmCallsMade = 1,
                modelUsed = "gemini-helium",
                detectorBoxesFound = 8,
                durationMs = 8100L
            )
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ID) {
                RakLensTheme {
                    MlDiagnosticsContent(
                        telemetryRows = sampleTelemetry,
                        visualIndexCount = 24,
                        embedderEngineLabel = "MediaPipe MobileNetV3",
                        detectorEngineLabel = "ML Kit Tiled Multi-Object + OCR",
                        geminiNanoStatus = GeminiNanoAvailability.UNAVAILABLE,
                        shareEmbeddingsOptIn = false,
                        isSignedIn = true,
                        isSyncing = false,
                        onToggleShareEmbeddings = { shareToggled = it },
                        onSyncCommunityIndex = { syncClicked = true },
                        onClearVisualIndex = {},
                        onDismiss = {},
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
            }
        }

        composeRule.onNodeWithTag("ml_diagnostics_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Mesin ML Lokal & Hemat Kuota").assertIsDisplayed()
        composeRule.onNodeWithText("13 SKU").assertIsDisplayed()
        composeRule.onNodeWithTag("per_scan_ml_llm_history_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("share_embeddings_switch").performScrollTo().performClick()
        assertEquals(true, shareToggled)
        composeRule.onNodeWithTag("sync_visual_index_button").performScrollTo().performClick()
        assertTrue(syncClicked)
    }

    @Test
    fun scan1ZeroLlmOcrCatalogMatcher_identifiesBpomProductWithoutExistingEmbeddings() = runTest {
        val embedder = OnDeviceVisualEmbedder(context = null)
        val detector = OnDeviceShelfDetector(context = null)
        val recognizer = OnDeviceHybridShelfRecognizer(embedder = embedder, detector = detector)

        val ocrHints = ShelfOcrHints(
            priceHints = listOf(
                OcrTextHint("Rp 6.900", BoundingBox(520, 120, 565, 310), isPriceOrPromo = true)
            ),
            productHints = listOf(
                OcrTextHint("Ultra Milk Full Cream", BoundingBox(150, 110, 230, 340), isPriceOrPromo = false),
                OcrTextHint("250ml", BoundingBox(260, 140, 310, 280), isPriceOrPromo = false)
            )
        )

        val matched = recognizer.tryMatchBoxViaOcrCatalog(
            box2d = BoundingBox(100, 100, 500, 360),
            index = 0,
            ocrHints = ocrHints,
            cloudProfiles = emptyList()
        )
        assertNotNull("Scan #1 OCR-to-BPOM matcher must identify crisp Ultra Milk 250ml with 0 LLM calls", matched)
        assertEquals(6900.0, matched!!.priceIdr, 0.01)
        assertFalse(matched.isPriceEstimated)
        assertTrue(matched.isNutritionVerified)
        assertEquals(12.0, matched.sugarGPerPack, 0.1)
    }

    @Test
    fun collageBatch_2xZoomRescueCrop_andLiveOcrPriceUpgradeWorkAccurately() {
        val repo = ShelfScannerRepository()

        // 1. Collage stitches 3 unknown boxes into 1 numbered batch with 3 slot bounds
        val shelfBmp = makeColoredPackageBitmap(600, 600, Color.WHITE, Color.BLUE)
        val regions = listOf(
            BoundingBox(100, 100, 350, 280),
            BoundingBox(100, 320, 350, 520),
            BoundingBox(500, 120, 820, 360)
        )
        val collage = ImageUtils.buildUnknownCropsCollage(shelfBmp, regions)
        assertEquals(3, collage.slotOriginalBoxes.size)
        assertEquals(3, collage.slotCollageBounds.size)
        assertTrue(collage.bitmap.width > 400 && collage.bitmap.height > 400)

        // 2. 2x optical-zoom focused rescue crop triggers on concentrated bottom row, returns null on full spread
        val bottomOnlyHints = listOf(
            OcrTextHint("Chitato", BoundingBox(720, 120, 800, 280), isPriceOrPromo = false),
            OcrTextHint("Taro", BoundingBox(730, 320, 810, 480), isPriceOrPromo = false)
        )
        val focusedCrop = repo.computeFocusedRescueCrop(bottomOnlyHints, emptyList())
        assertNotNull("Bottom-row gap must trigger 2x-zoom focused crop", focusedCrop)
        assertTrue(focusedCrop!!.safeYmin >= 500)

        val fullSpreadHints = listOf(
            OcrTextHint("TopLeft", BoundingBox(40, 40, 140, 180), isPriceOrPromo = false),
            OcrTextHint("BottomRight", BoundingBox(850, 820, 960, 960), isPriceOrPromo = false)
        )
        assertNull("Full-frame spread must fall back to full-frame sweep", repo.computeFocusedRescueCrop(fullSpreadHints, emptyList()))

        // 3. 1920px live OCR upgrades estimated Gemini price to verified shelf price
        val estItem = RawShelfProduct(
            id = "g1",
            brand = "Oreo",
            name = "Oreo Original 133g",
            priceIdr = 10000.0,
            isPriceEstimated = true,
            netContentValue = 133.0,
            netContentUnit = NetUnit.G,
            promoLabelSeen = null,
            sugarGPerPack = 50.0,
            proteinGPerPack = 6.0,
            caloriesKcalPerPack = 640.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(200, 100, 500, 320),
            shortInsight = "Biskuit."
        )
        val ocrPrices = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Rp 8.900", BoundingBox(525, 130, 565, 290), isPriceOrPromo = true))
        )
        val upgraded = repo.reconcilePricesWithLocalOcr(listOf(estItem), ocrPrices).single()
        assertFalse(upgraded.isPriceEstimated)
        assertEquals(8900.0, upgraded.priceIdr, 0.01)
        assertEquals("Rp 8.900", upgraded.priceEvidence)
    }

    @Test
    fun heroVerdictCard_displaysZeroQuotaMlBadgeHonestly() {
        val sample = RawShelfProduct(
            id = "ml_1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            priceIdr = 6900.0,
            isPriceEstimated = false,
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 12.0,
            proteinGPerPack = 8.0,
            caloriesKcalPerPack = 150.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 500, 300),
            shortInsight = "Susu UHT."
        )
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(sample),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Dikenali lokal.",
            onDeviceMatchedCount = 1,
            llmCallsMade = 0,
            modelUsed = "on-device-ml"
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ID) {
                RakLensTheme {
                    HeroVerdictCard(analysis = analysis)
                }
            }
        }
        composeRule.onNodeWithTag("hero_ml_efficiency_badge").assertIsDisplayed()
        composeRule.onNodeWithText("ML Lokal • 0 Kuota").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_ml_vs_llm_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_fact_reasons").assertIsDisplayed()
    }

    @Test
    fun bundledMlSeedLoader_parsesOfflineCatalogAndVisualFingerprintsCleanly() {
        val sampleCatalogJson = """
            [
              {
                "barcode": "8998009010224",
                "brand": "Ultra Milk",
                "canonicalName": "Ultra Milk Full Cream",
                "unit": "ml",
                "requiredTokens": ["ultra", "milk", "full", "cream"],
                "sugarPer100": 4.8,
                "proteinPer100": 3.2,
                "caloriesPer100": 60.0
              }
            ]
        """.trimIndent()
        val profiles = BundledMlSeedLoader.parseCatalogProfilesJson(sampleCatalogJson)
        assertEquals(1, profiles.size)
        assertEquals("8998009010224", profiles.single().barcode)

        val dummyVec = FloatArray(32) { i -> if (i == 0) 1f else 0f }
        val b64 = OnDeviceVisualEmbedder.toBase64(OnDeviceVisualEmbedder.toByteArray(dummyVec))
        val sampleEmbJson = """
            [
              {
                "id": "seed_8998009010224",
                "productKey": "ultra_milk_full_cream_250_ml",
                "brand": "Ultra Milk",
                "canonicalName": "Ultra Milk Full Cream 250ml",
                "netContentValue": 250,
                "netContentUnit": "ml",
                "category": "FOOD_BEVERAGE",
                "sugarGPerPack": 12.0,
                "proteinGPerPack": 8.0,
                "caloriesKcalPerPack": 150.0,
                "isNutritionVerified": true,
                "embeddingModel": "mobilenet_v3_small",
                "embeddingBase64": "$b64",
                "sampleCount": 3
              }
            ]
        """.trimIndent()
        val rows = BundledMlSeedLoader.parseVisualSeedEmbeddingsJson(sampleEmbJson)
        assertEquals(1, rows.size)
        assertEquals("mobilenet_v3_small", rows.single().embeddingModel)
        assertEquals(32, OnDeviceVisualEmbedder.fromByteArray(rows.single().embeddingBytes).size)
    }

    @Test
    fun adaptiveThinking_crossVerification_andFuzzyBpomOcrWorkAccurately() {
        val repo = ShelfScannerRepository()

        // Step 1.1: Adaptive thinking escalates on dense shelves (>=14 boxes or >=18 OCR hints)
        assertFalse(repo.shouldUseDeepThinking(detectorBoxCount = 6, ocrProductHintCount = 8))
        assertTrue(repo.shouldUseDeepThinking(detectorBoxCount = 14, ocrProductHintCount = 8))
        assertTrue(repo.shouldUseDeepThinking(detectorBoxCount = 5, ocrProductHintCount = 19))

        // Step 1.3: Cross-verification flags severe LLM vs OCR price & size contradictions
        val llmHallucinated = RawShelfProduct(
            id = "h1",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 1000ml",
            priceIdr = 21000.0,
            isPriceEstimated = false,
            netContentValue = 1000.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 48.0,
            proteinGPerPack = 32.0,
            caloriesKcalPerPack = 600.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 480, 320),
            shortInsight = "Susu UHT.",
            confidence = DetectionConfidence.HIGH
        )
        val contradictingOcr = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Rp 6.900", BoundingBox(505, 130, 550, 290), isPriceOrPromo = true)),
            productHints = listOf(OcrTextHint("Ultra Milk 250ml", BoundingBox(200, 140, 260, 290), isPriceOrPromo = false))
        )
        val crossChecked = repo.crossVerifyProductsWithLocalOcr(listOf(llmHallucinated), contradictingOcr).single()
        assertEquals(DetectionConfidence.LOW, crossChecked.confidence)
        assertTrue(crossChecked.isPriceEstimated)

        // Step 2.1: Fuzzy OCR homoglyph + edit-distance <=1 matches BPOM while forbiddenTokens STILL guard flavors!
        val typoMilk = IndonesianProductCatalog.findMatch(
            brand = "U1tra",
            name = "U1tra Mi1k Full Crean 250ml",
            unit = NetUnit.ML
        )
        assertNotNull("OCR typo 'U1tra Mi1k Full Crean' must still match Ultra Milk Full Cream", typoMilk)
        assertEquals("Ultra Milk Full Cream", typoMilk!!.canonicalName)

        val typoStrawberry = IndonesianProductCatalog.findMatch(
            brand = "U1tra",
            name = "U1tra Mi1k Strobery 250ml",
            unit = NetUnit.ML
        )
        assertNotNull("OCR typo 'Strobery' must match Ultra Milk Stroberi, NOT Full Cream", typoStrawberry)
        assertEquals("Ultra Milk Stroberi", typoStrawberry!!.canonicalName)
    }

    @Test
    fun promoBundleMath_allergenAwareRanking_andLowSugarSubstituteWorkDeterministically() {
        val highSugarPromoDrink = RawShelfProduct(
            id = "d1",
            brand = "Teh Manis",
            name = "Teh Manis Ekstra 350ml",
            priceIdr = 7000.0,
            isPriceEstimated = false,
            netContentValue = 350.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = "Tambah Rp 1.000 Dapat 2",
            sugarGPerPack = 34.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 140.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 480, 260),
            shortInsight = "Minuman teh."
        )
        val milkDrink = RawShelfProduct(
            id = "d2",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            priceIdr = 5500.0,
            isPriceEstimated = false,
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 12.0,
            proteinGPerPack = 8.0,
            caloriesKcalPerPack = 150.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 300, 480, 460),
            shortInsight = "Susu UHT."
        )
        val lowSugarTea = RawShelfProduct(
            id = "d3",
            brand = "Teh Tawar",
            name = "Teh Melati Tawar 350ml",
            priceIdr = 5800.0,
            isPriceEstimated = false,
            netContentValue = 350.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 500, 480, 660),
            shortInsight = "Tanpa gula."
        )

        // Step 3.1: "Tambah Rp 1.000 Dapat 2" on Rp 7.000 -> Rp 4.000/pcs -> NOT a fake promo!
        val bundle = ShelfMathEngine.analyzePromoBundle(highSugarPromoDrink)
        assertNotNull(bundle)
        assertEquals(4000.0, bundle!!.effectivePackPriceIdr, 0.01)
        assertEquals(2, bundle.requiredQuantity)

        // Step 3.2: User avoids MILK allergen -> PILIHAN_CERDAS must NOT pick Ultra Milk as #1!
        val dairyFreePrefs = DietPreferences(
            dailySugarLimitG = 25,
            avoidedAllergens = setOf(AllergenOption.MILK)
        )
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(highSugarPromoDrink, milkDrink, lowSugarTea),
            goal = ShoppingGoal.PILIHAN_CERDAS,
            aiShelfSummary = "Ringkasan rak.",
            dietPreferences = dairyFreePrefs
        )
        assertEquals("d3", analysis.winner!!.product.id)
        val evaluatedPromo = analysis.rankedProducts.first { it.product.id == "d1" }
        assertFalse("Genuine Tambah Rp 1.000 Dapat 2 bundle must not be flagged as fake promo", evaluatedPromo.isFakePromo)

        // Step 3.3: Viewing high-sugar d1 suggests low-sugar d3 on the same shelf (avoiding MILK d2!)
        val sub = ShelfMathEngine.findHealthierSubstitute(evaluatedPromo, analysis, dairyFreePrefs)
        assertNotNull(sub)
        assertEquals("d3", sub!!.substitute.product.id)
        assertEquals(100, sub.sugarSavedPercent)

        // Step 3.4: Deterministic fact-based #1 reasons
        val facts = ShelfMathEngine.buildWinnerFactReasons(analysis, dairyFreePrefs)
        assertTrue(facts.any { it.contains("Bebas dari alergen") })
    }

    @Test
    fun int8Quantization_lowesMarginCalibration_nonFoodOcr_andOfflineMlFallbackWork() = runTest {
        // 1. Symmetric Int8 quantization preserves cosine similarity > 0.998 at 4x smaller payload
        val rawVec = OnDeviceVisualEmbedder.l2Normalize(
            FloatArray(1024) { i -> ((i * 37 % 101) - 50).toFloat() / 50f }
        )
        val floatBytes = OnDeviceVisualEmbedder.toByteArray(rawVec)
        val int8Bytes = OnDeviceVisualEmbedder.toInt8ByteArray(rawVec)
        assertTrue("Int8 payload (${int8Bytes.size}) must be ~4x smaller than Float32 (${floatBytes.size})", int8Bytes.size * 3 < floatBytes.size)
        val decodedInt8 = OnDeviceVisualEmbedder.fromByteArray(int8Bytes)
        assertEquals(1024, decodedInt8.size)
        val int8Cos = OnDeviceVisualEmbedder.cosineSimilarity(rawVec, decodedInt8)
        assertTrue("Int8 cosine accuracy must exceed 0.998 (got $int8Cos)", int8Cos > 0.998)

        // 2. BundledMlSeedLoader parses v2 Int8 seed JSON accurately
        val rawPayloadNoHeader = int8Bytes.copyOfRange(4, int8Bytes.size)
        val int8B64 = OnDeviceVisualEmbedder.toBase64(rawPayloadNoHeader)
        val seedInt8Json = """
            [
              {
                "id": "seed_int8_1",
                "productKey": "indomie_goreng_85_g",
                "brand": "Indomie",
                "canonicalName": "Indomie Mi Goreng Original 85g",
                "netContentValue": 85,
                "netContentUnit": "g",
                "category": "FOOD_BEVERAGE",
                "sugarGPerPack": 8.0,
                "proteinGPerPack": 8.0,
                "caloriesKcalPerPack": 380.0,
                "isNutritionVerified": true,
                "embeddingModel": "mobilenet_v3_small",
                "vectorFormat": "int8",
                "embeddingBase64": "$int8B64",
                "sampleCount": 5
              }
            ]
        """.trimIndent()
        val parsedSeeds = BundledMlSeedLoader.parseVisualSeedEmbeddingsJson(seedInt8Json)
        assertEquals(1, parsedSeeds.size)
        val decodedFromSeed = OnDeviceVisualEmbedder.fromByteArray(parsedSeeds.single().embeddingBytes)
        assertEquals(1024, decodedFromSeed.size)
        assertTrue(OnDeviceVisualEmbedder.cosineSimilarity(rawVec, decodedFromSeed) > 0.998)

        // 3. NonFoodIndonesianCatalog fuzzy OCR matcher recognizes toiletries/detergents with typos
        assertEquals("Pantene", NonFoodIndonesianCatalog.findMatch("Pantene Anti Dandruff 160ml")?.brand)
        assertEquals("Rinso", NonFoodIndonesianCatalog.findMatch("Rins0 Molto Deterjen 700g")?.brand)
        assertEquals("Pepsodent", NonFoodIndonesianCatalog.findMatch("Peps0dent Pencegah Gigi Berlubang 190g")?.brand)

        val embedder = OnDeviceVisualEmbedder(context = null)
        val detector = OnDeviceShelfDetector(context = null)
        val recognizer = OnDeviceHybridShelfRecognizer(embedder = embedder, detector = detector)

        val nonFoodOcr = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Rp 24.900", BoundingBox(520, 120, 560, 310), isPriceOrPromo = true)),
            productHints = listOf(OcrTextHint("Pantene Shampoo 160ml", BoundingBox(150, 120, 260, 320), isPriceOrPromo = false))
        )
        val matchedNonFood = recognizer.tryMatchBoxViaOcrCatalog(
            box2d = BoundingBox(100, 100, 500, 360),
            index = 0,
            ocrHints = nonFoodOcr,
            cloudProfiles = emptyList()
        )
        assertNotNull("Non-food OCR matcher must resolve Pantene 160ml with 0 LLM calls", matchedNonFood)
        assertEquals(ProductCategory.NON_FOOD, matchedNonFood!!.category)
        assertEquals(0.0, matchedNonFood.sugarGPerPack, 0.001)
        assertEquals(24900.0, matchedNonFood.priceIdr, 0.01)

        // 4. Calibrated Lowe's Margin + Multi-Modal Fusion accepts realistic 0.75 dim-shelf match
        //    while STILL blocking size mismatch (1000ml vs 250ml) and flavor conflicts!
        val basisA = FloatArray(64) { i -> if (i == 0) 1f else 0f }
        val basisB = FloatArray(64) { i -> if (i == 1) 1f else 0f }
        // Construct a query vector with ~0.75 cosine similarity to basisA and 0.0 to basisB
        val dimQuery = OnDeviceVisualEmbedder.l2Normalize(
            FloatArray(64) { i -> when (i) { 0 -> 0.75f; 2 -> 0.66f; else -> 0f } }
        )
        val rowA = VisualProductEmbeddingRow(
            id = "e1",
            productKey = "ultra_milk_cokelat_250_ml",
            brand = "Ultra Milk",
            canonicalName = "Ultra Milk Cokelat 250ml",
            netContentValue = 250.0,
            netContentUnit = "ml",
            category = "FOOD_BEVERAGE",
            sugarGPerPack = 26.0,
            proteinGPerPack = 8.0,
            caloriesKcalPerPack = 200.0,
            isNutritionVerified = true,
            nutritionSource = "BPOM_CATALOG",
            embeddingModel = embedder.activeModelName,
            embeddingBytes = OnDeviceVisualEmbedder.toInt8ByteArray(basisA),
            sampleCount = 5,
            lastPriceIdr = 7200.0,
            updatedAtMillis = 1000L
        )
        val rowB = rowA.copy(
            id = "e2",
            productKey = "ultra_milk_stroberi_250_ml",
            canonicalName = "Ultra Milk Stroberi 250ml",
            embeddingBytes = OnDeviceVisualEmbedder.toInt8ByteArray(basisB)
        )
        val index = listOf(rowA to basisA, rowB to basisB)

        val dimOcrConfirm = ShelfOcrHints(
            productHints = listOf(OcrTextHint("Ultra Milk Cokelat 250ml", BoundingBox(180, 130, 260, 320), isPriceOrPromo = false))
        )
        val calibratedMatch = recognizer.findVerifiedLocalMatch(
            queryVec = dimQuery,
            box2d = BoundingBox(100, 100, 500, 360),
            ocrHints = dimOcrConfirm,
            decodedIndex = index
        )
        assertNotNull("Benchmark-calibrated fusion must accept 0.75 dim-shelf match with OCR confirmation", calibratedMatch)
        assertEquals("Ultra Milk Cokelat 250ml", calibratedMatch!!.first.canonicalName)

        // Net-size safety gate: 1000ml OCR inside a 250ml embedding box must be rejected!
        val sizeConflictOcr = ShelfOcrHints(
            productHints = listOf(OcrTextHint("Ultra Milk Cokelat 1000ml", BoundingBox(180, 130, 260, 320), isPriceOrPromo = false))
        )
        val blockedBySize = recognizer.findVerifiedLocalMatch(
            queryVec = dimQuery,
            box2d = BoundingBox(100, 100, 500, 360),
            ocrHints = sizeConflictOcr,
            decodedIndex = index
        )
        assertNull("Severe pack-size mismatch (1000ml vs 250ml) must block false visual match", blockedBySize)

        // 5. Zero-Crash Offline / 503 Overloaded ML Fallback recovers shelf results cleanly
        val repoWithMl = ShelfScannerRepository(
            hybridRecognizer = recognizer,
            localRepository = localRepo
        )
        val fallbackBmp = makeColoredPackageBitmap(400, 400, Color.WHITE, Color.BLUE)
        val offlineOcr = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Rp 6.900", BoundingBox(520, 120, 565, 310), isPriceOrPromo = true)),
            productHints = listOf(
                OcrTextHint("Ultra Milk Full Cream 250ml", BoundingBox(150, 110, 240, 340), isPriceOrPromo = false)
            )
        )
        val fallbackResp = repoWithMl.tryBuildOfflineMlFallbackResponse(
            bitmap = fallbackBmp,
            ocrHints = offlineOcr,
            cloudProfiles = emptyList(),
            hybridPass = null,
            cloudError = IllegalStateException("503 Gemini Developer API is overloaded")
        )
        assertNotNull("Offline ML fallback must recover usable results when Cloud LLM hits 503", fallbackResp)
        assertEquals("on-device-ml-offline", fallbackResp!!.modelUsed)
        assertEquals(0, fallbackResp.llmCallsMade)
        assertTrue(fallbackResp.products.isNotEmpty())
        assertEquals(6900.0, fallbackResp.products.first().priceIdr, 0.01)
    }

    @Test
    fun symbioticMlLlmRouter_pricePromoAuditor_autoHealingTeacher_and6SlotCollageWork() = runTest {
        val embedder = OnDeviceVisualEmbedder(context = null)
        val detector = OnDeviceShelfDetector(context = null)
        val recognizer = OnDeviceHybridShelfRecognizer(embedder = embedder, detector = detector)
        val repo = ShelfScannerRepository(hybridRecognizer = recognizer, localRepository = localRepo)

        val verifiedMlProduct = RawShelfProduct(
            id = "ml_1_ultra",
            brand = "Ultra Milk",
            name = "Ultra Milk Full Cream 250ml",
            priceIdr = 6900.0,
            isPriceEstimated = false,
            priceEvidence = "Rp 6.900",
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 12.0,
            proteinGPerPack = 8.0,
            caloriesKcalPerPack = 150.0,
            isNutritionEstimated = false,
            isNutritionVerified = true,
            box2d = BoundingBox(100, 100, 480, 320),
            shortInsight = "ML lokal.",
            confidence = DetectionConfidence.HIGH,
            category = ProductCategory.FOOD_BEVERAGE
        )
        val fullMlPass = HybridRecognitionResult(
            detectorBoxes = listOf(DetectedShelfRegion(verifiedMlProduct.box2d, 0.9f, "mlkit")),
            onDeviceProducts = listOf(verifiedMlProduct),
            unknownRegions = emptyList(),
            nanoResolvedCount = 0,
            detectorEngineName = "mlkit",
            embedderModelName = embedder.activeModelName
        )

        // 1. Clean shelf (verified prices, verified BPOM, no complex promos) -> PURE_ON_DEVICE_ML (0 LLM calls)
        val cleanOcr = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Rp 6.900", BoundingBox(500, 120, 540, 300), isPriceOrPromo = true))
        )
        val pureRoute = OnDeviceHybridShelfRecognizer.decideHybridRoute(fullMlPass, cleanOcr)
        assertEquals(HybridRouteStrategy.PURE_ON_DEVICE_ML, pureRoute.strategy)

        // 2. Same 100%-ML shelf BUT complex Member / Beli 2 promo banner -> ML_PRIMARY_LLM_AUDIT (1 light audit call!)
        val promoOcr = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Khusus Member Rp 5.900 / Normal Rp 6.900", BoundingBox(500, 120, 540, 310), isPriceOrPromo = true))
        )
        val auditRoute = OnDeviceHybridShelfRecognizer.decideHybridRoute(fullMlPass, promoOcr)
        assertEquals(HybridRouteStrategy.ML_PRIMARY_LLM_AUDIT, auditRoute.strategy)
        assertTrue(auditRoute.hasComplexPromoSignal)

        // 3. Partial ML (2 known + 5 unknown) -> HYBRID_COLLAGE_BATCH (supports up to 6 slots in 1 call!)
        val partialPass = HybridRecognitionResult(
            detectorBoxes = List(7) { i -> DetectedShelfRegion(BoundingBox(100, i * 120, 400, i * 120 + 100), 0.8f, "mlkit") },
            onDeviceProducts = listOf(verifiedMlProduct, verifiedMlProduct.copy(id = "ml_2_milo", name = "Milo Active Go 180ml")),
            unknownRegions = List(5) { i -> DetectedShelfRegion(BoundingBox(100, 200 + i * 120, 400, 290 + i * 120), 0.8f, "mlkit") },
            nanoResolvedCount = 0,
            detectorEngineName = "mlkit",
            embedderModelName = embedder.activeModelName
        )
        val collageRoute = OnDeviceHybridShelfRecognizer.decideHybridRoute(partialPass, cleanOcr)
        assertEquals(HybridRouteStrategy.HYBRID_COLLAGE_BATCH, collageRoute.strategy)

        val shelfBmp = makeColoredPackageBitmap(600, 600, Color.WHITE, Color.BLUE)
        val collage6 = ImageUtils.buildUnknownCropsCollage(
            shelfBmp,
            List(6) { i -> BoundingBox(100, 40 + i * 140, 400, 160 + i * 140) }
        )
        assertEquals(6, collage6.slotOriginalBoxes.size)
        assertEquals(6, collage6.slotCollageBounds.size)

        // 4. LLM Price/Promo Auditor JSON patches promo price, catches ML seasonal/variant error, and adds missed SKU
        val auditJson = """
            {
              "audited_items": [
                {
                  "id": "ml_1_ultra",
                  "price_idr": 5900,
                  "price_evidence": "Member Rp 5.900",
                  "is_price_estimated": false,
                  "promo_label_seen": "Khusus Member Rp 5.900",
                  "is_ml_wrong": true,
                  "corrected_brand": "Ultra Milk",
                  "corrected_name": "Ultra Milk Low Fat 250ml",
                  "corrected_net_value": 250,
                  "corrected_net_unit": "ml"
                }
              ],
              "missed_products": [
                {
                  "id": "m1",
                  "brand": "Oreo",
                  "name": "Oreo Original 133g",
                  "product_category": "food_beverage",
                  "price_idr": 8900,
                  "price_evidence": "Rp 8.900",
                  "is_price_estimated": false,
                  "net_content_value": 133,
                  "net_content_unit": "g",
                  "sugar_g_per_pack": 50,
                  "protein_g_per_pack": 6,
                  "calories_kcal_per_pack": 640,
                  "box_2d": [500, 500, 820, 740]
                }
              ],
              "shelf_summary": "Promo member Ultra Milk Low Fat paling hemat."
            }
        """.trimIndent()
        val auditOutcome = repo.applyMlAuditJsonToProducts(listOf(verifiedMlProduct), auditJson, emptyList(), "gemini-helium")
        assertEquals(2, auditOutcome.products.size)
        assertEquals(1, auditOutcome.correctedCount)
        assertEquals(1, auditOutcome.correctedOldItems.size)
        val auditedUltra = auditOutcome.products.first { it.name.contains("Low Fat", ignoreCase = true) }
        assertEquals(5900.0, auditedUltra.priceIdr, 0.01)
        assertEquals("Khusus Member Rp 5.900", auditedUltra.promoLabelSeen)

        // 5. LLM-as-Teacher Auto-Healing invalidates old wrong ML embedding & trains corrected SKU + multi-facing views
        recognizer.learnFromResolvedShelf(shelfBmp, listOf(verifiedMlProduct), localRepo)
        assertEquals(1, localRepo.observeActiveEmbeddingCount().first())

        val correctedAtSameBox = verifiedMlProduct.copy(
            id = "cloud_1",
            name = "Ultra Milk Low Fat 250ml"
        )
        val extraFacingSameSku = correctedAtSameBox.copy(
            id = "cloud_1_facing2",
            box2d = BoundingBox(100, 360, 480, 580)
        )
        recognizer.healAndLearnFromCloudTeacher(
            bitmap = shelfBmp,
            mlBeforeProducts = listOf(verifiedMlProduct),
            cloudTeacherProducts = listOf(correctedAtSameBox),
            localRepository = localRepo,
            rawPreDedupProducts = listOf(correctedAtSameBox, extraFacingSameSku)
        )
        val activeAfterHeal = localRepo.getActiveEmbeddingsForModel(embedder.activeModelName)
        assertTrue("Old misidentified 'Full Cream' embedding must be auto-healed/invalidated", activeAfterHeal.none { it.canonicalName.contains("Full Cream") })
        assertTrue("Corrected 'Low Fat' embedding must now be active in Room", activeAfterHeal.any { it.canonicalName.contains("Low Fat") })

        // 6. Verified Nutrition Label sync updates Room embedding directly for future 0-LLM scans
        val labelVerified = correctedAtSameBox.copy(
            sugarGPerPack = 9.5,
            proteinGPerPack = 9.0,
            caloriesKcalPerPack = 125.0,
            isNutritionVerified = true,
            nutritionSource = com.example.model.NutritionSource.SCANNED_LABEL
        )
        val syncedRows = recognizer.updateVerifiedNutritionInVisualIndex(labelVerified, localRepo)
        assertTrue(syncedRows >= 1)
        val refreshed = localRepo.getActiveEmbeddingsForModel(embedder.activeModelName).first { it.canonicalName.contains("Low Fat") }
        assertEquals(9.5, refreshed.sugarGPerPack, 0.01)
        assertEquals("SCANNED_LABEL", refreshed.nutritionSource)
    }

    @Test
    fun highRecallAndAccuracyFixes_variantSeparation_priceTagProposals_promoMasking_andZeroDropAutoFix() {
        val repo = ShelfScannerRepository()

        // 1. Distinct flavors in ShelfProductPostProcessor MUST NEVER merge (regression for grouped sets bug)
        val rendang = RawShelfProduct(
            id = "i1", brand = "Indomie", name = "Indomie Rendang 85g",
            priceIdr = 3500.0, isPriceEstimated = false, netContentValue = 85.0, netContentUnit = NetUnit.G,
            promoLabelSeen = null, sugarGPerPack = 6.0, proteinGPerPack = 8.0, caloriesKcalPerPack = 420.0,
            isNutritionEstimated = false, box2d = BoundingBox(100, 100, 400, 300), shortInsight = "Mi instan."
        )
        val soto = rendang.copy(id = "i2", name = "Indomie Soto 85g", box2d = BoundingBox(100, 180, 400, 380))
        val almond = rendang.copy(id = "sq1", brand = "SilverQueen", name = "SilverQueen Almond 62g", netContentValue = 62.0, box2d = BoundingBox(500, 100, 750, 260))
        val cashew = almond.copy(id = "sq2", name = "SilverQueen Cashew 62g", box2d = BoundingBox(500, 160, 750, 320))
        val processed = com.example.domain.ShelfProductPostProcessor.process(listOf(rendang, soto, almond, cashew))
        assertEquals("Distinct flavors (Rendang vs Soto, Almond vs Cashew) must all survive", 4, processed.products.size)

        // 2. Promo banner ("Hemat 15%!") closer to box must NOT mask real "Rp 6.900" tag below it
        val productBox = BoundingBox(100, 100, 450, 320)
        val priceHintsWithPromo = listOf(
            OcrTextHint("Hemat 15%!", BoundingBox(460, 120, 495, 290), isPriceOrPromo = true),
            OcrTextHint("Rp 6.900", BoundingBox(505, 130, 545, 295), isPriceOrPromo = true)
        )
        val alignedPrice = OnDeviceHybridShelfRecognizer.findAlignedPriceBelowBox(productBox, priceHintsWithPromo)
        assertNotNull("Promo text without IDR digits must not shadow real Rp tag", alignedPrice)
        assertEquals(6900.0, alignedPrice!!.first, 0.01)
        assertEquals("Hemat 15%!", OnDeviceHybridShelfRecognizer.findNearbyPromoBanner(productBox, priceHintsWithPromo))

        // 3. Uncovered Rp price tag creates price_tag_proposal AND blocks premature PURE_ON_DEVICE_ML shortcut
        val ocrWithUncoveredTag = ShelfOcrHints(
            priceHints = listOf(
                OcrTextHint("Rp 6.900", BoundingBox(480, 120, 520, 290), isPriceOrPromo = true),
                OcrTextHint("Rp 9.500", BoundingBox(480, 620, 520, 780), isPriceOrPromo = true)
            )
        )
        val existingBoxOnlyLeft = listOf(DetectedShelfRegion(BoundingBox(120, 100, 460, 310), 0.85f, "mlkit"))
        val withTagProposals = OnDeviceShelfDetector.mergeWithOcrProposals(existingBoxOnlyLeft, ocrWithUncoveredTag)
        assertTrue("Uncovered Rp 9.500 tag must generate a price_tag_proposal box above it", withTagProposals.any { it.source == "price_tag_proposal" })

        val mlPassMissingRight = HybridRecognitionResult(
            detectorBoxes = existingBoxOnlyLeft,
            onDeviceProducts = listOf(
                RawShelfProduct(
                    id = "ml_1", brand = "Ultra Milk", name = "Ultra Milk Full Cream 250ml",
                    priceIdr = 6900.0, isPriceEstimated = false, priceEvidence = "Rp 6.900",
                    netContentValue = 250.0, netContentUnit = NetUnit.ML, promoLabelSeen = null,
                    sugarGPerPack = 12.0, proteinGPerPack = 8.0, caloriesKcalPerPack = 150.0,
                    isNutritionEstimated = false, isNutritionVerified = true,
                    box2d = BoundingBox(120, 100, 460, 310), shortInsight = "ML."
                )
            ),
            unknownRegions = emptyList(),
            nanoResolvedCount = 0,
            detectorEngineName = "mlkit",
            embedderModelName = "mobilenet_v3_small"
        )
        val guardedRoute = OnDeviceHybridShelfRecognizer.decideHybridRoute(mlPassMissingRight, ocrWithUncoveredTag)
        assertEquals("Uncovered shelf price tag must prevent PURE_ON_DEVICE_ML shortcut", HybridRouteStrategy.ML_PRIMARY_LLM_AUDIT, guardedRoute.strategy)

        // 4. Uncovered price tag triggers rescue sweep
        val uncoveredTags = repo.findUncoveredPriceTagHints(ocrWithUncoveredTag, mlPassMissingRight.onDeviceProducts)
        assertEquals(1, uncoveredTags.size)
        assertTrue(uncoveredTags.single().text.contains("9.500"))

        // 5. 10x zero-drop price typo + pack-size mismatch auto-correction with BPOM recalibration
        val tenXAndSizeBug = RawShelfProduct(
            id = "err1", brand = "Ultra Milk", name = "Ultra Milk Full Cream 1000ml",
            priceIdr = 690.0, isPriceEstimated = false, priceEvidence = "Rp 690",
            netContentValue = 1000.0, netContentUnit = NetUnit.ML, promoLabelSeen = null,
            sugarGPerPack = 48.0, proteinGPerPack = 32.0, caloriesKcalPerPack = 600.0,
            isNutritionEstimated = false, box2d = BoundingBox(120, 100, 460, 310), shortInsight = "Susu."
        )
        val sharpOcr = ShelfOcrHints(
            priceHints = listOf(OcrTextHint("Rp 6.900", BoundingBox(480, 120, 520, 290), isPriceOrPromo = true)),
            productHints = listOf(OcrTextHint("Ultra Milk 250ml", BoundingBox(200, 130, 260, 290), isPriceOrPromo = false))
        )
        val autoFixed = repo.crossVerifyProductsWithLocalOcr(listOf(tenXAndSizeBug), sharpOcr).single()
        assertEquals("10x zero-drop Rp 690 must auto-snap to Rp 6.900", 6900.0, autoFixed.priceIdr, 0.01)
        assertFalse(autoFixed.isPriceEstimated)
        assertEquals("1000ml hallucination must auto-align to crisp OCR 250ml", 250.0, autoFixed.netContentValue, 0.01)
        assertEquals("Recalibrated BPOM sugar for 250ml Ultra Milk Full Cream must be 12g", 12.0, autoFixed.sugarGPerPack, 0.2)
    }

    @Test
    fun pureVisualHighMarginGate_matchesDespiteGenericOcrNoise_andStillBlocksConflictingFlavor() {
        val embedder = OnDeviceVisualEmbedder(context = null)
        val detector = OnDeviceShelfDetector(context = null)
        val recognizer = OnDeviceHybridShelfRecognizer(embedder = embedder, detector = detector)

        val vecTarget = FloatArray(16) { if (it == 0) 1f else 0f }
        val vecOther = FloatArray(16) { if (it == 1) 1f else 0f }
        // Query has cosine ~0.85 with target and ~0.52 with other (margin ~0.33)
        val queryVec = FloatArray(16) {
            when (it) {
                0 -> 0.85f
                1 -> 0.52f
                else -> 0f
            }
        }
        val rowTarget = VisualProductEmbeddingRow(
            id = "seed_1", productKey = "pocari_sweat_500_ml", brand = "Pocari Sweat",
            canonicalName = "Pocari Sweat 500ml", netContentValue = 500.0, netContentUnit = "ml",
            category = "FOOD_BEVERAGE", sugarGPerPack = 30.0, proteinGPerPack = 0.0,
            caloriesKcalPerPack = 120.0, isNutritionVerified = true, nutritionSource = "OPEN_FOOD_FACTS",
            embeddingModel = OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_SMALL,
            embeddingBytes = ByteArray(64), updatedAtMillis = 1L
        )
        val rowOther = VisualProductEmbeddingRow(
            id = "seed_2", productKey = "teh_pucuk_350_ml", brand = "Teh Pucuk",
            canonicalName = "Teh Pucuk Harum 350ml", netContentValue = 350.0, netContentUnit = "ml",
            category = "FOOD_BEVERAGE", sugarGPerPack = 24.0, proteinGPerPack = 0.0,
            caloriesKcalPerPack = 100.0, isNutritionVerified = true, nutritionSource = "OPEN_FOOD_FACTS",
            embeddingModel = OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_SMALL,
            embeddingBytes = ByteArray(64), updatedAtMillis = 1L
        )
        val index = listOf(rowTarget to vecTarget, rowOther to vecOther)
        val box = BoundingBox(100, 100, 500, 350)

        // Generic packaging noise ("netto halal baru") must NOT block high-margin pure visual match!
        val noisyOcr = ShelfOcrHints(
            productHints = listOf(OcrTextHint("NETTO HALAL BARU", BoundingBox(180, 140, 260, 300), isPriceOrPromo = false))
        )
        val matched = recognizer.findVerifiedLocalMatch(
            queryVec = queryVec,
            box2d = box,
            ocrHints = noisyOcr,
            decodedIndex = index,
            brandSiblingCounts = mapOf("pocari sweat" to 1, "teh pucuk" to 1),
            relaxedOfflineMode = false
        )
        assertNotNull("High-margin visual match must succeed even when OCR reads non-brand packaging noise", matched)
        assertEquals("pocari_sweat_500_ml", matched!!.first.productKey)

        // Explicit conflicting flavor ("stroberi") must STILL be strictly rejected!
        val conflictingFlavorOcr = ShelfOcrHints(
            productHints = listOf(OcrTextHint("STROBERI BARU", BoundingBox(180, 140, 260, 300), isPriceOrPromo = false))
        )
        val blocked = recognizer.findVerifiedLocalMatch(
            queryVec = queryVec,
            box2d = box,
            ocrHints = conflictingFlavorOcr,
            decodedIndex = index,
            brandSiblingCounts = mapOf("pocari sweat" to 1, "teh pucuk" to 1),
            relaxedOfflineMode = false
        )
        assertNull("Conflicting flavor token in OCR must still reject pure visual match", blocked)
    }

    @Test
    fun metricProjectionMatrix_projectsAndL2NormalizesCorrectly() {
        val inDim = 64
        val outDim = 32
        val buf = ByteBuffer.allocate(12 + (inDim + outDim * inDim) * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put('R'.code.toByte()); buf.put('M'.code.toByte()); buf.put('2'.code.toByte()); buf.put('5'.code.toByte())
        buf.putInt(inDim)
        buf.putInt(outDim)
        repeat(inDim) { buf.putFloat(0f) } // zero mean
        for (o in 0 until outDim) {
            for (i in 0 until inDim) {
                buf.putFloat(if (i == o) 1f else 0f)
            }
        }
        val matrix = MetricProjectionMatrix.fromBytes(buf.array())
        assertNotNull(matrix)
        val input = FloatArray(inDim) { if (it == 0) 2f else if (it == 1) 2f else 0f }
        val projected = matrix!!.project(input)
        assertNotNull(projected)
        assertEquals(outDim, projected!!.size)
        val normSq = projected.sumOf { it.toDouble() * it.toDouble() }
        assertEquals(1.0, normSq, 1e-4)
        assertEquals(projected[0], projected[1], 1e-4f)
    }

    @Test
    fun bundledCatalogForbiddenTokens_blocksSiblingVariantConfusion_andColorGuardWorks() {
        val json = """
            [
              {
                "barcode": "8990001112223",
                "brand": "Indomie",
                "canonicalName": "Indomie Mi Goreng Spesial",
                "unit": "g",
                "defaultNetValue": 85,
                "requiredTokens": ["indomie", "goreng"],
                "forbiddenTokens": ["soto", "rendang", "kari"],
                "sugarPer100": 4.2,
                "proteinPer100": 9.5,
                "caloriesPer100": 440.0
              }
            ]
        """.trimIndent()
        val parsed = BundledMlSeedLoader.parseCatalogProfilesJson(json)
        assertEquals(1, parsed.size)
        assertEquals(listOf("soto", "rendang", "kari"), parsed.single().forbiddenTokens)

        // Direct name matches, sibling variant name MUST be blocked!
        assertNotNull(IndonesianProductCatalog.findMatch("Indomie", "Indomie Goreng 85g", NetUnit.G, parsed))
        assertNull(IndonesianProductCatalog.findMatch("Indomie", "Indomie Goreng Soto 85g", NetUnit.G, parsed))

        // HSV-12 Color signature & guard JSON parsing
        val guardMap = BundledMlSeedLoader.parseVisualGuardsJson(
            """{"indomie_goreng_85_g":{"hsv":[255,0,0,0,0,0,0,0,0,0,200,200],"strict":true}}"""
        )
        val guard = guardMap["indomie_goreng_85_g"]
        assertNotNull(guard)
        assertTrue(guard!!.strictMargin)
        assertEquals(12, guard.hsv12!!.size)
    }

    @Test
    fun wideDetectorBoxSplitter_andRailExtractor_separateAdjacentProducts() {
        val bmp = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        for (x in 56..64) {
            for (y in 10 until 110) {
                bmp.setPixel(x, y, Color.rgb(12, 12, 12))
            }
        }
        val wideBox = DetectedShelfRegion(BoundingBox(100, 100, 480, 500), score = 0.8f, source = "mlkit")
        val split = OnDeviceShelfDetector.splitWideMultiPackBoxes(bmp, listOf(wideBox), ShelfOcrHints())
        assertEquals("Wide box with vertical dark gap must split cleanly into 2 side-by-side boxes", 2, split.size)
        assertTrue(split[0].box2d.safeXmax < split[1].box2d.safeXmin)

        val railHints = ShelfOcrHints(
            priceHints = listOf(
                OcrTextHint("Rp 6.900", BoundingBox(320, 100, 355, 220), isPriceOrPromo = true),
                OcrTextHint("Rp 7.500", BoundingBox(330, 450, 365, 570), isPriceOrPromo = true),
                OcrTextHint("Rp 12.900", BoundingBox(710, 200, 745, 320), isPriceOrPromo = true)
            )
        )
        val rails = OnDeviceShelfDetector.extractShelfRailYCoordinates(railHints)
        assertEquals(listOf(320, 710), rails)
    }

    @Test
    fun nutritionPhysicsGuard_downgradesImpossibleMacroHallucinations() {
        val impossibleDrink = RawShelfProduct(
            id = "bad_1",
            brand = "MerekMisteri",
            name = "MerekMisteri Minuman Aneh 250ml",
            priceIdr = 7000.0,
            isPriceEstimated = false,
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 60.0,   // 60*4 + 15*4 = 300 kcal, blatantly contradicting caloriesKcalPerPack=100!
            proteinGPerPack = 15.0,
            caloriesKcalPerPack = 100.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 400, 300),
            shortInsight = "Minuman.",
            confidence = DetectionConfidence.HIGH
        )
        val validated = ShelfProductPostProcessor.calibrateAndValidateNutrition(impossibleDrink)
        assertEquals(DetectionConfidence.LOW, validated.confidence)
        assertTrue(validated.isNutritionEstimated)
    }

    @Test
    fun bundledNonFoodCatalog_parsesAndBlocksForbiddenVariantTokens() {
        val json = """
            [
              {
                "barcode": "8999999001122",
                "brand": "Lifebuoy",
                "canonicalName": "Lifebuoy Sabun Cair Lemon Fresh 400ml",
                "unit": "ml",
                "defaultNetValue": 400,
                "requiredTokens": ["lifebuoy", "lemon", "fresh"],
                "forbiddenTokens": ["charcoal", "matcha", "cool"]
              }
            ]
        """.trimIndent()
        val parsed = BundledMlSeedLoader.parseNonFoodCatalogJson(json)
        assertEquals(1, parsed.size)
        NonFoodIndonesianCatalog.registerBundledProfiles(parsed)
        try {
            val byCode = NonFoodIndonesianCatalog.findByBarcode("8999999001122")
            assertNotNull(byCode)
            assertEquals("Lifebuoy Sabun Cair Lemon Fresh 400ml", byCode!!.canonicalName)

            val hit = NonFoodIndonesianCatalog.findMatch("Lifebuoy Sabun Cair Lemon Fresh")
            assertNotNull(hit)
            assertEquals("Lifebuoy Sabun Cair Lemon Fresh 400ml", hit!!.canonicalName)

            // Forbidden variant token ("charcoal") blocks matching the Lemon Fresh bundled profile
            val swapped = NonFoodIndonesianCatalog.findMatch("Lifebuoy Lemon Fresh Charcoal")
            assertTrue(swapped == null || swapped.canonicalName != "Lifebuoy Sabun Cair Lemon Fresh 400ml")

            // Non-food offline barcode draft builds a clean NON_FOOD RawShelfProduct with NOT_APPLICABLE nutrition
            val draft = com.example.ui.buildBarcodeDraftFromNonFood("8999999001122", byCode)
            val built = com.example.ui.buildBarcodeProduct(draft, 24500.0, 400.0, NetUnit.ML) { p, _ -> p }
            assertNotNull(built)
            assertEquals(ProductCategory.NON_FOOD, built!!.category)
            assertEquals(NutritionSource.NOT_APPLICABLE, built.nutritionSource)
            assertEquals(24500.0, built.priceIdr, 0.01)

            // OCR catalog hit on canonicalName that already contains "400ml" must NOT duplicate "400ml 400ml"
            val recognizer = OnDeviceHybridShelfRecognizer(OnDeviceVisualEmbedder(), OnDeviceShelfDetector())
            val ocrHit = recognizer.tryMatchBoxViaOcrCatalog(
                box2d = BoundingBox(100, 100, 500, 400),
                index = 0,
                ocrHints = ShelfOcrHints(
                    priceHints = listOf(OcrTextHint("Rp 24.500", BoundingBox(515, 140, 560, 350), isPriceOrPromo = true)),
                    productHints = listOf(OcrTextHint("Lifebuoy Lemon Fresh 400ml", BoundingBox(180, 130, 320, 370), isPriceOrPromo = false))
                ),
                cloudProfiles = emptyList()
            )
            assertNotNull(ocrHit)
            assertEquals("Lifebuoy Sabun Cair Lemon Fresh 400ml", ocrHit!!.name)
            assertEquals(NutritionSource.NOT_APPLICABLE, ocrHit.nutritionSource)
        } finally {
            NonFoodIndonesianCatalog.registerBundledProfiles(emptyList())
        }
    }

    @Test
    fun multiCategoryMathEngine_handlesSheetRollMultipackAndFairMixedUnitRanking() {
        // 1. Multipack & Sheet/Roll parsing
        val mpDrink = com.example.domain.ShelfMathEngine.parseMultipackNetContent("Ultra Milk 6 x 200ml")
        assertEquals(1200.0 to NetUnit.ML, mpDrink)
        val mpTissue = com.example.domain.ShelfMathEngine.parseMultipackNetContent("Paseo 2 x 200 lembar 2-Ply")
        assertEquals(400.0 to NetUnit.SHEET, mpTissue)
        assertEquals("2-Ply", com.example.domain.ShelfMathEngine.inferPackFormatLabel("Paseo 200 lembar 2-Ply"))
        assertEquals("Refill / Pouch", com.example.domain.ShelfMathEngine.inferPackFormatLabel("Dettol Sabun Cair Refill 400ml"))

        // 2. Sheet normalizes per 100 lembar (Rp 15.000 / 250 lembar = Rp 6.000 / 100 lembar)
        assertEquals(6000.0, com.example.domain.ShelfMathEngine.computeNormalizedUnitPrice(15000.0, 250.0, NetUnit.SHEET), 0.01)
        assertEquals("/100 lbr", com.example.domain.ShelfMathEngine.unitPriceShortSuffix(NetUnit.SHEET))
        assertEquals("/roll", com.example.domain.ShelfMathEngine.unitPriceShortSuffix(NetUnit.ROLL))

        // 3. Fair mixed-unit PALING_HEMAT: 2 comparable body washes (ml) + 1 standalone tissue (lembar).
        // Even though tissue is Rp 6.000/100 lbr vs Rp 7.000/100ml, the dominant comparable ml cohort winner
        // (Dettol Refill) MUST win rank #1 instead of being unfairly crushed by an incompatible unit outlier!
        val products = listOf(
            RawShelfProduct(
                id = "bw_refill",
                brand = "Dettol",
                name = "Dettol Sabun Cair Refill 400ml",
                priceIdr = 28000.0,
                isPriceEstimated = false,
                netContentValue = 400.0,
                netContentUnit = NetUnit.ML,
                promoLabelSeen = null,
                sugarGPerPack = 0.0,
                proteinGPerPack = 0.0,
                caloriesKcalPerPack = 0.0,
                isNutritionEstimated = false,
                box2d = BoundingBox(100, 100, 400, 300),
                shortInsight = "",
                category = ProductCategory.NON_FOOD
            ),
            RawShelfProduct(
                id = "bw_bottle",
                brand = "Dettol",
                name = "Dettol Sabun Cair Botol Pump 300ml",
                priceIdr = 36000.0,
                isPriceEstimated = false,
                netContentValue = 300.0,
                netContentUnit = NetUnit.ML,
                promoLabelSeen = null,
                sugarGPerPack = 0.0,
                proteinGPerPack = 0.0,
                caloriesKcalPerPack = 0.0,
                isNutritionEstimated = false,
                box2d = BoundingBox(100, 350, 400, 550),
                shortInsight = "",
                category = ProductCategory.NON_FOOD
            ),
            RawShelfProduct(
                id = "tissue_1",
                brand = "Paseo",
                name = "Paseo Facial Tissue 250 lembar 2-Ply",
                priceIdr = 15000.0,
                isPriceEstimated = false,
                netContentValue = 250.0,
                netContentUnit = NetUnit.SHEET,
                promoLabelSeen = null,
                sugarGPerPack = 0.0,
                proteinGPerPack = 0.0,
                caloriesKcalPerPack = 0.0,
                isNutritionEstimated = false,
                box2d = BoundingBox(100, 600, 400, 850),
                shortInsight = "",
                category = ProductCategory.NON_FOOD
            )
        )
        val processed = ShelfProductPostProcessor.process(products)
        assertEquals(ProductSubCategory.HAIR_BODY, processed.products.first { it.id == "bw_refill" }.subCategory)
        assertEquals(ProductSubCategory.TISSUE_HYGIENE, processed.products.first { it.id == "tissue_1" }.subCategory)

        val analysis = com.example.domain.ShelfMathEngine.evaluate(
            products = processed.products,
            goal = com.example.model.ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = ""
        )
        assertTrue(analysis.hasMixedUnits)
        assertTrue(analysis.isAllNonFood)
        assertEquals("bw_refill", analysis.winner?.product?.id)
        // Unit cohort filter slices strictly to SHEET items
        val onlySheets = com.example.ui.components.filterRankedProducts(
            items = analysis.rankedProducts,
            filter = com.example.model.ProductFilter.SEMUA,
            unitFilter = NetUnit.SHEET
        )
        assertEquals(1, onlySheets.size)
        assertEquals("tissue_1", onlySheets.single().product.id)
    }

    @Test
    fun internationalSupport_handlesMultiCurrencyDecimalPricesAndImperialUnits() {
        // 1. Auto-detect currency from shelf OCR text
        assertEquals(RetailCurrency.USD, RetailCurrency.detectFromText("$3.49"))
        assertEquals(RetailCurrency.EUR, RetailCurrency.detectFromText("€2,99"))
        assertEquals(RetailCurrency.GBP, RetailCurrency.detectFromText("£1.80"))
        assertEquals(RetailCurrency.SGD, RetailCurrency.detectFromText("S$4.50"))
        assertEquals(RetailCurrency.IDR, RetailCurrency.detectFromText("Rp 6.900"))

        // 2. Imperial multipack & fl oz / oz / lb math
        val mpSoda = com.example.domain.ShelfMathEngine.parseMultipackNetContent("Cola 12 x 12 fl oz")
        assertEquals(144.0 to NetUnit.FL_OZ, mpSoda)
        assertEquals("$1.25", com.example.domain.ShelfMathEngine.formatMoney(1.25, RetailCurrency.USD))
        assertEquals("¥180", com.example.domain.ShelfMathEngine.formatMoney(180.0, RetailCurrency.JPY))

        // 3. Reconcile international decimal price evidence cleanly without IDR integer truncation
        val usdItem = RawShelfProduct(
            id = "usd_1",
            brand = "Coca-Cola",
            name = "Coca-Cola Classic 12 fl oz",
            priceIdr = 1.99,
            isPriceEstimated = true,
            priceEvidence = "$1.49",
            netContentValue = 12.0,
            netContentUnit = NetUnit.FL_OZ,
            promoLabelSeen = null,
            sugarGPerPack = 39.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 140.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 500, 400),
            shortInsight = ""
        )
        val processed = ShelfProductPostProcessor.process(listOf(usdItem)).products.single()
        assertEquals(1.49, processed.priceIdr, 0.001)
        assertFalse(processed.isPriceEstimated)

        val enAnalysis = com.example.domain.ShelfMathEngine.evaluate(
            products = listOf(processed),
            goal = com.example.model.ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "",
            currency = RetailCurrency.USD,
            lang = AppLanguage.EN
        )
        assertEquals(RetailCurrency.USD, enAnalysis.currency)
        assertTrue(enAnalysis.heroSavingsBadge.contains("$"))

        // 4. International OCR price tags ($3.49, €2,99) & imperial single-item size (12 fl oz)
        assertTrue(OnDeviceShelfDetector.hasValidIdrPriceText("$3.49"))
        assertTrue(OnDeviceShelfDetector.hasValidIdrPriceText("€2,99"))
        assertTrue(OnDeviceShelfDetector.hasValidIdrPriceText("£1.80"))
        assertEquals(12.0 to NetUnit.FL_OZ, OnDeviceHybridShelfRecognizer.parseNetContentFromOcr("Soda 12 fl oz"))
        assertEquals(16.0 to NetUnit.OZ, OnDeviceHybridShelfRecognizer.parseNetContentFromOcr("Chips 16 oz"))

        val alignedUsd = OnDeviceHybridShelfRecognizer.findAlignedPriceBelowBox(
            BoundingBox(100, 100, 400, 350),
            listOf(OcrTextHint("$3.49", BoundingBox(420, 150, 470, 300), isPriceOrPromo = true))
        )
        assertNotNull(alignedUsd)
        assertEquals(3.49, alignedUsd!!.first, 0.001)
    }

    @Test
    fun internationalCatalogCalibration_scalesImperialUnitsAndCurrencyFallbackAccurately() {
        // 1. Imperial 12 fl oz Coca-Cola Classic (~354.88ml) must scale by ~3.55x per-100ml (not 0.12x!)
        val cokeCan = RawShelfProduct(
            id = "intl_coke",
            brand = "Coca-Cola",
            name = "Coca-Cola Classic 12 fl oz",
            priceIdr = 1.99,
            isPriceEstimated = false,
            netContentValue = 12.0,
            netContentUnit = NetUnit.FL_OZ,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = true,
            box2d = BoundingBox(100, 100, 400, 300),
            shortInsight = ""
        )
        val calibratedCoke = IndonesianProductCatalog.calibrate(cokeCan)
        assertTrue(calibratedCoke.isNutritionVerified)
        assertTrue("12 fl oz sugar should be ~37.6g, got ${calibratedCoke.sugarGPerPack}", calibratedCoke.sugarGPerPack in 35.0..40.0)
        assertTrue("12 fl oz calories should be ~149kcal, got ${calibratedCoke.caloriesKcalPerPack}", calibratedCoke.caloriesKcalPerPack in 140.0..160.0)

        // 2. OpenFoodFactsClient imperial quantity & scaling
        val offClient = com.example.data.OpenFoodFactsClient()
        assertEquals(12.0 to NetUnit.FL_OZ, offClient.parseQuantity("12 fl oz"))
        assertEquals(16.0 to NetUnit.OZ, offClient.parseQuantity("16 oz"))
        val offScaled = offClient.applyLookupResult(
            cokeCan,
            com.example.data.OpenFoodFactsClient.OffLookupResult(
                sugarPer100 = 10.0,
                proteinPer100 = 0.0,
                caloriesPer100 = 40.0,
                fatPer100 = null,
                saturatedFatPer100 = null,
                carbsPer100 = null,
                sodiumMgPer100 = null,
                fiberPer100 = null,
                servingSizeText = "355ml",
                ingredientsText = null,
                barcode = "049000006346",
                matchedProductName = "Coca-Cola"
            )
        )
        assertTrue("OFF 12 fl oz sugar should be ~35.5g, got ${offScaled.sugarGPerPack}", offScaled.sugarGPerPack in 34.0..37.0)

        // 3. International Non-Food offline matching
        assertNotNull(NonFoodIndonesianCatalog.findMatch("Colgate Total Whitening 150g"))
        assertNotNull(NonFoodIndonesianCatalog.findMatch("Tide Liquid Detergent 1000ml"))
        assertNotNull(NonFoodIndonesianCatalog.findMatch("Kleenex Facial Tissue"))

        // 4. Currency-aware estimated fallback price in OnDeviceHybridShelfRecognizer
        val recognizer = OnDeviceHybridShelfRecognizer(
            embedder = OnDeviceVisualEmbedder(context = null),
            detector = OnDeviceShelfDetector(context = null)
        )
        val usdFallbackItem = recognizer.tryMatchBoxViaOcrCatalog(
            box2d = BoundingBox(100, 100, 400, 300),
            index = 0,
            ocrHints = ShelfOcrHints(
                productHints = listOf(OcrTextHint("Colgate Total 150g", BoundingBox(120, 120, 220, 280), isPriceOrPromo = false))
            ),
            cloudProfiles = emptyList(),
            allowEstimatedPrice = true,
            defaultCurrency = RetailCurrency.USD
        )
        assertNotNull(usdFallbackItem)
        assertTrue("USD fallback price must not be 15000, got ${usdFallbackItem!!.priceIdr}", usdFallbackItem.priceIdr < 20.0)

        // 5. Imperial High-Sugar detection (12 fl oz Coca-Cola with 39g sugar = 11g/100ml -> isHighSugar=true)
        //    and international "2 for $5" bundle promo + USD/EN winner reasons & share summary
        val sugarySoda = calibratedCoke.copy(priceIdr = 2.99, promoLabelSeen = "2 for $5")
        val usdEval = ShelfMathEngine.evaluate(
            products = listOf(sugarySoda),
            goal = com.example.model.ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "US beverage shelf.",
            currency = RetailCurrency.USD,
            lang = AppLanguage.EN
        )
        assertTrue("12 fl oz soda with ~38g sugar must trigger High Sugar", usdEval.rankedProducts.single().isHighSugar)
        val reasonsEn = ShelfMathEngine.buildWinnerFactReasons(usdEval, DietPreferences(), AppLanguage.EN)
        assertTrue("Winner reasons must format in USD ($), got $reasonsEn", reasonsEn.any { it.contains("$") })
        assertTrue("2 for $5 bundle must appear in reasons, got $reasonsEn", reasonsEn.any { it.contains("$2.50") })
        val shareEn = ShelfMathEngine.buildShareSummaryText(usdEval, AppLanguage.EN)
        assertTrue("Share text must be English & USD, got $shareEn", shareEn.contains("#1 Pick") && shareEn.contains("$2.99"))

        // 6. Currency conversion & magnitude guard:
        //    - 18,000 IDR -> ~$1.13 USD (not $18,000!)
        //    - Indonesian shelf prices (4000, 3100, 3000) MUST NEVER be classified as USD even if hint=USD
        val convertedUsd = RetailCurrency.convert(18_000.0, RetailCurrency.IDR, RetailCurrency.USD)
        assertTrue("18,000 IDR should convert to ~$1.13 USD, got $convertedUsd", convertedUsd in 0.90..1.50)
        assertEquals(18_000.0, RetailCurrency.convert(18_000.0, RetailCurrency.IDR, RetailCurrency.IDR), 0.001)
        assertEquals(
            RetailCurrency.IDR,
            RetailCurrency.inferActualCurrency(listOf(4000.0, 3100.0, 3000.0), listOf(null, null, null), hintCurrency = RetailCurrency.USD)
        )
        assertEquals(
            RetailCurrency.USD,
            RetailCurrency.inferActualCurrency(listOf(2.99, 3.49), listOf("$2.99", "$3.49"), hintCurrency = RetailCurrency.IDR)
        )
    }
}
