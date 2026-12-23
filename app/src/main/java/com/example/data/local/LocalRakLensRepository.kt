package com.example.data.local

import com.example.domain.ShelfMathEngine
import com.example.model.FavoriteProductEntity
import com.example.model.NetUnit
import com.example.model.ProductCategory
import com.example.model.RankedProduct
import com.example.model.ScanHistoryEntity
import com.example.model.ScanHistoryItem
import com.example.model.ShelfAnalysisResult
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Local Room-backed persistence for Guest Mode History & Favorites, Offline Scan Queue,
 * Daily Sugar Diary, and Verified Price History per Store (100% offline & zero billing).
 */
class LocalRakLensRepository(
    private val dao: RakLensDao
) {

    fun observeScanHistory(): Flow<List<ScanHistoryEntity>> =
        dao.observeScanHistory().map { rows -> rows.map { it.toDomain() } }

    suspend fun saveScanHistory(
        analysis: ShelfAnalysisResult,
        storeName: String = ""
    ): String {
        val winner = analysis.winner
        val id = "local_scan_${UUID.randomUUID().toString().take(12)}"
        val summaryItems = analysis.rankedProducts.take(20).map { r ->
            ScanHistoryItem(
                name = r.product.name,
                priceIdr = r.product.priceIdr,
                netContentValue = r.product.netContentValue,
                netContentUnit = r.product.netContentUnit.symbol,
                pricePer100Unit = r.pricePer100Unit,
                sugarGPerPack = r.product.sugarGPerPack,
                proteinGPerPack = r.product.proteinGPerPack,
                caloriesKcalPerPack = r.product.caloriesKcalPerPack,
                shortInsight = r.product.shortInsight,
                category = r.product.category.name
            )
        }
        val row = LocalScanHistoryRow(
            id = id,
            goalName = analysis.goal.name,
            shelfSummary = analysis.aiShelfSummary.ifBlank { analysis.heroReasonDetail },
            winnerName = winner?.product?.name.orEmpty(),
            winnerPricePer100 = winner?.pricePer100Unit ?: 0.0,
            winnerUnit = winner?.product?.netContentUnit?.symbol ?: "ml",
            heroSavingsBadge = analysis.heroSavingsBadge,
            itemCount = analysis.rankedProducts.size,
            fakePromoCount = analysis.fakePromoCount,
            highSugarCount = analysis.highSugarCount,
            summaryItemsJson = encodeSummaryItems(summaryItems),
            storeName = storeName.trim(),
            createdAtMillis = System.currentTimeMillis()
        )
        dao.insertScanHistory(row)
        return id
    }

    suspend fun deleteScanHistory(scanId: String) = dao.deleteScanHistory(scanId)

    suspend fun updateScanHistory(
        existing: ScanHistoryEntity,
        updatedAnalysis: ShelfAnalysisResult
    ) {
        val winner = updatedAnalysis.winner
        val summaryItems = updatedAnalysis.rankedProducts.take(20).map { r ->
            ScanHistoryItem(
                name = r.product.name,
                priceIdr = r.product.priceIdr,
                netContentValue = r.product.netContentValue,
                netContentUnit = r.product.netContentUnit.symbol,
                pricePer100Unit = r.pricePer100Unit,
                sugarGPerPack = r.product.sugarGPerPack,
                proteinGPerPack = r.product.proteinGPerPack,
                caloriesKcalPerPack = r.product.caloriesKcalPerPack,
                shortInsight = r.product.shortInsight,
                category = r.product.category.name
            )
        }
        val preservedMillis = existing.createdAt?.toDate()?.time ?: System.currentTimeMillis()
        val row = LocalScanHistoryRow(
            id = existing.id,
            goalName = updatedAnalysis.goal.name,
            shelfSummary = updatedAnalysis.aiShelfSummary.ifBlank { existing.shelfSummary },
            winnerName = winner?.product?.name.orEmpty(),
            winnerPricePer100 = winner?.pricePer100Unit ?: 0.0,
            winnerUnit = winner?.product?.netContentUnit?.symbol ?: existing.winnerUnit,
            heroSavingsBadge = updatedAnalysis.heroSavingsBadge,
            itemCount = updatedAnalysis.rankedProducts.size,
            fakePromoCount = updatedAnalysis.fakePromoCount,
            highSugarCount = updatedAnalysis.highSugarCount,
            summaryItemsJson = encodeSummaryItems(summaryItems),
            storeName = existing.storeName,
            createdAtMillis = preservedMillis
        )
        dao.insertScanHistory(row)
    }

    suspend fun getRawScanHistoryOnce(): List<LocalScanHistoryRow> = dao.getScanHistoryOnce()

    suspend fun clearAllScanHistory() = dao.clearAllScanHistory()

    // === Favorites / Shopping List ===
    fun observeFavorites(): Flow<List<FavoriteProductEntity>> =
        dao.observeFavorites().map { rows -> rows.map { it.toDomain() } }

    suspend fun getFavoritesOnce(): List<FavoriteProductEntity> =
        dao.getFavoritesOnce().map { it.toDomain() }

    suspend fun addFavorite(item: RankedProduct, note: String = "", quantity: Int = 1): String {
        val id = "local_fav_${UUID.randomUUID().toString().take(12)}"
        val p = item.product
        val row = LocalFavoriteRow(
            id = id,
            normalizedName = p.name.trim().lowercase(),
            productName = p.name.trim(),
            priceIdr = p.priceIdr,
            netContentValue = p.netContentValue,
            netContentUnit = p.netContentUnit.symbol,
            pricePer100Unit = item.pricePer100Unit,
            sugarGPerPack = p.sugarGPerPack,
            proteinGPerPack = p.proteinGPerPack,
            caloriesKcalPerPack = p.caloriesKcalPerPack,
            priceEstimated = p.isPriceEstimated,
            purchased = false,
            note = note.trim().take(240),
            category = p.category.name,
            quantity = quantity.coerceIn(1, 99),
            createdAtMillis = System.currentTimeMillis()
        )
        dao.upsertFavorite(row)
        return id
    }

    suspend fun toggleFavoritePurchased(favoriteId: String, purchased: Boolean) =
        dao.setFavoritePurchased(favoriteId, purchased)

    suspend fun updateFavoriteQuantity(favoriteId: String, quantity: Int) =
        dao.setFavoriteQuantity(favoriteId, quantity.coerceIn(1, 99))

    suspend fun updateFavorite(
        favoriteId: String,
        productName: String,
        priceIdr: Double,
        netContentValue: Double,
        netContentUnit: NetUnit,
        category: ProductCategory,
        note: String,
        quantity: Int
    ) {
        val safePrice = priceIdr.coerceAtLeast(100.0)
        val safeNet = netContentValue.coerceAtLeast(1.0)
        val unitPrice = ShelfMathEngine.computeNormalizedUnitPrice(safePrice, safeNet, netContentUnit)
        dao.updateFavoriteDetails(
            favoriteId = favoriteId,
            productName = productName.trim().ifBlank { "Produk" }.take(140),
            priceIdr = safePrice,
            netContentValue = safeNet,
            netContentUnit = netContentUnit.symbol,
            pricePer100Unit = unitPrice,
            priceEstimated = false,
            category = category.name,
            note = note.trim().take(240),
            quantity = quantity.coerceIn(1, 99)
        )
    }

    suspend fun deleteFavorite(favoriteId: String) = dao.deleteFavorite(favoriteId)

    suspend fun clearPurchasedFavorites() = dao.deletePurchasedFavorites()

    suspend fun clearAllFavorites() = dao.clearAllFavorites()

    // === Offline Scan Queue ===
    fun observeOfflineQueue(): Flow<List<OfflineScanQueueRow>> = dao.observeOfflineQueue()

    suspend fun enqueueOfflinePhoto(imageFilePath: String, storeName: String = ""): OfflineScanQueueRow {
        val row = OfflineScanQueueRow(
            id = "queue_${UUID.randomUUID().toString().take(10)}",
            imageFilePath = imageFilePath,
            storeName = storeName.trim(),
            status = "PENDING",
            lastError = null,
            createdAtMillis = System.currentTimeMillis()
        )
        dao.upsertOfflineQueue(row)
        return row
    }

    suspend fun markOfflineQueueStatus(id: String, status: String, lastError: String? = null) =
        dao.updateOfflineQueueStatus(id, status, lastError)

    suspend fun removeOfflineQueueItem(item: OfflineScanQueueRow) {
        dao.deleteOfflineQueueItem(item.id)
        runCatching { File(item.imageFilePath).delete() }
    }

    // === Daily Sugar Diary ===
    fun observeTodaySugar(dateKey: String = todayDateKey()): Flow<List<DailySugarLogRow>> =
        dao.observeDailySugar(dateKey)

    suspend fun logConsumedProduct(
        productName: String,
        sugarGrams: Double,
        proteinGrams: Double,
        caloriesKcal: Double,
        dateKey: String = todayDateKey()
    ): DailySugarLogRow {
        val row = DailySugarLogRow(
            id = "sugar_${UUID.randomUUID().toString().take(10)}",
            dateKey = dateKey,
            productName = productName.trim(),
            sugarGrams = sugarGrams.coerceAtLeast(0.0),
            proteinGrams = proteinGrams.coerceAtLeast(0.0),
            caloriesKcal = caloriesKcal.coerceAtLeast(0.0),
            loggedAtMillis = System.currentTimeMillis()
        )
        dao.insertSugarLog(row)
        return row
    }

    suspend fun deleteSugarLog(id: String) = dao.deleteSugarLog(id)

    suspend fun clearDailySugar(dateKey: String = todayDateKey()) = dao.clearDailySugar(dateKey)

    // === Verified Price History Tracker ===
    fun observeAllPriceHistory(): Flow<List<PriceHistoryRow>> = dao.observeAllPriceHistory()

    /**
     * Records ONLY verified prices (`isPriceEstimated == false`) so price comparisons across dates
     * and stores (e.g. Indomaret vs Alfamart) are strictly evidence-based.
     */
    suspend fun recordVerifiedPrices(
        rankedProducts: List<RankedProduct>,
        storeName: String
    ): Int {
        val now = System.currentTimeMillis()
        val cleanStore = storeName.trim().ifBlank { "Toko Tidak Disebut" }
        val verifiedRows = rankedProducts
            .filter { !it.product.isPriceEstimated && it.product.priceIdr > 0.0 }
            .map { ranked ->
                val p = ranked.product
                PriceHistoryRow(
                    id = "price_${UUID.randomUUID().toString().take(12)}",
                    productKey = buildProductKey(p.brand, p.name, p.netContentValue, p.netContentUnit.symbol),
                    productName = p.name.trim(),
                    brand = p.brand.trim(),
                    priceIdr = p.priceIdr,
                    netContentValue = p.netContentValue,
                    netContentUnit = p.netContentUnit.symbol,
                    pricePer100Unit = ranked.pricePer100Unit,
                    storeName = cleanStore,
                    recordedAtMillis = now
                )
            }
        if (verifiedRows.isNotEmpty()) {
            dao.insertPriceHistory(verifiedRows)
        }
        return verifiedRows.size
    }

    suspend fun deletePriceHistory(id: String) = dao.deletePriceHistory(id)

    // === Phase 0: Scan Telemetry ===
    fun observeScanTelemetry(): Flow<List<ScanTelemetryRow>> = dao.observeScanTelemetry()

    suspend fun recordScanTelemetry(
        totalProducts: Int,
        onDeviceMatchedCount: Int,
        llmResolvedCount: Int,
        llmCallsMade: Int,
        modelUsed: String,
        detectorBoxesFound: Int,
        durationMs: Long
    ): String {
        val id = "tel_${UUID.randomUUID().toString().take(12)}"
        dao.insertScanTelemetry(
            ScanTelemetryRow(
                id = id,
                timestampMillis = System.currentTimeMillis(),
                totalProducts = totalProducts.coerceAtLeast(0),
                onDeviceMatchedCount = onDeviceMatchedCount.coerceAtLeast(0),
                llmResolvedCount = llmResolvedCount.coerceAtLeast(0),
                llmCallsMade = llmCallsMade.coerceAtLeast(0),
                modelUsed = modelUsed.take(64),
                detectorBoxesFound = detectorBoxesFound.coerceAtLeast(0),
                durationMs = durationMs.coerceAtLeast(0L)
            )
        )
        return id
    }

    suspend fun incrementScanUserCorrection(telemetryScanId: String) {
        if (telemetryScanId.isNotBlank()) {
            dao.incrementScanUserCorrection(telemetryScanId)
        }
    }

    suspend fun clearScanTelemetry() = dao.clearScanTelemetry()

    // === Phase 1 & 5: On-Device Visual Product Embeddings ===
    fun observeActiveEmbeddingCount(): Flow<Int> = dao.observeActiveEmbeddingCount()

    fun observeActiveEmbeddings(): Flow<List<VisualProductEmbeddingRow>> = dao.observeActiveEmbeddings()

    suspend fun getActiveEmbeddingsForModel(model: String): List<VisualProductEmbeddingRow> =
        dao.getActiveEmbeddingsForModel(model)

    suspend fun getEmbeddingsForProductKey(productKey: String, model: String): List<VisualProductEmbeddingRow> =
        dao.getEmbeddingsForProductKey(productKey, model)

    suspend fun getUnsyncedEmbeddings(): List<VisualProductEmbeddingRow> =
        dao.getUnsyncedEmbeddings()

    suspend fun upsertVisualEmbedding(row: VisualProductEmbeddingRow) =
        dao.upsertVisualEmbedding(row)

    suspend fun upsertVisualEmbeddings(rows: List<VisualProductEmbeddingRow>) =
        dao.upsertVisualEmbeddings(rows)

    suspend fun markEmbeddingSynced(id: String) = dao.markEmbeddingSynced(id)

    suspend fun invalidateVisualEmbeddingsForProduct(brand: String, name: String, netValue: Double, unit: String) {
        val key = buildProductKey(brand, name, netValue, unit)
        dao.deleteEmbeddingsForProduct(key)
    }

    suspend fun clearAllVisualEmbeddings() = dao.clearAllVisualEmbeddings()

    companion object {
        fun todayDateKey(nowMillis: Long = System.currentTimeMillis()): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            return fmt.format(Date(nowMillis))
        }

        fun buildProductKey(brand: String, name: String, netValue: Double, unit: String): String {
            val tokens = "$brand $name"
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .split(Regex("\\s+"))
                .filter { it.length >= 2 }
                .distinct()
                .take(5)
                .joinToString("_")
            return "${tokens}_${netValue.toInt()}_${unit.lowercase(Locale.ROOT)}"
        }

        private fun encodeSummaryItems(items: List<ScanHistoryItem>): String {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("name", item.name)
                        put("priceIdr", item.priceIdr)
                        put("netContentValue", item.netContentValue)
                        put("netContentUnit", item.netContentUnit)
                        put("pricePer100Unit", item.pricePer100Unit)
                        put("sugarGPerPack", item.sugarGPerPack)
                        put("proteinGPerPack", item.proteinGPerPack)
                        put("caloriesKcalPerPack", item.caloriesKcalPerPack)
                        put("shortInsight", item.shortInsight)
                        put("category", item.category)
                    }
                )
            }
            return arr.toString()
        }

        private fun decodeSummaryItems(raw: String): List<ScanHistoryItem> {
            val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            val out = mutableListOf<ScanHistoryItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    ScanHistoryItem(
                        name = o.optString("name"),
                        priceIdr = o.optDouble("priceIdr", 0.0),
                        netContentValue = o.optDouble("netContentValue", 0.0),
                        netContentUnit = o.optString("netContentUnit", "ml"),
                        pricePer100Unit = o.optDouble("pricePer100Unit", 0.0),
                        sugarGPerPack = o.optDouble("sugarGPerPack", 0.0),
                        proteinGPerPack = o.optDouble("proteinGPerPack", 0.0),
                        caloriesKcalPerPack = o.optDouble("caloriesKcalPerPack", 0.0),
                        shortInsight = o.optString("shortInsight"),
                        category = o.optString("category", ProductCategory.FOOD_BEVERAGE.name)
                    )
                )
            }
            return out
        }

        private fun LocalScanHistoryRow.toDomain(): ScanHistoryEntity = ScanHistoryEntity(
            id = id,
            userId = "local_guest",
            goalName = goalName,
            shelfSummary = shelfSummary,
            winnerName = winnerName,
            winnerPricePer100 = winnerPricePer100,
            winnerUnit = winnerUnit,
            heroSavingsBadge = heroSavingsBadge,
            itemCount = itemCount,
            fakePromoCount = fakePromoCount,
            highSugarCount = highSugarCount,
            summaryItems = decodeSummaryItems(summaryItemsJson),
            storeName = storeName,
            createdAt = Timestamp(Date(createdAtMillis)),
            updatedAt = Timestamp(Date(createdAtMillis))
        )

        private fun LocalFavoriteRow.toDomain(): FavoriteProductEntity = FavoriteProductEntity(
            id = id,
            userId = "local_guest",
            productName = productName,
            priceIdr = priceIdr,
            netContentValue = netContentValue,
            netContentUnit = netContentUnit,
            pricePer100Unit = pricePer100Unit,
            sugarGPerPack = sugarGPerPack,
            proteinGPerPack = proteinGPerPack,
            caloriesKcalPerPack = caloriesKcalPerPack,
            priceEstimated = priceEstimated,
            purchased = purchased,
            note = note,
            category = category,
            quantity = quantity.coerceAtLeast(1),
            createdAt = Timestamp(Date(createdAtMillis)),
            updatedAt = Timestamp(Date(createdAtMillis))
        )
    }
}
