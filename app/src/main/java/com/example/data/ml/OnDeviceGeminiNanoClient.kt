package com.example.data.ml

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "GeminiNanoClient"

enum class GeminiNanoAvailability(val displayLabel: String) {
    AVAILABLE("Tersedia & Siap (Gratis On-Device)"),
    DOWNLOADABLE("Didukung (Menunggu Unduh AICore)"),
    UNAVAILABLE("Tidak Didukung di Perangkat Ini")
}

/**
 * Phase 4: Optional zero-quota on-device multimodal tier via ML Kit GenAI Prompt API (Gemini Nano).
 * Gracefully checks hardware AICore status and falls back seamlessly to Cloud Gemini when unavailable.
 */
class OnDeviceGeminiNanoClient {

    suspend fun checkAvailability(): GeminiNanoAvailability {
        return withTimeoutOrNull(1_500L) {
            try {
                val client = Generation.getClient()
                try {
                    when (client.checkStatus()) {
                        FeatureStatus.AVAILABLE -> GeminiNanoAvailability.AVAILABLE
                        FeatureStatus.DOWNLOADABLE -> GeminiNanoAvailability.DOWNLOADABLE
                        else -> GeminiNanoAvailability.UNAVAILABLE
                    }
                } finally {
                    client.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.d(TAG, "Gemini Nano unavailable on this device/runtime: ${t.message}")
                GeminiNanoAvailability.UNAVAILABLE
            }
        } ?: GeminiNanoAvailability.UNAVAILABLE
    }

    /**
     * Attempts to identify a single cropped retail package locally on-device using Gemini Nano.
     * Returns raw JSON string matching the single-product object schema, or null if unsupported/failed.
     */
    suspend fun identifySingleProductCrop(
        cropBitmap: Bitmap,
        ocrHintInBox: String = ""
    ): String? {
        return withTimeoutOrNull(8_000L) {
            try {
                val client = Generation.getClient()
                try {
                    if (client.checkStatus() != FeatureStatus.AVAILABLE) return@withTimeoutOrNull null
                    val hintClause = if (ocrHintInBox.isNotBlank()) {
                        "\nTeks OCR lokal di kemasan: $ocrHintInBox"
                    } else {
                        ""
                    }
                    val prompt = """
                        Identifikasi 1 produk ritel Indonesia pada potongan foto ini.
                        Kembalikan HANYA 1 objek JSON valid tanpa markdown:
                        {"brand":"...","name":"Merek Varian Ukuran","product_category":"food_beverage atau non_food","net_content_value":250,"net_content_unit":"ml atau g atau pcs","sugar_g_per_pack":0,"protein_g_per_pack":0,"calories_kcal_per_pack":0,"short_insight":"maks 4 kata"}
                        Jika tidak bisa dikenali, kembalikan {"brand":"","name":""}.$hintClause
                    """.trimIndent()

                    val request = generateContentRequest(ImagePart(cropBitmap), TextPart(prompt)) {
                        temperature = 0.1f
                    }
                    val response = client.generateContent(request)
                    val text = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                    text.takeIf { it.contains("{") && it.contains("}") }
                } finally {
                    client.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Gemini Nano crop identification skipped: ${t.message}")
                null
            }
        }
    }
}
