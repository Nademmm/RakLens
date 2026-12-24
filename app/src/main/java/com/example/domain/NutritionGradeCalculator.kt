package com.example.domain

import com.example.model.AppLanguage
import com.example.model.NetUnit
import com.example.model.RawShelfProduct

enum class NutritionGrade(val code: String, val shortTitle: String) {
    A("A", "GGL A • Sangat Baik"),
    B("B", "GGL B • Baik"),
    C("C", "GGL C • Sedang"),
    D("D", "GGL D • Batasi"),
    UNVERIFIED("?", "Belum Dinilai"),
    NOT_APPLICABLE("-", "Non-Makanan")
}

data class NutritionGradeResult(
    val grade: NutritionGrade,
    val reason: String
)

/**
 * Deterministic Sugar-Salt-Fat (GGL) grading engine (Grade A to D).
 * Strictly honest: only assigns A-D when nutrition data is verified from BPOM Catalog,
 * Open Food Facts, or a scanned nutrition facts label. Unverified AI estimates return UNVERIFIED.
 */
object NutritionGradeCalculator {

    fun evaluate(product: RawShelfProduct, lang: AppLanguage = AppLanguage.ID): NutritionGradeResult {
        val isEn = lang == AppLanguage.EN
        if (!product.category.supportsNutrition) {
            return NutritionGradeResult(
                grade = NutritionGrade.NOT_APPLICABLE,
                reason = if (isEn) "Non-food / household product." else "Produk non-makanan/non-minuman."
            )
        }
        if (!product.isNutritionVerified) {
            return NutritionGradeResult(
                grade = NutritionGrade.UNVERIFIED,
                reason = if (isEn) {
                    "Requires verified nutrition facts (Catalog, Open Food Facts, or scanned label) before assigning a Nutri-Score."
                } else {
                    "Perlu data gizi terverifikasi (Katalog BPOM, Open Food Facts, atau foto label gizi) sebelum diberi skor GGL."
                }
            )
        }

        val safeContent = product.netContentValue.coerceAtLeast(1.0)
        val details = product.nutritionDetails

        if (product.netContentUnit == NetUnit.PCS) {
            val sugar = product.sugarGPerPack.coerceAtLeast(0.0)
            val grade = when {
                sugar <= 5.0 -> NutritionGrade.A
                sugar <= 12.0 -> NutritionGrade.B
                sugar <= 20.0 -> NutritionGrade.C
                else -> NutritionGrade.D
            }
            return NutritionGradeResult(
                grade = grade,
                reason = if (isEn) {
                    "Sugar ${ShelfMathEngine.formatDecimal(sugar)}g per pack."
                } else {
                    "Gula ${ShelfMathEngine.formatDecimal(sugar)}g per kemasan."
                }
            )
        }

        val isDrink = product.netContentUnit.compatibleMetricUnit() == NetUnit.ML
        val metricContent = product.netContentUnit.toMetricMlOrG(safeContent).coerceAtLeast(1.0)
        val factorTo100 = 100.0 / metricContent
        val sugarPer100 = product.sugarGPerPack.coerceAtLeast(0.0) * factorTo100
        val satFatPer100 = details.saturatedFatGPerPack?.coerceAtLeast(0.0)?.times(factorTo100)
        val sodiumPer100 = details.sodiumMgPerPack?.coerceAtLeast(0.0)?.times(factorTo100)

        var rank = if (isDrink) {
            when {
                sugarPer100 <= 1.0 -> 0 // A
                sugarPer100 <= 5.0 -> 1 // B
                sugarPer100 <= 10.0 -> 2 // C
                else -> 3 // D
            }
        } else {
            when {
                sugarPer100 <= 5.0 -> 0 // A
                sugarPer100 <= 12.5 -> 1 // B
                sugarPer100 <= 22.5 -> 2 // C
                else -> 3 // D
            }
        }

        val drivers = mutableListOf<String>()
        val unitLabel = if (isDrink) "100ml" else "100g"
        if (rank >= 2) {
            drivers.add(
                if (isEn) "sugar ${ShelfMathEngine.formatDecimal(sugarPer100)}g/$unitLabel"
                else "gula ${ShelfMathEngine.formatDecimal(sugarPer100)}g/$unitLabel"
            )
        }

        if (satFatPer100 != null) {
            val satRank = if (isDrink) {
                when {
                    satFatPer100 <= 0.7 -> 0
                    satFatPer100 <= 1.2 -> 1
                    satFatPer100 <= 2.8 -> 2
                    else -> 3
                }
            } else {
                when {
                    satFatPer100 <= 1.5 -> 0
                    satFatPer100 <= 3.0 -> 1
                    satFatPer100 <= 5.0 -> 2
                    else -> 3
                }
            }
            if (satRank > rank) {
                rank = satRank
            }
            if (satRank >= 2) {
                drivers.add(
                    if (isEn) "saturated fat ${ShelfMathEngine.formatDecimal(satFatPer100)}g/$unitLabel"
                    else "lemak jenuh ${ShelfMathEngine.formatDecimal(satFatPer100)}g/$unitLabel"
                )
            }
        }

        if (sodiumPer100 != null) {
            val sodRank = if (isDrink) {
                if (sodiumPer100 > 300.0) (rank + 1).coerceAtMost(3) else rank
            } else {
                when {
                    sodiumPer100 > 600.0 -> 3
                    sodiumPer100 > 300.0 -> maxOf(rank, 2)
                    else -> rank
                }
            }
            if (sodRank > rank) {
                rank = sodRank
            }
            if (sodiumPer100 > 300.0) {
                drivers.add(
                    if (isEn) "sodium ${sodiumPer100.toInt()}mg/$unitLabel"
                    else "natrium ${sodiumPer100.toInt()}mg/$unitLabel"
                )
            }
        }

        val finalGrade = when (rank) {
            0 -> NutritionGrade.A
            1 -> NutritionGrade.B
            2 -> NutritionGrade.C
            else -> NutritionGrade.D
        }

        val reason = when {
            drivers.isNotEmpty() -> if (isEn) "Driven by ${drivers.joinToString(", ")}." else "Dipengaruhi ${drivers.joinToString(", ")}."
            finalGrade == NutritionGrade.A -> if (isEn) {
                "Low sugar, saturated fat, and sodium per $unitLabel."
            } else {
                "Rendah gula, lemak jenuh, dan natrium per $unitLabel."
            }
            else -> if (isEn) {
                "Sugar level (${ShelfMathEngine.formatDecimal(sugarPer100)}g per $unitLabel) is moderate."
            } else {
                "Kadar gula ${ShelfMathEngine.formatDecimal(sugarPer100)}g per $unitLabel tergolong moderat."
            }
        }

        return NutritionGradeResult(grade = finalGrade, reason = reason)
    }
}
