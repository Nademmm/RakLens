package com.example.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.domain.NutritionGrade
import com.example.model.AllergenOption
import com.example.model.AppLanguage
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductFilter
import com.example.model.ProductSubCategory
import com.example.model.ShoppingGoal

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.EN }

@Composable
@ReadOnlyComposable
fun tr(en: String, id: String): String =
    if (LocalAppLanguage.current == AppLanguage.EN) en else id

object AppStrings {
    fun str(lang: AppLanguage, en: String, id: String): String =
        if (lang == AppLanguage.EN) en else id
    fun goalTitle(goal: ShoppingGoal, lang: AppLanguage): String = when (goal) {
        ShoppingGoal.PALING_HEMAT -> if (lang == AppLanguage.EN) "Best Value" else "Paling Hemat"
        ShoppingGoal.RENDAH_GULA -> if (lang == AppLanguage.EN) "Low Sugar" else "Rendah Gula"
        ShoppingGoal.TINGGI_PROTEIN -> if (lang == AppLanguage.EN) "High Protein" else "Tinggi Protein"
        ShoppingGoal.PILIHAN_CERDAS -> if (lang == AppLanguage.EN) "Smart Pick" else "Pilihan Cerdas"
    }

    fun goalWinnerBadge(goal: ShoppingGoal, isAllNonFood: Boolean, lang: AppLanguage): String =
        if (isAllNonFood && (goal == ShoppingGoal.RENDAH_GULA || goal == ShoppingGoal.TINGGI_PROTEIN)) {
            if (lang == AppLanguage.EN) "#1 BEST VALUE" else "#1 TERHEMAT"
        } else {
            when (goal) {
                ShoppingGoal.PALING_HEMAT -> if (lang == AppLanguage.EN) "#1 BEST VALUE" else "#1 TERHEMAT"
                ShoppingGoal.RENDAH_GULA -> if (lang == AppLanguage.EN) "#1 LOW SUGAR" else "#1 RENDAH GULA"
                ShoppingGoal.TINGGI_PROTEIN -> if (lang == AppLanguage.EN) "#1 HIGH PROTEIN" else "#1 TINGGI PROTEIN"
                ShoppingGoal.PILIHAN_CERDAS -> if (lang == AppLanguage.EN) "#1 SMART PICK" else "#1 PILIHAN CERDAS"
            }
        }

    fun filterLabel(filter: ProductFilter, lang: AppLanguage): String = when (filter) {
        ProductFilter.SEMUA -> if (lang == AppLanguage.EN) "All" else "Semua"
        ProductFilter.PROMO_JEBAKAN -> if (lang == AppLanguage.EN) "Promo Trap" else "Promo Jebakan"
        ProductFilter.RENDAH_GULA -> if (lang == AppLanguage.EN) "Low Sugar" else "Rendah Gula"
        ProductFilter.TERVERIFIKASI -> if (lang == AppLanguage.EN) "Verified Nutrition" else "Gizi Terverifikasi"
    }

    fun tabScan(lang: AppLanguage) = if (lang == AppLanguage.EN) "Scan Shelf" else "Scan Rak"
    fun tabHistory(lang: AppLanguage) = if (lang == AppLanguage.EN) "History" else "Riwayat"
    fun tabFavorites(lang: AppLanguage) = if (lang == AppLanguage.EN) "Favorites" else "Favorit"

    fun scanShelfBtn(lang: AppLanguage) = if (lang == AppLanguage.EN) "Scan Shelf" else "Scan Rak"
    fun galleryBtn(lang: AppLanguage) = if (lang == AppLanguage.EN) "Gallery" else "Galeri"
    fun trySampleTitle(lang: AppLanguage) =
        if (lang == AppLanguage.EN) "Try Live Sample Shelf (Real AI)" else "Coba Foto Rak Contoh (AI Asli)"
    fun sampleIdLabel(lang: AppLanguage) =
        if (lang == AppLanguage.EN) "Indonesian Drinks (Rp)" else "Minuman Lokal (Rp)"
    fun sampleGlobalLabel(lang: AppLanguage) =
        if (lang == AppLanguage.EN) "Global Mixed ($)" else "Supermarket Global ($)"

    fun productsCount(count: Int, lang: AppLanguage) =
        if (lang == AppLanguage.EN) "Products ($count)" else "Produk ($count)"
    fun cardsLabel(lang: AppLanguage) = if (lang == AppLanguage.EN) "Cards" else "Kartu"
    fun tableLabel(lang: AppLanguage) = if (lang == AppLanguage.EN) "Table" else "Tabel"
    fun compareTwoLabel(isCompare: Boolean, count: Int, lang: AppLanguage) =
        if (isCompare) {
            if (lang == AppLanguage.EN) "Cancel ($count/2)" else "Batal ($count/2)"
        } else {
            if (lang == AppLanguage.EN) "Compare 2" else "Bandingkan 2 Produk"
        }

    fun searchPlaceholder(lang: AppLanguage) =
        if (lang == AppLanguage.EN) "Search brand or variant on shelf..." else "Cari merek atau varian di rak ini..."

    fun heroBestPick(lang: AppLanguage) = if (lang == AppLanguage.EN) "Top Pick" else "Pilihan Terbaik"
    fun retryLabel(lang: AppLanguage) = if (lang == AppLanguage.EN) "Retry" else "Coba Lagi"
    fun newScanLabel(lang: AppLanguage) = if (lang == AppLanguage.EN) "New Scan" else "Scan Baru"
    fun promoTrapBadge(pct: Int, lang: AppLanguage) =
        if (lang == AppLanguage.EN) "Promo Trap +$pct%" else "Promo Jebakan +$pct%"
    fun overpricedBadge(pct: Int, lang: AppLanguage) =
        if (lang == AppLanguage.EN) "+$pct% pricier" else "+$pct% mahal"
    fun highSugarBadge(lang: AppLanguage) =
        if (lang == AppLanguage.EN) "High Sugar" else "Gula Tinggi"

    fun categoryLabel(category: ProductCategory, lang: AppLanguage): String = when (category) {
        ProductCategory.FOOD_BEVERAGE -> if (lang == AppLanguage.EN) "Food & Beverage" else "Makanan & Minuman"
        ProductCategory.NON_FOOD -> if (lang == AppLanguage.EN) "Non-Food" else "Non-Makanan"
    }

    fun subCategoryLabel(sub: ProductSubCategory, lang: AppLanguage): String = when (sub) {
        ProductSubCategory.BEVERAGE -> if (lang == AppLanguage.EN) "Beverage" else "Minuman"
        ProductSubCategory.DAIRY -> if (lang == AppLanguage.EN) "Dairy" else "Susu & Olahan"
        ProductSubCategory.SNACK -> if (lang == AppLanguage.EN) "Snack" else "Camilan"
        ProductSubCategory.NOODLE -> if (lang == AppLanguage.EN) "Noodles & Instant" else "Mi & Instan"
        ProductSubCategory.PANTRY -> if (lang == AppLanguage.EN) "Pantry" else "Bahan Masak"
        ProductSubCategory.SKINCARE -> if (lang == AppLanguage.EN) "Skincare" else "Skincare"
        ProductSubCategory.HAIR_BODY -> if (lang == AppLanguage.EN) "Hair & Body Care" else "Perawatan Tubuh & Rambut"
        ProductSubCategory.ORAL_CARE -> if (lang == AppLanguage.EN) "Oral Care" else "Perawatan Gigi"
        ProductSubCategory.LAUNDRY_CLEANING -> if (lang == AppLanguage.EN) "Laundry & Cleaning" else "Deterjen & Kebersihan"
        ProductSubCategory.TISSUE_HYGIENE -> if (lang == AppLanguage.EN) "Tissue & Hygiene" else "Tisu & Kebersihan Diri"
        ProductSubCategory.BABY_DIAPERS -> if (lang == AppLanguage.EN) "Baby & Diapers" else "Bayi & Popok"
        ProductSubCategory.PET_FOOD -> if (lang == AppLanguage.EN) "Pet Food" else "Makanan Hewan"
        ProductSubCategory.HOUSEHOLD -> if (lang == AppLanguage.EN) "Household" else "Rumah Tangga"
        ProductSubCategory.OTHER -> if (lang == AppLanguage.EN) "Other" else "Lainnya"
    }

    fun nutritionSourceLabel(source: NutritionSource, lang: AppLanguage): String = when (source) {
        NutritionSource.CLOUD_CATALOG -> if (lang == AppLanguage.EN) "Verified Catalog (BPOM/Global)" else "Katalog Resmi BPOM"
        NutritionSource.SCANNED_LABEL -> if (lang == AppLanguage.EN) "Scanned Nutrition Label" else "Foto Tabel Gizi"
        NutritionSource.OPEN_FOOD_FACTS -> "Open Food Facts"
        NutritionSource.AI_ESTIMATE -> if (lang == AppLanguage.EN) "AI Estimate" else "Estimasi AI"
        NutritionSource.NOT_APPLICABLE -> if (lang == AppLanguage.EN) "Not Applicable" else "Tidak Berlaku"
    }

    fun gradeShortTitle(grade: NutritionGrade, lang: AppLanguage): String = when (grade) {
        NutritionGrade.A -> if (lang == AppLanguage.EN) "Grade A (Very Healthy)" else "GGL A • Sangat Baik"
        NutritionGrade.B -> if (lang == AppLanguage.EN) "Grade B (Good)" else "GGL B • Baik"
        NutritionGrade.C -> if (lang == AppLanguage.EN) "Grade C (Moderate)" else "GGL C • Sedang"
        NutritionGrade.D -> if (lang == AppLanguage.EN) "Grade D (Limit Intake)" else "GGL D • Batasi"
        NutritionGrade.UNVERIFIED -> if (lang == AppLanguage.EN) "Not Rated Yet" else "Belum Dinilai"
        NutritionGrade.NOT_APPLICABLE -> if (lang == AppLanguage.EN) "Non-Food" else "Non-Makanan"
    }

    fun allergenLabel(allergen: AllergenOption, lang: AppLanguage): String = when (allergen) {
        AllergenOption.MILK -> if (lang == AppLanguage.EN) "Milk / Lactose" else "Susu / Laktosa"
        AllergenOption.NUTS -> if (lang == AppLanguage.EN) "Nuts / Peanuts" else "Kacang"
        AllergenOption.SOY -> if (lang == AppLanguage.EN) "Soy" else "Kedelai"
        AllergenOption.GLUTEN -> if (lang == AppLanguage.EN) "Wheat / Gluten" else "Gluten / Gandum"
        AllergenOption.EGG -> if (lang == AppLanguage.EN) "Egg" else "Telur"
        AllergenOption.CAFFEINE -> if (lang == AppLanguage.EN) "Caffeine" else "Kafein"
        AllergenOption.ARTIFICIAL_SWEETENER -> if (lang == AppLanguage.EN) "Artificial Sweeteners" else "Pemanis Buatan"
    }
}
