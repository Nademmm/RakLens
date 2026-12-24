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
    val displayLabel: String
) {
    IDR("IDR", "Rp", 0, "IDR (Rp)"),
    USD("USD", "$", 2, "USD ($)"),
    EUR("EUR", "€", 2, "EUR (€)"),
    GBP("GBP", "£", 2, "GBP (£)"),
    SGD("SGD", "S$", 2, "SGD (S$)"),
    JPY("JPY", "¥", 0, "JPY (¥)");

    companion object {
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
