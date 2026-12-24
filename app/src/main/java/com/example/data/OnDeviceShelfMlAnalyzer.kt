package com.example.data

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.example.model.BoundingBox
import com.example.model.NutritionDetails
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "OnDeviceShelfMl"

data class PhotoQualityReport(
    val sharpnessScore: Double,
    val brightnessMean: Double,
    val isBlurry: Boolean,
    val isTooDark: Boolean,
    val isOverexposed: Boolean,
    val adviceText: String?
) {
    val hasWarning: Boolean get() = adviceText != null
}

data class OcrTextHint(
    val text: String,
    val box2d: BoundingBox,
    val isPriceOrPromo: Boolean
)

data class ShelfOcrHints(
    val priceHints: List<OcrTextHint> = emptyList(),
    val productHints: List<OcrTextHint> = emptyList()
) {
    val isEmpty: Boolean get() = priceHints.isEmpty() && productHints.isEmpty()

    /**
     * Compact, token-efficient spatial text summary injected into Gemini prompts so distant
     * shelf price tags and small lower-row brand logos read sharply on-device are not missed.
     */
    fun buildPromptHintBlock(maxPrices: Int = 18, maxProducts: Int = 22): String {
        if (isEmpty) return ""
        return buildString {
            appendLine("PETUNJUK OCR LOKAL (teks terbaca tajam di foto resolusi penuh, format \"teks\"@[ymin,xmin,ymax,xmax]):")
            if (priceHints.isNotEmpty()) {
                val prices = priceHints.take(maxPrices).joinToString("; ") { h ->
                    "\"${h.text}\"@[${h.box2d.ymin},${h.box2d.xmin},${h.box2d.ymax},${h.box2d.xmax}]"
                }
                appendLine("- Harga/Promo OCR: $prices")
            }
            if (productHints.isNotEmpty()) {
                val labels = productHints.take(maxProducts).joinToString("; ") { h ->
                    "\"${h.text}\"@[${h.box2d.ymin},${h.box2d.xmin},${h.box2d.ymax},${h.box2d.xmax}]"
                }
                appendLine("- Teks Kemasan OCR: $labels")
            }
            append("Gunakan petunjuk OCR di atas untuk mencocokkan harga tag dan memastikan merek di rak tepi/bawah tidak terlewat.")
        }
    }
}

/**
 * On-device ML & Computer Vision helper (100% offline, zero API quota, zero billing):
 * 1. Fast image quality check (brightness & Laplacian sharpness variance) before AI scan.
 * 2. Bundled ML Kit Text Recognition (Latin) to read crisp 1920px shelf price tags & packaging text.
 * 3. Deterministic Indonesian BPOM Nutrition Label parser from ML Kit OCR as offline fallback.
 */
object OnDeviceShelfMlAnalyzer {

    private val priceOrPromoRegex = Regex(
        """(?:rp\.?\s*\d|us\$\s*\d|s\$\s*\d|[\$€£¥]\s*\d|\d\s*€|\b\d{1,3}[.,]\d{3}\b|\b\d{1,4}\.\d{2}\b|\bdiskon\b|\bhemat\b|\bpromo\b|\bspecial\b|\bbeli\s*\d|\bgratis\b|\bmember\b|\btebus\b|\btambah\s*rp|\bsave\b|\bbogo\b|\bbuy\s*\d|\boff\b|\d+\s*%)""",
        RegexOption.IGNORE_CASE
    )
    private val alphaWordRegex = Regex("""[a-zA-Z]{3,}""")
    private val netSizeRegex = Regex("""\b\d+(?:[.,]\d+)?\s*(?:fl\s*\.?\s*oz|oz|lb|lbs|ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|roll|rolls?|gulung|pcs|ct)\b""", RegexOption.IGNORE_CASE)

    /**
     * Evaluates photo brightness and focus sharpness using a fast downsampled grayscale pass
     * (~10-15ms on device). Works cleanly in both production and JVM Robolectric unit tests.
     */
    suspend fun assessPhotoQuality(bitmap: Bitmap): PhotoQualityReport = withContext(Dispatchers.Default) {
        val maxDim = 160
        val largest = max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val sample = if (largest > maxDim) {
            val scale = maxDim.toFloat() / largest.toFloat()
            val w = (bitmap.width * scale).roundToInt().coerceAtLeast(4)
            val h = (bitmap.height * scale).roundToInt().coerceAtLeast(4)
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        try {
            val w = sample.width
            val h = sample.height
            val pixels = IntArray(w * h)
            sample.getPixels(pixels, 0, w, 0, 0, w, h)

            val gray = DoubleArray(w * h)
            var sumLuma = 0.0
            for (i in pixels.indices) {
                val p = pixels[i]
                val luma = 0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p)
                gray[i] = luma
                sumLuma += luma
            }
            val meanLuma = sumLuma / pixels.size.coerceAtLeast(1)

            // Discrete 4-neighbor Laplacian variance for sharpness measurement
            var lapSum = 0.0
            var lapSqSum = 0.0
            var count = 0
            for (y in 1 until (h - 1)) {
                val row = y * w
                for (x in 1 until (w - 1)) {
                    val idx = row + x
                    val lap = (4.0 * gray[idx]) - gray[idx - 1] - gray[idx + 1] - gray[idx - w] - gray[idx + w]
                    lapSum += lap
                    lapSqSum += lap * lap
                    count++
                }
            }

            val sharpnessVar = if (count > 0) {
                val meanLap = lapSum / count
                (lapSqSum / count) - (meanLap * meanLap)
            } else {
                100.0
            }

            val isTooDark = meanLuma < 48.0
            val isOverexposed = meanLuma > 228.0
            val isBlurry = sharpnessVar < 45.0 && !isTooDark && !isOverexposed

            val advice = when {
                isTooDark -> "Foto terlihat cukup gelap. Dekati rak atau nyalakan cahaya agar merek dan harga terbaca lebih akurat."
                isOverexposed -> "Foto terlihat terlalu silau. Ubah sedikit sudut kamera untuk mengurangi pantulan lampu rak."
                isBlurry -> "Foto terlihat agak buram. Tahan kamera 1 detik agar tulisan merek dan harga lebih tajam."
                else -> null
            }

            PhotoQualityReport(
                sharpnessScore = (sharpnessVar * 10.0).roundToInt() / 10.0,
                brightnessMean = (meanLuma * 10.0).roundToInt() / 10.0,
                isBlurry = isBlurry,
                isTooDark = isTooDark,
                isOverexposed = isOverexposed,
                adviceText = advice
            )
        } finally {
            if (sample !== bitmap && !sample.isRecycled) {
                sample.recycle()
            }
        }
    }

    /**
     * Runs bundled on-device ML Kit Latin Text Recognition on the full-resolution shelf photo.
     * Returns empty hints gracefully on timeout or non-Android/Robolectric environments.
     */
    suspend fun extractShelfOcrHints(bitmap: Bitmap): ShelfOcrHints = withContext(Dispatchers.Default) {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val result = withTimeoutOrNull(3_000L) {
            try {
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    val image = InputImage.fromBitmap(bitmap, 0)
                    recognizer.process(image).await()
                } finally {
                    recognizer.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "On-device ML Kit OCR unavailable/skipped: ${t.message}")
                null
            }
        } ?: return@withContext ShelfOcrHints()

        val prices = mutableListOf<OcrTextHint>()
        val products = mutableListOf<OcrTextHint>()
        val seenKeys = mutableSetOf<String>()

        for (block in result.textBlocks) {
            for (line in block.lines) {
                val clean = line.text.trim().replace(Regex("\\s+"), " ").take(42)
                if (clean.length < 2) continue
                val rect = line.boundingBox ?: continue

                val ymin = ((rect.top.toFloat() / h) * 1000f).roundToInt().coerceIn(0, 1000)
                val xmin = ((rect.left.toFloat() / w) * 1000f).roundToInt().coerceIn(0, 1000)
                val ymax = ((rect.bottom.toFloat() / h) * 1000f).roundToInt().coerceIn(0, 1000)
                val xmax = ((rect.right.toFloat() / w) * 1000f).roundToInt().coerceIn(0, 1000)
                if (xmax <= xmin || ymax <= ymin) continue

                val dedupKey = "${clean.lowercase()}@${ymin / 30}_${xmin / 30}"
                if (!seenKeys.add(dedupKey)) continue

                val box = BoundingBox(ymin = ymin, xmin = xmin, ymax = ymax, xmax = xmax)
                val isPrice = priceOrPromoRegex.containsMatchIn(clean)
                if (isPrice) {
                    prices.add(OcrTextHint(text = clean, box2d = box, isPriceOrPromo = true))
                } else if (alphaWordRegex.containsMatchIn(clean) || netSizeRegex.containsMatchIn(clean)) {
                    products.add(OcrTextHint(text = clean, box2d = box, isPriceOrPromo = false))
                }
            }
        }

        // Sort top-to-bottom, left-to-right so Gemini sees spatial shelf rows in reading order
        val rowComparator = compareBy<OcrTextHint>({ it.box2d.ymin / 80 }, { it.box2d.xmin })
        val sortedPrices = prices.sortedWith(rowComparator)
        val sortedProducts = products.sortedWith(rowComparator)
        Log.i(TAG, "ML Kit OCR extracted ${sortedPrices.size} price/promo hints and ${sortedProducts.size} packaging label hints")

        ShelfOcrHints(
            priceHints = sortedPrices,
            productHints = sortedProducts
        )
    }

    /**
     * On-device offline fallback for Back-of-Pack BPOM Nutrition Label scanning using ML Kit OCR.
     * Used when Gemini API is overloaded/offline so users can still verify labels with zero quota.
     */
    suspend fun scanNutritionLabelOnDevice(bitmap: Bitmap): ScannedNutritionLabel? = withContext(Dispatchers.Default) {
        val rawText = withTimeoutOrNull(2_000L) {
            try {
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text
                } finally {
                    recognizer.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "On-device label OCR skipped: ${t.message}")
                null
            }
        } ?: return@withContext null

        parseNutritionLabelFromOcrText(rawText)
    }

    /**
     * Deterministic Indonesian BPOM Informasi Nilai Gizi parser from raw OCR text.
     * Returns null unless both energy AND (sugar or protein) are clearly parsed with realistic bounds.
     */
    internal fun parseNutritionLabelFromOcrText(rawText: String): ScannedNutritionLabel? {
        val normalized = rawText.replace('\r', '\n').trim()
        if (normalized.length < 20) return null

        val servingSizeText = Regex(
            """(?:takaran\s*saji|serving\s*size)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?\s*(?:ml|g|gr|gram|buah|pcs|sendok))""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.groupValues?.get(1)?.trim()

        val servingsAfter = Regex(
            """(?:sajian\s*per\s*kemasan|servings?\s*per\s*(?:pack|container))\s*[:.]?\s*(?:sekitar\s*|±\s*)?([0-9]+(?:[.,][0-9]+)?)""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.groupValues?.get(1)
        val servingsBefore = Regex(
            """([0-9]+(?:[.,][0-9]+)?)\s*(?:sajian\s*per\s*kemasan|servings?\s*per\s*(?:pack|container))""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.groupValues?.get(1)
        val servingsPerPack = (servingsAfter ?: servingsBefore)
            ?.replace(',', '.')
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.5..50.0 } ?: 1.0

        val kcalServing = extractMetric(
            normalized,
            """(?:energi\s*total|energy|kalori|calories)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*(?:kkal|kcal|kal)?"""
        )
        val sugarServing = extractMetric(
            normalized,
            """(?:gula|sugars?)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*g\b"""
        )
        val proteinServing = extractMetric(
            normalized,
            """(?:protein)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*g\b"""
        )

        if (kcalServing == null || (sugarServing == null && proteinServing == null)) return null
        if (kcalServing > 1500.0 || (sugarServing ?: 0.0) > 150.0 || (proteinServing ?: 0.0) > 120.0) return null

        val fatServing = extractMetric(normalized, """(?:lemak\s*total|total\s*fat)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*g\b""")
        val satFatServing = extractMetric(normalized, """(?:lemak\s*jenuh|saturated\s*fat)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*g\b""")
        val carbsServing = extractMetric(normalized, """(?:karbohidrat\s*total|total\s*carb(?:ohydrate)?s?)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*g\b""")
        val fiberServing = extractMetric(normalized, """(?:serat\s*pangan|dietary\s*fiber)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*g\b""")
        val sodiumServing = extractMetric(normalized, """(?:natrium|garam|sodium)\s*[:.]?\s*([0-9]+(?:[.,][0-9]+)?)\s*mg\b""")

        val ingredients = Regex(
            """(?:komposisi|ingredients)\s*[:.]?\s*(.{10,800})""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(normalized)?.groupValues?.get(1)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(800)

        fun scale1(v: Double?): Double? = v?.let { ((it * servingsPerPack) * 10.0).roundToInt() / 10.0 }
        fun scale0(v: Double?): Double? = v?.let { (it * servingsPerPack).roundToInt().toDouble() }

        return ScannedNutritionLabel(
            sugarGPerPack = scale1(sugarServing) ?: 0.0,
            proteinGPerPack = scale1(proteinServing) ?: 0.0,
            caloriesKcalPerPack = scale0(kcalServing) ?: 0.0,
            details = NutritionDetails(
                fatGPerPack = scale1(fatServing),
                saturatedFatGPerPack = scale1(satFatServing),
                carbsGPerPack = scale1(carbsServing),
                sodiumMgPerPack = scale0(sodiumServing),
                fiberGPerPack = scale1(fiberServing),
                servingSizeText = servingSizeText,
                servingsPerPack = ((servingsPerPack * 10.0).roundToInt() / 10.0),
                ingredientsText = ingredients,
                sourceNote = "Dibaca langsung dari label kemasan dengan ML Kit OCR offline"
            )
        )
    }

    private fun extractMetric(text: String, pattern: String): Double? {
        val m = Regex(pattern, RegexOption.IGNORE_CASE).find(text) ?: return null
        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return if (v.isFinite() && v >= 0.0) v else null
    }
}
