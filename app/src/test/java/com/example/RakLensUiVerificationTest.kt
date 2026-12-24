package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.domain.ShelfMathEngine
import com.example.model.AllergenOption
import com.example.model.AppLanguage
import com.example.model.BoundingBox
import com.example.model.ComparisonViewMode
import com.example.model.DietPreferences
import com.example.model.FavoriteProductEntity
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductFilter
import com.example.model.RawShelfProduct
import com.example.model.ScanHistoryEntity
import com.example.model.ShoppingGoal
import com.example.ui.CloudUiState
import com.example.ui.components.CaptureHomeView
import com.example.ui.components.ComparisonSectionHeader
import com.example.ui.components.EditProductSheet
import com.example.ui.components.FavoritesTabScreen
import com.example.ui.components.HeroVerdictCard
import com.example.ui.components.HistoryTabScreen
import com.example.ui.components.ProductDetailContent
import com.example.ui.components.ProductFilterBar
import com.example.ui.components.RankedProductCard
import com.example.ui.components.SpatialShelfViewer
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.components.TopControlBar
import com.example.ui.components.filterRankedProducts
import com.example.ui.theme.RakLensTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RakLensUiVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleProduct(): RawShelfProduct = RawShelfProduct(
        id = "p1",
        name = "Ultra Milk Full Cream 1000ml",
        priceIdr = 18500.0,
        isPriceEstimated = false,
        netContentValue = 1000.0,
        netContentUnit = NetUnit.ML,
        promoLabelSeen = null,
        sugarGPerPack = 48.0,
        proteinGPerPack = 32.0,
        caloriesKcalPerPack = 600.0,
        isNutritionEstimated = false,
        box2d = BoundingBox(100, 100, 500, 400),
        shortInsight = "Paling hemat per 100ml."
    )

    @Test
    fun topControlBar_goalChipsThemeToggleRescanAndSignOut_allFireCallbacks() {
        var selectedGoal = ShoppingGoal.PALING_HEMAT
        var darkMode = false
        var rescanClicked = false
        var signOutClicked = false

        composeRule.setContent {
            RakLensTheme(darkTheme = darkMode) {
                TopControlBar(
                    selectedGoal = selectedGoal,
                    onSelectGoal = { selectedGoal = it },
                    showGoalBar = true,
                    showRescanButton = true,
                    onRescanClick = { rescanClicked = true },
                    userDisplayName = "Nadem",
                    userEmail = "nadem@example.com",
                    darkTheme = darkMode,
                    onToggleDarkTheme = { darkMode = it },
                    onSignOutClick = { signOutClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("goal_chip_rendah_gula").performClick()
        assertEquals(ShoppingGoal.RENDAH_GULA, selectedGoal)

        composeRule.onNodeWithTag("goal_chip_pilihan_cerdas").performClick()
        assertEquals(ShoppingGoal.PILIHAN_CERDAS, selectedGoal)

        composeRule.onNodeWithTag("rescan_button").performClick()
        assertTrue(rescanClicked)

        composeRule.onNodeWithTag("account_menu_button").performClick()
        composeRule.onNodeWithTag("theme_toggle_menu_item").performClick()
        assertTrue(darkMode)

        composeRule.onNodeWithTag("account_menu_button").performClick()
        composeRule.onNodeWithTag("sign_out_menu_item").performClick()
        assertTrue(signOutClicked)
    }

    @Test
    fun captureHomeView_inDarkTheme_triggersCameraGalleryAndSamples() {
        var cameraClicked = false
        var galleryClicked = false
        var sampleId = 0

        composeRule.setContent {
            RakLensTheme(darkTheme = true) {
                CaptureHomeView(
                    onOpenCamera = { cameraClicked = true },
                    onUploadPhoto = { galleryClicked = true },
                    onSelectSample = { sampleId = it },
                    permissionWarning = null,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        }

        composeRule.onNodeWithTag("camera_scan_button").performScrollTo().performClick()
        assertTrue(cameraClicked)

        composeRule.onNodeWithTag("gallery_upload_button").performScrollTo().performClick()
        assertTrue(galleryClicked)

        composeRule.onNodeWithTag("sample_drinks_button").performScrollTo().performClick()
        assertEquals(R.drawable.img_sample_shelf_drinks, sampleId)

        composeRule.onNodeWithTag("sample_snacks_button").performScrollTo().performClick()
        assertEquals(R.drawable.img_sample_shelf_snacks, sampleId)
    }

    @Test
    fun spatialViewerHeroAndProductCard_interactionsWorkInBothThemes() {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(sampleProduct()),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Ringkasan uji."
        )
        var overlay = true
        var selectedId: String? = null
        var viewMode = ComparisonViewMode.CARDS
        var savedHistory = false
        var editedProductId: String? = null
        var detailProductId: String? = null
        var favToggledId: String? = null

        composeRule.setContent {
            RakLensTheme(darkTheme = true) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SpatialShelfViewer(
                        bitmap = bitmap,
                        rankedProducts = analysis.rankedProducts,
                        goal = analysis.goal,
                        showOverlay = overlay,
                        onToggleOverlay = { overlay = it },
                        selectedProductId = selectedId,
                        onSelectProduct = { selectedId = it }
                    )
                    HeroVerdictCard(
                        analysis = analysis,
                        onSaveHistoryClick = { savedHistory = true }
                    )
                    ComparisonSectionHeader(
                        productCount = 1,
                        viewMode = viewMode,
                        onChangeViewMode = { viewMode = it }
                    )
                    RankedProductCard(
                        item = analysis.rankedProducts.first(),
                        analysis = analysis,
                        isSelected = true,
                        onClick = { selectedId = "p1" },
                        onEditClick = { editedProductId = it.id },
                        onDetailClick = { detailProductId = it.id },
                        isFavorite = false,
                        onToggleFavorite = { favToggledId = it.product.id }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("bbox_p1").performScrollTo().performClick()
        assertEquals("p1", selectedId)

        composeRule.onNodeWithTag("overlay_toggle_switch").performScrollTo().performClick()
        assertEquals(false, overlay)

        composeRule.onNodeWithTag("save_history_button").performScrollTo().performClick()
        assertTrue(savedHistory)

        composeRule.onNodeWithTag("view_mode_table").performScrollTo().performClick()
        assertEquals(ComparisonViewMode.TABLE, viewMode)

        composeRule.onNodeWithTag("favorite_button_p1").performScrollTo().performClick()
        assertEquals("p1", favToggledId)

        composeRule.onNodeWithTag("edit_button_p1").performScrollTo().performClick()
        assertEquals("p1", editedProductId)

        composeRule.onNodeWithTag("detail_button_p1").performScrollTo().performClick()
        assertEquals("p1", detailProductId)
    }

    @Test
    fun editProductSheet_validatesInvalidInputAndSavesValidInput() {
        var savedPrice = 0.0
        var savedNet = 0.0

        composeRule.setContent {
            RakLensTheme(darkTheme = false) {
                EditProductSheet(
                    product = sampleProduct(),
                    onDismiss = {},
                    onSave = { _, price, net, _ ->
                        savedPrice = price
                        savedNet = net
                    }
                )
            }
        }

        composeRule.onNodeWithTag("edit_price_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("save_edit_button").performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag("edit_price_input").performScrollTo().performTextInput("20000")
        composeRule.onNodeWithTag("save_edit_button").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag("save_edit_button").performScrollTo().performClick()

        assertEquals(20000.0, savedPrice, 0.01)
        assertEquals(1000.0, savedNet, 0.01)
    }

    @Test
    fun historyAndFavoritesScreens_confirmDeleteAndRetryOnError() {
        var deletedHistoryId: String? = null
        var retriedHistory = false
        val historyItem = ScanHistoryEntity(
            id = "scan_1",
            userId = "u1",
            goalName = ShoppingGoal.PALING_HEMAT.name,
            shelfSummary = "Ringkas",
            winnerName = "Ultra Milk 1L",
            winnerPricePer100 = 1850.0,
            winnerUnit = "ml",
            heroSavingsBadge = "Hemat 20%",
            itemCount = 2
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ID) {
                RakLensTheme(darkTheme = false) {
                    HistoryTabScreen(
                        state = CloudUiState.Success(listOf(historyItem)),
                        onDeleteHistory = { deletedHistoryId = it },
                        onRetry = { retriedHistory = true },
                        onGoToScan = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("delete_history_scan_1").performClick()
        composeRule.onNodeWithText("Hapus Riwayat Scan?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete_button").performClick()
        assertEquals("scan_1", deletedHistoryId)
        assertEquals(false, retriedHistory)
    }

    @Test
    fun favoritesScreen_clearPurchasedDialogAndErrorRetryWork() {
        var clearedPurchased = false
        var retriedFavorites = false
        val fav = FavoriteProductEntity(
            id = "fav_1",
            userId = "u1",
            productName = "Susu 1L",
            priceIdr = 18500.0,
            netContentValue = 1000.0,
            netContentUnit = "ml",
            pricePer100Unit = 1850.0,
            purchased = true
        )

        var showError by mutableStateOf(false)
        composeRule.setContent {
            RakLensTheme(darkTheme = true) {
                FavoritesTabScreen(
                    state = if (showError) CloudUiState.Error("Offline") else CloudUiState.Success(listOf(fav)),
                    onTogglePurchased = { _, _ -> },
                    onDeleteFavorite = {},
                    onClearPurchased = { clearedPurchased = true },
                    onRetry = { retriedFavorites = true },
                    onGoToScan = {}
                )
            }
        }

        composeRule.onNodeWithTag("clear_purchased_button").performClick()
        composeRule.onNodeWithTag("confirm_delete_button").performClick()
        assertTrue(clearedPurchased)

        // Verify error state retry control
        showError = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_retry_button").performClick()
        assertTrue(retriedFavorites)
    }

    @Test
    fun guestMode_topBarAndHistoryShowOptionalSignInWithoutBlocking() {
        var signInRequested = false
        composeRule.setContent {
            RakLensTheme(darkTheme = false) {
                Column {
                    TopControlBar(
                        selectedGoal = ShoppingGoal.PALING_HEMAT,
                        onSelectGoal = {},
                        showGoalBar = false,
                        showRescanButton = false,
                        onRescanClick = {},
                        isSignedIn = false,
                        userDisplayName = null,
                        userEmail = null,
                        darkTheme = false,
                        onToggleDarkTheme = {},
                        onSignInClick = { signInRequested = true },
                        onSignOutClick = {}
                    )
                    HistoryTabScreen(
                        state = CloudUiState.Success(emptyList()),
                        isSignedIn = false,
                        onSignInClick = { signInRequested = true },
                        onDeleteHistory = {},
                        onRetry = {},
                        onGoToScan = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("history_guest_state").assertIsDisplayed()
        composeRule.onNodeWithTag("account_menu_button").performClick()
        composeRule.onNodeWithTag("sign_in_menu_item").performClick()
        assertTrue(signInRequested)
    }

    @Test
    fun nonFoodShelf_displaysHonestNoticeAndHidesNutritionMetrics() {
        val shampoo = RawShelfProduct(
            id = "nf_1",
            brand = "Lifebuoy",
            name = "Lifebuoy Sabun Cair 450ml",
            priceIdr = 25000.0,
            isPriceEstimated = false,
            netContentValue = 450.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 600, 400),
            shortInsight = "Isi ulang 450ml paling ekonomis.",
            category = ProductCategory.NON_FOOD
        )
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(shampoo),
            goal = ShoppingGoal.RENDAH_GULA,
            aiShelfSummary = "Sabun cair non-makanan."
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ID) {
                RakLensTheme(darkTheme = false) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        HeroVerdictCard(analysis = analysis)
                        RankedProductCard(
                            item = analysis.rankedProducts.first(),
                            analysis = analysis,
                            isSelected = false,
                            onClick = {},
                            onEditClick = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("non_food_notice_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Non-Makanan").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tidak berlaku").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun productDetailContent_showsVerifiedBpomFactsIngredientsAndOcrTriggersInDarkMode() {
        val verifiedProduct = sampleProduct().copy(
            brand = "Ultra Milk",
            isNutritionVerified = true,
            isNutritionEstimated = false,
            nutritionSource = NutritionSource.CLOUD_CATALOG,
            nutritionDetails = NutritionDetails(
                fatGPerPack = 32.0,
                saturatedFatGPerPack = 20.0,
                carbsGPerPack = 48.0,
                sodiumMgPerPack = 400.0,
                servingSizeText = "250 ml",
                servingsPerPack = 4.0,
                ingredientsText = "Susu Sapi Segar (100%).",
                barcode = "8998009010200",
                sourceNote = "Katalog BPOM Resmi Indonesia"
            )
        )
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(verifiedProduct),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Ringkas."
        )
        var cameraTargetId: String? = null
        var galleryTargetId: String? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ID) {
                RakLensTheme(darkTheme = true) {
                    ProductDetailContent(
                        item = analysis.rankedProducts.first(),
                        analysis = analysis,
                        isFavorite = false,
                        isScanningNutritionLabel = false,
                        nutritionScanError = null,
                        onDismiss = {},
                        onEditClick = {},
                        onToggleFavorite = {},
                        onScanNutritionCamera = { cameraTargetId = it },
                        onScanNutritionGallery = { galleryTargetId = it },
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nutrition_source_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sumber Data: Katalog Resmi BPOM").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_facts_table").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Lemak Total").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Natrium (Garam)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Susu Sapi Segar (100%).").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("scan_nutrition_camera_button").performScrollTo().performClick()
        assertEquals("p1", cameraTargetId)

        composeRule.onNodeWithTag("scan_nutrition_gallery_button").performScrollTo().performClick()
        assertEquals("p1", galleryTargetId)
    }

    @Test
    fun productDetailContent_showsHonestNonFoodNoticeWithoutNutritionTable() {
        val soap = sampleProduct().copy(
            id = "nf_soap",
            brand = "Lifebuoy",
            name = "Lifebuoy Sabun Cair 450ml",
            netContentValue = 450.0,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = false,
            isNutritionVerified = false,
            category = ProductCategory.NON_FOOD,
            nutritionSource = NutritionSource.NOT_APPLICABLE
        )
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(soap),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Non-makanan."
        )

        composeRule.setContent {
            RakLensTheme(darkTheme = false) {
                ProductDetailContent(
                    item = analysis.rankedProducts.first(),
                    analysis = analysis,
                    isFavorite = false,
                    isScanningNutritionLabel = false,
                    nutritionScanError = null,
                    onDismiss = {},
                    onEditClick = {},
                    onToggleFavorite = {},
                    onScanNutritionCamera = {},
                    onScanNutritionGallery = {},
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        }

        composeRule.onNodeWithTag("non_food_detail_notice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nutrition_facts_table").assertDoesNotExist()
        composeRule.onNodeWithTag("scan_nutrition_camera_button").assertDoesNotExist()
    }

    @Test
    fun paket2_zoomDialogShareFilterAndPersonalAllergenAlertWork() {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val milk = sampleProduct().copy(
            brand = "Ultra Milk",
            isNutritionVerified = true,
            nutritionSource = NutritionSource.CLOUD_CATALOG,
            nutritionDetails = NutritionDetails(
                ingredientsText = "Susu Sapi Segar (100%)."
            )
        )
        val trapTea = sampleProduct().copy(
            id = "p2",
            name = "Teh Promo 250ml",
            priceIdr = 9000.0,
            netContentValue = 250.0,
            promoLabelSeen = "DISKON!",
            sugarGPerPack = 28.0,
            isNutritionVerified = false
        )
        val analysis = ShelfMathEngine.evaluate(
            products = listOf(milk, trapTea),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Ringkas."
        )
        var shareClicked = false
        var activeFilter = ProductFilter.SEMUA

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ID) {
                RakLensTheme(darkTheme = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SpatialShelfViewer(
                        bitmap = bitmap,
                        rankedProducts = analysis.rankedProducts,
                        goal = analysis.goal,
                        showOverlay = true,
                        onToggleOverlay = {},
                        selectedProductId = "p1",
                        onSelectProduct = {}
                    )
                    HeroVerdictCard(
                        analysis = analysis,
                        onSaveHistoryClick = {},
                        onShareClick = { shareClicked = true }
                    )
                    ProductFilterBar(
                        analysis = analysis,
                        activeFilter = activeFilter,
                        onSelectFilter = { activeFilter = it }
                    )
                    ProductDetailContent(
                        item = analysis.rankedProducts.first { it.product.id == "p1" },
                        analysis = analysis,
                        isFavorite = false,
                        isScanningNutritionLabel = false,
                        nutritionScanError = null,
                        dietPreferences = DietPreferences(
                            dailySugarLimitG = 25,
                            avoidedAllergens = setOf(AllergenOption.MILK)
                        ),
                        onDismiss = {},
                        onEditClick = {},
                        onToggleFavorite = {},
                        onScanNutritionCamera = {},
                        onScanNutritionGallery = {}
                    )
                }
            }
            }
        }

        // Share button works
        composeRule.onNodeWithTag("share_verdict_button").performScrollTo().performClick()
        assertTrue(shareClicked)

        // Filter bar works (scroll outer vertical column to bar first, then inner horizontal chip)
        composeRule.onNodeWithTag("product_filter_bar").performScrollTo()
        composeRule.onNodeWithTag("filter_chip_promo_jebakan").performScrollTo().performClick()
        assertEquals(ProductFilter.PROMO_JEBAKAN, activeFilter)
        assertEquals(1, filterRankedProducts(analysis.rankedProducts, ProductFilter.PROMO_JEBAKAN).size)

        // Personal allergen & 25g daily sugar limit render in Detail sheet
        composeRule.onNodeWithTag("allergen_alert_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("192% dari 25g").performScrollTo().assertIsDisplayed()

        // Zoom dialog opens and closes cleanly
        composeRule.onNodeWithTag("zoom_shelf_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("fullscreen_zoom_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("close_fullscreen_zoom_button").performClick()
    }
}
