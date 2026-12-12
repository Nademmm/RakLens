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
            sugarGPerPack = 48.0, // 4.8g per 100ml (<=10g/100ml, >20g pack -> high sugar per pack)
            proteinGPerPack = 32.0,
            caloriesKcalPerPack = 600.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 100, 500, 300),
            shortInsight = "Kemasan besar jauh lebih hemat per 100ml."
        ),
        RawShelfProduct(
            id = "p2",
            name = "Minuman Teh Manis Promo 250ml",
            priceIdr = 7500.0, // Rp 3.000 / 100ml (> 15% over Rp 1.850 -> fake promo!)
            isPriceEstimated = false,
            netContentValue = 250.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = "Hemat Rp 500!",
            sugarGPerPack = 28.0, // 11.2g per 100ml -> high sugar!
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 120.0,
            isNutritionEstimated = false,
            box2d = BoundingBox(100, 350, 500, 550),
            shortInsight = "Promo tapi tetap mahal per 100ml dan tinggi gula."
        ),
        RawShelfProduct(
            id = "p3",
            name = "Susu Kedelai Tanpa Gula 300ml",
            priceIdr = 9000.0, // Rp 3.000 / 100ml
            isPriceEstimated = true,
            netContentValue = 300.0,
            netContentUnit = NetUnit.ML,
            promoLabelSeen = null,
            sugarGPerPack = 3.0, // 1.0g per 100ml -> lowest sugar!
            proteinGPerPack = 18.0, // 20g per Rp 10.000 -> highest protein per Rp 10k!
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
}
