package com.example.model

import java.util.Locale

enum class AppLanguage(val code: String, val label: String) {
    EN("en", "EN"),
    ID("id", "ID");

    companion object {
        fun fromCode(raw: String?): AppLanguage = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "id", "in" -> ID
            else -> EN
        }
    }
}

enum class RetailCurrency(
    val code: String,
    val symbol: String,
    val decimals: Int,
    val displayLabel: String,
    val idrPerUnit: Double
) {
    IDR("IDR", "Rp", 0, "IDR (Rp)", 1.0),
    USD("USD", "$", 2, "USD ($)", 16_000.0),
    EUR("EUR", "€", 2, "EUR (€)", 17_200.0),
    GBP("GBP", "£", 2, "GBP (£)", 20_200.0),
    SGD("SGD", "S$", 2, "SGD (S$)", 11_900.0),
    JPY("JPY", "¥", 0, "JPY (¥)", 105.0);

    companion object {
        fun convert(amount: Double, from: RetailCurrency, to: RetailCurrency): Double {
            if (!amount.isFinite() || amount <= 0.0 || from == to) return amount
            val inIdr = amount * from.idrPerUnit
            val converted = inIdr / to.idrPerUnit
            return if (to.decimals == 0) {
                kotlin.math.round(converted).coerceAtLeast(1.0)
            } else {
                kotlin.math.round(converted * 100.0) / 100.0
            }
        }

        fun fromCodeOrSymbol(raw: String?): RetailCurrency? {
            val clean = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            if (clean.isBlank()) return null
            return when {
                clean == "IDR" || clean.startsWith("RP") -> IDR
                clean == "SGD" || clean.startsWith("S$") -> SGD
                clean == "USD" || clean.startsWith("US$") || clean == "$" -> USD
                clean == "EUR" || clean == "€" -> EUR
                clean == "GBP" || clean == "£" -> GBP
                clean == "JPY" || clean == "¥" -> JPY
                else -> entries.firstOrNull { it.code == clean }
            }
        }

        fun detectFromText(text: String): RetailCurrency? {
            if (text.isBlank()) return null
            return when {
                Regex("""\bRP\.?\s*\d""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> IDR
                Regex("""S\$\s*\d""").containsMatchIn(text) -> SGD
                Regex("""€\s*\d|\d\s*€|\bEUR\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> EUR
                Regex("""£\s*\d|\bGBP\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> GBP
                Regex("""¥\s*\d|\bJPY\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> JPY
                Regex("""\$\s*\d|\bUSD\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> USD
                else -> null
            }
        }
    }
}
