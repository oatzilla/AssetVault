package com.assetvault.app.qr

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import com.assetvault.app.data.model.Asset
import com.assetvault.app.data.model.AssetSpec
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream

/**
 * Generates AssetVault QR deep-link codes ("assetvault://asset/<id>") and printable sticker PDFs.
 */
object AssetQrHelper {

    private const val PREFIX = "assetvault://asset/"

    fun encodeAssetUri(assetId: String): String = "$PREFIX$assetId"

    fun parseAssetIdFromQr(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (!trimmed.startsWith(PREFIX, ignoreCase = true)) return null
        val id = trimmed.substring(PREFIX.length).trim()
        return id.takeIf { it.isNotBlank() && it.length <= 128 }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }

    /**
     * Generates an A4 printable sticker sheet containing 2 sticker sizes (Large + Compact)
     * so users can cut and stick on home appliances, fuse boxes, or car gloveboxes.
     */
    fun exportStickerPdf(context: Context, asset: Asset, specs: List<AssetSpec>): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        val canvas = page.canvas

        val qrBmp = generateQrBitmap(encodeAssetUri(asset.id), 420)

        val borderPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
            isAntiAlias = true
        }
        val cardFillPaint = Paint().apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val brandPaint = Paint().apply {
            color = Color.parseColor("#1259C3")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subPaint = Paint().apply {
            color = Color.parseColor("#475569")
            textSize = 11f
            isAntiAlias = true
        }
        val smallPaint = Paint().apply {
            color = Color.parseColor("#64748B")
            textSize = 9.5f
            isAntiAlias = true
        }

        // Page Header
        canvas.drawText("AssetVault — ป้ายสติ๊กเกอร์ QR Code (ตัดแปะอุปกรณ์ / สมุดรถ)", 42f, 44f, brandPaint)
        canvas.drawText("สแกนด้วยปุ่ม 'สแกน QR' ในแอป AssetVault เพื่อเปิดดูสเปกและประวัติซ่อมทันที", 42f, 62f, smallPaint)

        // Large Label Card (top)
        val largeRect = RectF(42f, 90f, 553f, 330f)
        canvas.drawRoundRect(largeRect, 18f, 18f, cardFillPaint)
        canvas.drawRoundRect(largeRect, 18f, 18f, borderPaint)

        val qrDestLarge = RectF(64f, 114f, 252f, 302f)
        canvas.drawBitmap(qrBmp, null, qrDestLarge, null)

        var textY = 138f
        val textX = 274f
        canvas.drawText("ASSETVAULT • ${asset.type.labelTh}", textX, textY, brandPaint)
        textY += 26f
        canvas.drawText(asset.name.take(28), textX, textY, titlePaint)
        textY += 20f
        if (asset.subtitle.isNotBlank()) {
            canvas.drawText(asset.subtitle.take(38), textX, textY, subPaint)
            textY += 22f
        }
        specs.take(4).forEach { s ->
            canvas.drawText("• ${s.specKey}: ${s.specValue}".take(42), textX, textY, smallPaint)
            textY += 16f
        }
        canvas.drawText("สแกนด้วย AssetVault เพื่อดูประวัติซ่อมและใบเสร็จ", textX, 304f, smallPaint)

        // 2 Compact Labels side-by-side (middle)
        val compactTop = 370f
        for (i in 0..1) {
            val left = if (i == 0) 42f else 308f
            val rect = RectF(left, compactTop, left + 245f, compactTop + 145f)
            canvas.drawRoundRect(rect, 14f, 14f, cardFillPaint)
            canvas.drawRoundRect(rect, 14f, 14f, borderPaint)

            val qrRect = RectF(left + 14f, compactTop + 18f, left + 122f, compactTop + 126f)
            canvas.drawBitmap(qrBmp, null, qrRect, null)

            val cx = left + 132f
            canvas.drawText("AssetVault", cx, compactTop + 42f, brandPaint)
            val compactTitle = Paint(titlePaint).apply { textSize = 13f }
            canvas.drawText(asset.name.take(15), cx, compactTop + 64f, compactTitle)
            canvas.drawText(asset.type.labelTh.take(18), cx, compactTop + 82f, smallPaint)
            canvas.drawText("สแกนดูสเปก/ซ่อม", cx, compactTop + 112f, smallPaint)
        }

        doc.finishPage(page)
        qrBmp.recycle()

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = asset.name.replace(Regex("[^a-zA-Z0-9ก-๙_-]"), "_").take(26)
        val outFile = File(exportDir, "AssetVault_QR_${safeName}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }
}
