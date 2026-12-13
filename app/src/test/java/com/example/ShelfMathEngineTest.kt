package com.example

import com.example.domain.ShelfMathEngine
import com.example.model.BoundingBox
import com.example.model.NetUnit
import com.example.model.RawShelfProduct
import com.example.model.ShoppingGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfMathEngineTest {

    private fun sampleProducts(): List<RawShelfProduct> = listOf(
        RawShelfProduct(
            id = "p1",
            name = "Susu UHT Full Cream 1000ml",
            priceIdr = 18500.0,
            isPriceEstimated = false,
            netContentValue = 1000.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 48.0,
            proteinGPerPack = 32.0,
            caloriesKcalPerPack = 600.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 500, 300),
            shortInsight = "Kemasan besar jauh lebih hemat per 100ml."
        ),
        RawShelfProduct(
            id = "p2",
            name = "Minuman Teh Manis Promo 250ml",
            priceIdr = 7500.0,
            isPriceEstimated = false,
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = "Hemat Rp 500!",
            sugarGPerPack = 28.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 120.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 350, 500, 550),
            shortInsight = "Promo tapi tetap mahal per 100ml dan tinggi gula."
        ),
        RawShelfProduct(
            id = "p3",
            name = "Susu Kedelai Tanpa Gula 300ml",
            priceIdr = 9000.0,
            isPriceEstimated = true,
            netContentValue = 300.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 3.0,
            proteinGPerPack = 18.0,
            caloriesKcalPerPack = 130.0,
            isNutritionEstimated = true,
            box2d = BoundingBox(100, 600, 500, 850),
            shortInsight = "Paling rendah gula dan tinggi protein."
        )
    )

    @Test
    fun formatIdr_usesIndonesianThousandSeparator() {
        assertEquals("Rp 6.500", ShelfMathEngine.formatIdr(6500.0))
        assertEquals("Rp 14.900", ShelfMathEngine.formatIdr(14900.0))
        assertEquals("Rp 1.850", ShelfMathEngine.formatIdr(1850.0))
    }

    @Test
    fun evaluate_palingHemat_picksLowestUnitPriceAndFlagsFakePromo() {
        val result = ShelfMathEngine.evaluate(
            products = sampleProducts(),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Pilih kemasan 1L untuk penghematan maksimal."
        )

        assertFalse(result.hasMixedUnits)
        assertEquals("p1", result.winner?.product?.id)
        assertEquals(1850.0, result.winner!!.pricePer100Unit, 0.01)
        assertTrue(result.heroSavingsBadge.contains("Hemat Rp 1.150 per 100ml"))
        assertTrue(result.heroSavingsBadge.contains("38%"))

        val fakePromoItem = result.rankedProducts.first { it.product.id == "p2" }
        assertTrue(fakePromoItem.isFakePromo)
        assertTrue(fakePromoItem.isHighSugar)
        assertEquals(1, result.fakePromoCount)

        val lowSugarItem = result.rankedProducts.first { it.product.id == "p3" }
        assertFalse(lowSugarItem.isFakePromo)
        assertFalse(lowSugarItem.isHighSugar)
        assertTrue(lowSugarItem.isOverpriced)
    }

    @Test
    fun evaluate_rendahGulaAndTinggiProtein_reranksCorrectly() {
        val products = sampleProducts()

        val lowSugarResult = ShelfMathEngine.evaluate(
            products = products,
            goal = ShoppingGoal.RENDAH_GULA,
            aiShelfSummary = "Summary"
        )
        assertEquals("p3", lowSugarResult.winner?.product?.id)

        val highProteinResult = ShelfMathEngine.evaluate(
            products = products,
            goal = ShoppingGoal.TINGGI_PROTEIN,
            aiShelfSummary = "Summary"
        )
        assertEquals("p3", highProteinResult.winner?.product?.id)
        assertEquals(20.0, highProteinResult.winner!!.proteinPer10kIdr, 0.01)
    }

    @Test
    fun evaluate_mixedUnits_comparesValueWithinUnitCohortsOnly() {
        val mixed = listOf(
            RawShelfProduct(
                id = "drink_1",
                name = "Air Mineral 600ml",
                priceIdr = 4200.0, // Rp 700 / 100ml
                isPriceEstimated = false,
                netContentValue = 600.0,
                netContentUnit = NetUnit.ML,
                promoLabelSeen = null,
                sugarGPerPack = 0.0,
                proteinGPerPack = 0.0,
                caloriesKcalPerPack = 0.0,
                isNutritionEstimated = false,
                box2d = BoundingBox(100, 100, 500, 300),
                shortInsight = "Air mineral standar."
            ),
            RawShelfProduct(
                id = "snack_1",
                name = "Keripik Kentang 68g",
                priceIdr = 11500.0, // Rp 16.912 / 100g (cheapest in g cohort!)
                isPriceEstimated = false,
                netContentValue = 68.0,
                netContentUnit = NetUnit.G,
                promoLabelSeen = "Promo Serba Hemat",
                sugarGPerPack = 2.0,
                proteinGPerPack = 4.0,
                caloriesKcalPerPack = 350.0,
                isNutritionEstimated = false,
                box2d = BoundingBox(100, 400, 500, 700),
                shortInsight = "Snack promo."
            )
        )

        val result = ShelfMathEngine.evaluate(mixed, ShoppingGoal.PALING_HEMAT, "Campuran")
        assertTrue(result.hasMixedUnits)

        val snack = result.rankedProducts.first { it.product.id == "snack_1" }
        assertFalse("Snack should not be falsely flagged overpriced vs a drink in ml", snack.isOverpriced)
        assertFalse("Snack should not be falsely flagged fake promo vs a drink in ml", snack.isFakePromo)
        assertTrue(snack.isBestValueOverall)
    }

    @Test
    fun evaluate_pcsItemWithLowSugar_doesNotTriggerHighSugarFalsePositive() {
        val pcsItem = RawShelfProduct(
            id = "pcs_1",
            name = "Biskuit Sachet 1 pcs",
            priceIdr = 2500.0,
            isPriceEstimated = false,
            netContentValue = 1.0,
            netContentUnit = NetUnit.PCS,
            promoLabelSeen = null,
            sugarGPerPack = 3.0,
            proteinGPerPack = 2.0,
            caloriesKcalPerPack = 80.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 400, 400),
            shortInsight = "Ringan."
        )

        val result = ShelfMathEngine.evaluate(listOf(pcsItem), ShoppingGoal.RENDAH_GULA, "Ringkas")
        val ranked = result.rankedProducts.single()
        assertFalse(ranked.isHighSugar)
        assertEquals(0, result.highSugarCount)
    }

    @Test
    fun evaluate_nonFiniteAndNegativeInputs_remainSafe() {
        val bad = RawShelfProduct(
            id = "bad_1",
            name = "Produk Uji",
            priceIdr = Double.NaN,
            isPriceEstimated = true,
            netContentValue = -5.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = Double.POSITIVE_INFINITY,
            proteinGPerPack = -2.0,
            caloriesKcalPerPack = Double.NaN,
            isNutritionEstimated = true,
            box2d = BoundingBox(100, 100, 300, 300),
            shortInsight = "Uji."
        )

        val result = ShelfMathEngine.evaluate(listOf(bad), ShoppingGoal.PILIHAN_CERDAS, "Uji")
        val ranked = result.rankedProducts.single()
        assertTrue(ranked.pricePer100Unit.isFinite())
        assertTrue(ranked.smartScore.isFinite())
    }

    @Test
    fun evaluate_pcsUnit_computesPerSinglePieceAndBuildsCleanShareSummary() {
        val diapersPack = RawShelfProduct(
            id = "d1",
            name = "MamyPoko Pants M20",
            priceIdr = 40000.0,
            isPriceEstimated = false,
            netContentValue = 20.0,
            netContentUnit = NetUnit.PCS,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 500, 350),
            shortInsight = "Popok isi 20 pcs."
        )
        val diapersSmall = diapersPack.copy(
            id = "d2",
            name = "MamyPoko Pants M10",
            priceIdr = 25000.0,
            netContentValue = 10.0,
            promoLabelSeen = "Hemat!"
        )

        val result = ShelfMathEngine.evaluate(
            products = listOf(diapersPack, diapersSmall),
            goal = ShoppingGoal.PALING_HEMAT,
            aiShelfSummary = "Kemasan 20 pcs lebih murah per buah."
        )
        assertEquals("d1", result.winner?.product?.id)
        assertEquals(2000.0, result.winner!!.pricePer100Unit, 0.01) // Rp 2.000 / pcs (NOT Rp 200.000!)
        assertEquals("per 1 pcs", ShelfMathEngine.unitPriceDenominatorLabel(NetUnit.PCS))
        assertEquals("/pcs", ShelfMathEngine.unitPriceShortSuffix(NetUnit.PCS))
        assertTrue(result.heroSavingsBadge.contains("per 1 pcs"))

        val shareText = ShelfMathEngine.buildShareSummaryText(result)
        assertTrue(shareText.contains("MamyPoko Pants M20"))
        assertTrue(shareText.contains("Rp 2.000/pcs"))
        assertFalse("Share summary must never contain em dash", shareText.contains('\u2014'))
    }
}
