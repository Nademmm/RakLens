package com.example

import com.example.data.AiProviderConfig
import com.example.data.OpenAiCompatibleVisionClient
import com.example.data.ShelfScannerRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenAiCompatibleVisionClientTest {

    @Test
    fun extractAssistantContent_handlesStringAndArrayParts() {
        val stringResp = """
            {"choices":[{"message":{"content":"{\"products\":[]}"}}]}
        """.trimIndent()
        assertEquals(
            """{"products":[]}""",
            OpenAiCompatibleVisionClient.extractAssistantContentFromChatCompletion(stringResp)
        )

        val arrayResp = """
            {"choices":[{"message":{"content":[{"type":"text","text":"{\"shelf_summary\":\"ok\","},{"type":"text","text":"\"products\":[]}"}]}}]}
        """.trimIndent()
        assertEquals(
            """{"shelf_summary":"ok","products":[]}""",
            OpenAiCompatibleVisionClient.extractAssistantContentFromChatCompletion(arrayResp)
        )
    }

    @Test
    fun stripMarkdownFences_unwrapsJsonCodeBlocks() {
        val fenced = "```json\n{\"products\": []}\n```"
        assertEquals("{\"products\": []}", OpenAiCompatibleVisionClient.stripMarkdownFences(fenced))
        assertEquals("{\"ok\":true}", OpenAiCompatibleVisionClient.stripMarkdownFences("{\"ok\":true}"))
    }

    @Test
    fun parseRetryAfterSeconds_handlesNumbersAndInvalid() {
        assertEquals(120L, OpenAiCompatibleVisionClient.parseRetryAfterSeconds("120"))
        assertEquals(45L, OpenAiCompatibleVisionClient.parseRetryAfterSeconds("45.8"))
        assertNull(OpenAiCompatibleVisionClient.parseRetryAfterSeconds(null))
        assertNull(OpenAiCompatibleVisionClient.parseRetryAfterSeconds(""))
    }

    @Test
    fun maskApiKey_hidesMiddleCharacters() {
        assertEquals("gsk_••••wxyz", AiProviderConfig.maskApiKey("gsk_1234567890wxyz"))
        assertEquals("••••", AiProviderConfig.maskApiKey("short"))
        assertEquals("", AiProviderConfig.maskApiKey("   "))
    }

    @Test
    fun parseKeyPool_splitsTrimsAndDeduplicates() {
        val parsed = AiProviderConfig.parseKeyPool(" key_one , key_two;\nkey_one\n\"key_three\" ")
        assertEquals(listOf("key_one", "key_two", "key_three"), parsed)
    }

    @Test
    fun parseRawProductsFromJson_autoScalesNormalizedZeroToOneBoxes() {
        val repo = ShelfScannerRepository()
        val json = """
            {
              "shelf_summary": "External VLM float box test",
              "skipped_obscured_count": 0,
              "products": [
                {
                  "id": "p1",
                  "brand": "Ultra Milk",
                  "name": "Ultra Milk Full Cream 250ml",
                  "product_category": "food_beverage",
                  "price_idr": 6500,
                  "price_evidence": "Rp 6.500",
                  "is_price_estimated": false,
                  "net_content_value": 250,
                  "net_content_unit": "ml",
                  "sugar_g_per_pack": 12,
                  "protein_g_per_pack": 8,
                  "calories_kcal_per_pack": 150,
                  "box_2d": [0.15, 0.2, 0.55, 0.45]
                }
              ]
            }
        """.trimIndent()
        val parsed = repo.parseRawProductsFromJson(json)
        assertEquals(1, parsed.rawProducts.size)
        val box = parsed.rawProducts.first().box2d
        assertEquals(150, box.ymin)
        assertEquals(200, box.xmin)
        assertEquals(550, box.ymax)
        assertEquals(450, box.xmax)
    }

    @Test
    fun recordTimeoutAndMaybeCooldown_triggersAfterTwoConsecutiveTimeouts() {
        val repo = ShelfScannerRepository()
        assertFalse(repo.recordTimeoutAndMaybeCooldown("gemini-helium", nowMs = 10_000L))
        assertFalse(repo.isModelOnCooldown("gemini-helium", nowMs = 20_000L))
        assertTrue(repo.recordTimeoutAndMaybeCooldown("gemini-helium", nowMs = 60_000L))
        assertTrue(repo.isModelOnCooldown("gemini-helium", nowMs = 120_000L))
    }
}
