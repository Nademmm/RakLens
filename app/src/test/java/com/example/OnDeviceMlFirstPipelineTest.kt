package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.example.data.ml.DetectedShelfRegion
import com.example.data.ml.GeminiNanoAvailability
import com.example.data.ml.OnDeviceHybridShelfRecognizer
import com.example.data.ml.OnDeviceShelfDetector
import com.example.data.ml.OnDeviceVisualEmbedder
import com.example.domain.ShelfMathEngine
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.NetUnit
import com.example.model.ProductCategory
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

        composeRule.onNodeWithTag("ml_diagnostics_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Mesin ML Lokal & Hemat Kuota").assertIsDisplayed()
        composeRule.onNodeWithText("13 SKU").assertIsDisplayed()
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
            RakLensTheme {
                HeroVerdictCard(analysis = analysis)
            }
        }
        composeRule.onNodeWithTag("hero_ml_efficiency_badge").assertIsDisplayed()
        composeRule.onNodeWithText("ML Lokal • 0 Kuota").assertIsDisplayed()
    }
}
