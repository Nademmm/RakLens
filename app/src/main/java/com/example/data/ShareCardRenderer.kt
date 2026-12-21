package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.NutritionGrade
import com.example.domain.NutritionGradeCalculator
import com.example.domain.ShelfMathEngine
import com.example.model.ShelfAnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders a crisp visual result card (photo + #1 verdict + Top 3 items + promo warnings)
 * as a JPEG image ready for WhatsApp / Android Sharesheet without any external dependencies.
 */
object ShareCardRenderer {

    suspend fun renderAndSaveShareCard(
        context: Context,
        shelfBitmap: Bitmap,
        analysis: ShelfAnalysisResult
    ): Uri = withContext(Dispatchers.Default) {
        val cardBitmap = renderBitmap(shelfBitmap, analysis)
        try {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            dir.listFiles { f -> f.isFile && f.name.startsWith("raklens_share_") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(2)
                ?.forEach { old -> runCatching { old.delete() } }
            val file = File(dir, "raklens_share_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { out ->
                cardBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } finally {
            if (!cardBitmap.isRecycled) cardBitmap.recycle()
        }
    }

    internal fun renderBitmap(
        shelfBitmap: Bitmap,
        analysis: ShelfAnalysisResult
    ): Bitmap {
        val width = 1080
        val topItems = analysis.rankedProducts.take(3)
        val photoHeight = 520
        val headerHeight = 130
        val verdictHeight = 200
        val rowHeight = 108
        val footerHeight = 90
        val totalHeight = headerHeight + photoHeight + verdictHeight + (topItems.size * rowHeight) + footerHeight + 70

        val out = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.parseColor("#F8FAFC"))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 28f
        }
        val whiteBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // 1. Header Bar
        paint.color = Color.parseColor("#0F172A")
        canvas.drawRect(0f, 0f, width.toFloat(), headerHeight.toFloat(), paint)
        canvas.drawText("RakLens", 48f, 66f, whiteBoldPaint.apply { textSize = 42f })
        canvas.drawText(
            "Mode: ${analysis.goal.title} • ${analysis.rankedProducts.size} produk unik",
            48f,
            106f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CBD5E1"); textSize = 26f }
        )

        // 2. Shelf Photo Preview (center-cropped cleanly)
        val photoTop = headerHeight + 24f
        val dstRect = RectF(40f, photoTop, (width - 40).toFloat(), photoTop + photoHeight)
        val srcRect = computeCenterCropRect(shelfBitmap.width, shelfBitmap.height, dstRect.width(), dstRect.height())
        canvas.drawBitmap(shelfBitmap, srcRect, dstRect, paint)

        // 3. Emerald Winner Verdict Banner
        var cursorY = photoTop + photoHeight + 24f
        val winner = analysis.winner
        paint.color = Color.parseColor("#ECFDF5")
        val verdictRect = RectF(40f, cursorY, (width - 40).toFloat(), cursorY + verdictHeight)
        canvas.drawRoundRect(verdictRect, 20f, 20f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.parseColor("#10B981")
        canvas.drawRoundRect(verdictRect, 20f, 20f, paint)
        paint.style = Paint.Style.FILL

        val emeraldText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#065F46")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("REKOMENDASI TERBAIK #1", 68f, cursorY + 46f, emeraldText)
        if (winner != null) {
            canvas.drawText(winner.product.name.take(36), 68f, cursorY + 98f, titlePaint.apply { textSize = 36f })
            val unitLabel = ShelfMathEngine.unitPriceDenominatorLabel(winner.product.netContentUnit)
            canvas.drawText(
                "${ShelfMathEngine.formatIdr(winner.product.priceIdr)} • ${ShelfMathEngine.formatIdr(winner.pricePer100Unit)} $unitLabel",
                68f,
                cursorY + 142f,
                subPaint.apply { textSize = 28f; color = Color.parseColor("#0F172A") }
            )
            if (analysis.heroSavingsBadge.isNotBlank()) {
                canvas.drawText(analysis.heroSavingsBadge.take(48), 68f, cursorY + 180f, emeraldText.apply { textSize = 25f })
            }
        }

        // 4. Top 3 Ranked List
        cursorY += verdictHeight + 24f
        topItems.forEach { item ->
            val cardRect = RectF(40f, cursorY, (width - 40).toFloat(), cursorY + rowHeight - 14f)
            paint.color = Color.WHITE
            canvas.drawRoundRect(cardRect, 14f, 14f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = Color.parseColor("#CBD5E1")
            canvas.drawRoundRect(cardRect, 14f, 14f, paint)
            paint.style = Paint.Style.FILL

            val ggl = NutritionGradeCalculator.evaluate(item.product)
            val gglTag = if (ggl.grade in listOf(NutritionGrade.A, NutritionGrade.B, NutritionGrade.C, NutritionGrade.D)) {
                " • GGL ${ggl.grade.code}"
            } else ""
            val warningTag = when {
                item.isFakePromo -> " • PROMO JEBAKAN"
                item.isHighSugar -> " • GULA TINGGI"
                else -> ""
            }
            canvas.drawText("#${item.rank}  ${item.product.name.take(34)}", 68f, cursorY + 40f, bodyBoldPaint)
            canvas.drawText(
                "${ShelfMathEngine.formatIdr(item.product.priceIdr)} (${ShelfMathEngine.formatIdr(item.pricePer100Unit)}${ShelfMathEngine.unitPriceShortSuffix(item.product.netContentUnit)})$gglTag$warningTag",
                68f,
                cursorY + 76f,
                subPaint.apply { textSize = 24f; color = Color.parseColor("#475569") }
            )
            cursorY += rowHeight
        }

        // 5. Footer
        canvas.drawText(
            "Dianalisis otomatis dengan RakLens • Belanja lebih hemat & sadar gizi",
            48f,
            totalHeight - 34f,
            subPaint.apply { textSize = 24f; color = Color.parseColor("#64748B") }
        )

        return out
    }

    private fun computeCenterCropRect(srcW: Int, srcH: Int, dstW: Float, dstH: Float): Rect {
        val targetRatio = dstW / dstH.coerceAtLeast(1f)
        val srcRatio = srcW.toFloat() / srcH.coerceAtLeast(1).toFloat()
        return if (srcRatio > targetRatio) {
            val newW = (srcH * targetRatio).toInt().coerceIn(1, srcW)
            val left = (srcW - newW) / 2
            Rect(left, 0, left + newW, srcH)
        } else {
            val newH = (srcW / targetRatio).toInt().coerceIn(1, srcH)
            val top = (srcH - newH) / 2
            Rect(0, top, srcW, top + newH)
        }
    }
}
