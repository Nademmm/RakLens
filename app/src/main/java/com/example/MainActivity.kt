package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.appcheck.configureAppCheck
import com.example.model.AllergenOption
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.model.RetailCurrency
import com.example.ui.RakLensApp
import com.example.ui.theme.RakLensTheme

private const val THEME_PREFS = "raklens_prefs"
private const val KEY_DARK_MODE = "dark_mode_enabled"
private const val KEY_APP_LANGUAGE = "app_language"
private const val KEY_CURRENCY_OVERRIDE = "currency_override"
private const val KEY_DAILY_SUGAR_LIMIT = "daily_sugar_limit_g"
private const val KEY_AVOIDED_ALLERGENS = "avoided_allergens"
private const val KEY_SHOPPING_BUDGET = "shopping_budget_idr"
private const val KEY_ONBOARDING_SEEN = "onboarding_seen_v1"
private const val KEY_SHARE_VISUAL_EMBEDDINGS = "share_visual_embeddings_opt_in"

const val ACTION_SHORTCUT_SCAN_SHELF = "com.aistudio.raklens.ACTION_SCAN_SHELF"
const val ACTION_SHORTCUT_SCAN_BARCODE = "com.aistudio.raklens.ACTION_SCAN_BARCODE"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val prefs = getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
        val initialDark = prefs.getBoolean(KEY_DARK_MODE, false)
        val initialLang = AppLanguage.fromCode(prefs.getString(KEY_APP_LANGUAGE, "en"))
        val initialCurrency = RetailCurrency.fromCodeOrSymbol(prefs.getString(KEY_CURRENCY_OVERRIDE, null))
        val initialSugarLimit = prefs.getInt(KEY_DAILY_SUGAR_LIMIT, 50).coerceIn(25, 50)
        val initialAllergenIds = prefs.getStringSet(KEY_AVOIDED_ALLERGENS, emptySet()).orEmpty()
        val initialDietPrefs = DietPreferences(
            dailySugarLimitG = initialSugarLimit,
            avoidedAllergens = AllergenOption.entries.filter { it.id in initialAllergenIds }.toSet()
        )
        val initialBudget = prefs.getFloat(KEY_SHOPPING_BUDGET, 0f).toDouble()
        val initialShowOnboarding = !prefs.getBoolean(KEY_ONBOARDING_SEEN, false)
        val initialShareVisualEmbeddings = prefs.getBoolean(KEY_SHARE_VISUAL_EMBEDDINGS, false)
        val launchShortcutAction = intent?.action?.takeIf {
            it == ACTION_SHORTCUT_SCAN_SHELF || it == ACTION_SHORTCUT_SCAN_BARCODE
        }

        setContent {
            var darkTheme by remember { mutableStateOf(initialDark) }
            var appLanguage by remember { mutableStateOf(initialLang) }
            var currencyOverride by remember { mutableStateOf(initialCurrency) }
            var dietPreferences by remember { mutableStateOf(initialDietPrefs) }
            var shoppingBudgetIdr by remember { mutableDoubleStateOf(initialBudget) }
            var showOnboarding by remember { mutableStateOf(initialShowOnboarding) }
            var shareVisualEmbeddings by remember { mutableStateOf(initialShareVisualEmbeddings) }

            RakLensTheme(darkTheme = darkTheme) {
                RakLensApp(
                    darkTheme = darkTheme,
                    onToggleDarkTheme = { enabled ->
                        darkTheme = enabled
                        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
                    },
                    appLanguage = appLanguage,
                    onChangeLanguage = { lang ->
                        appLanguage = lang
                        prefs.edit().putString(KEY_APP_LANGUAGE, lang.code).apply()
                    },
                    currencyOverride = currencyOverride,
                    onChangeCurrencyOverride = { cur ->
                        currencyOverride = cur
                        prefs.edit().putString(KEY_CURRENCY_OVERRIDE, cur?.code).apply()
                    },
                    dietPreferences = dietPreferences,
                    onUpdateDietPreferences = { updated ->
                        dietPreferences = updated
                        prefs.edit()
                            .putInt(KEY_DAILY_SUGAR_LIMIT, updated.dailySugarLimitG)
                            .putStringSet(
                                KEY_AVOIDED_ALLERGENS,
                                updated.avoidedAllergens.map { it.id }.toSet()
                            )
                            .apply()
                    },
                    shoppingBudgetIdr = shoppingBudgetIdr,
                    onUpdateShoppingBudget = { budget ->
                        val safe = budget.coerceAtLeast(0.0)
                        shoppingBudgetIdr = safe
                        prefs.edit().putFloat(KEY_SHOPPING_BUDGET, safe.toFloat()).apply()
                    },
                    showOnboarding = showOnboarding,
                    onDismissOnboarding = {
                        showOnboarding = false
                        prefs.edit().putBoolean(KEY_ONBOARDING_SEEN, true).apply()
                    },
                    shareVisualEmbeddingsOptIn = shareVisualEmbeddings,
                    onToggleShareVisualEmbeddings = { optIn ->
                        shareVisualEmbeddings = optIn
                        prefs.edit().putBoolean(KEY_SHARE_VISUAL_EMBEDDINGS, optIn).apply()
                    },
                    initialShortcutAction = launchShortcutAction
                )
            }
        }
    }
}
