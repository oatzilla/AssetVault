package com.assetvault.app.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.assetvault.app.data.model.*
import java.io.File
import java.io.FileOutputStream

/**
 * Generates clean A4 PDF service & asset history reports (useful for car resale, warranty claims, or home handover).
 */
object PdfReportExporter {

    fun exportAssetHistoryPdf(
        context: Context,
        asset: Asset,
        specs: List<AssetSpec>,
        reminders: List<ReminderRule>,
        logs: List<ServiceLog>
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas
        var y = 48f

        val headerPaint = Paint().apply {
            color = Color.parseColor("#1259C3")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val sectionPaint = Paint().apply {
            color = Color.parseColor("#1259C3")
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#1C1C1E")
            textSize = 11.5f
            isAntiAlias = true
        }
        val mutedPaint = Paint().apply {
            color = Color.parseColor("#636366")
            textSize = 10f
            isAntiAlias = true
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#E5E5EA")
            strokeWidth = 1f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 48f) {
                doc.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = doc.startPage(pageInfo)
                canvas = page.canvas
                y = 48f
            }
        }

        // Header
        canvas.drawText("AssetVault — รายงานประวัติและข้อมูลทรัพย์สิน", 36f, y, headerPaint)
        y += 22f
        canvas.drawText(
            "${asset.name} (${asset.type.labelTh}) • สร้างเมื่อ ${FormatUtils.formatDateThaiBe(System.currentTimeMillis())}",
            36f,
            y,
            mutedPaint
        )
        y += 14f
        canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
        y += 22f

        // Asset Summary
        canvas.drawText("1. ข้อมูลทั่วไป", 36f, y, sectionPaint)
        y += 18f
        if (asset.subtitle.isNotBlank()) {
            canvas.drawText("รายละเอียด: ${asset.subtitle}", 44f, y, bodyPaint); y += 16f
        }
        if (asset.currentOdometer > 0) {
            canvas.drawText("เลขไมล์ปัจจุบัน: ${FormatUtils.formatKm(asset.currentOdometer)}", 44f, y, bodyPaint); y += 16f
        }
        if (asset.warrantyEndDate != null) {
            canvas.drawText("วันหมดรับประกัน: ${FormatUtils.formatDateThaiBe(asset.warrantyEndDate)}", 44f, y, bodyPaint); y += 16f
        }
        val totalSpent = logs.sumOf { it.costAmount }
        canvas.drawText("ค่าใช้จ่ายสะสมทั้งหมด (${logs.size} รายการ): ${FormatUtils.formatThb(totalSpent)}", 44f, y, bodyPaint)
        y += 24f

        // Specs
        if (specs.isNotEmpty()) {
            ensureSpace(40f)
            canvas.drawText("2. ข้อมูลจำเพาะ / สเปกสำคัญ", 36f, y, sectionPaint)
            y += 18f
            for (s in specs) {
                ensureSpace(18f)
                canvas.drawText("• ${s.specKey}: ${s.specValue} [${s.category}]", 44f, y, bodyPaint)
                y += 16f
            }
            y += 12f
        }

        // Upcoming Reminders
        if (reminders.isNotEmpty()) {
            ensureSpace(40f)
            canvas.drawText("3. รอบบำรุงรักษาและการแจ้งเตือน", 36f, y, sectionPaint)
            y += 18f
            for (r in reminders) {
                ensureSpace(18f)
                val dueStr = buildString {
                    if (r.nextDueDate != null) append("ครบกำหนด ${FormatUtils.formatDateThaiBe(r.nextDueDate)} ")
                    if (r.nextDueOdometer != null) append("ที่ ${FormatUtils.formatKm(r.nextDueOdometer)}")
                }.ifBlank { "-" }
                canvas.drawText("• ${r.title} — $dueStr", 44f, y, bodyPaint)
                y += 16f
            }
            y += 12f
        }

        // Service Logs
        ensureSpace(40f)
        canvas.drawText("4. ประวัติการดูแลและค่าใช้จ่าย", 36f, y, sectionPaint)
        y += 18f
        if (logs.isEmpty()) {
            canvas.drawText("ยังไม่มีประวัติบันทึก", 44f, y, mutedPaint)
        } else {
            for (l in logs) {
                ensureSpace(34f)
                val odoPart = l.odometerAtService?.let { " | ${FormatUtils.formatKm(it)}" } ?: ""
                canvas.drawText(
                    "${FormatUtils.formatDateThaiBe(l.performedDate)} • ${l.title} (${l.category.labelTh})$odoPart — ${FormatUtils.formatThb(l.costAmount)}",
                    44f,
                    y,
                    bodyPaint
                )
                y += 15f
                if (l.notes.isNotBlank()) {
                    canvas.drawText("   หมายเหตุ: ${l.notes.take(90)}", 44f, y, mutedPaint)
                    y += 14f
                }
            }
        }

        doc.finishPage(page)
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = asset.name.replace(Regex("[^a-zA-Z0-9ก-๙_-]"), "_").take(30)
        val outFile = File(exportDir, "AssetVault_${safeName}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    /**
     * Generates a Thai official-ready A4 PDF photocopy of a card (Front + optional Back)
     * with diagonal double strike-through lines, "สำเนาถูกต้อง", custom purpose text, and date stamp.
     */
    fun exportWatermarkedCardCopyPdf(
        context: Context,
        card: CardItem,
        purposeText: String,
        includeStrikeLines: Boolean = true,
        includeDateStamp: Boolean = true,
        watermarkColor: WatermarkColor = WatermarkColor.BLUE
    ): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        val canvas = page.canvas

        val accentInt = Color.parseColor(watermarkColor.hex)
        val headerPaint = Paint().apply {
            color = Color.parseColor("#64748B")
            textSize = 9.5f
            isAntiAlias = true
        }
        val framePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 1f
            isAntiAlias = true
        }
        val labelPaint = Paint().apply {
            color = Color.parseColor("#475569")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }

        // Subtle top caption
        val dateStr = FormatUtils.formatDateThaiBe(System.currentTimeMillis())
        canvas.drawText("สำเนาเอกสารจาก AssetVault • ${card.cardType.labelTh} (${card.title})", 42f, 38f, headerPaint)

        // Real-world card width centered on A4 (~340pt x 214pt ≈ 1.586:1 ratio, comfortable for Thai ID/Passport printing)
        val cardW = 340f
        val cardH = 214f
        val left = (pageWidth - cardW) / 2f

        val frontFile = card.frontImagePath?.let { File(it) }?.takeIf { it.exists() }
        val backFile = card.backImagePath?.let { File(it) }?.takeIf { it.exists() }

        val frontRect = RectF(left, 82f, left + cardW, 82f + cardH)
        canvas.drawText("ด้านหน้า (Front)", left, 72f, labelPaint)
        drawCardImageOrSummary(canvas, frontRect, frontFile, card, isFront = true)
        canvas.drawRoundRect(frontRect, 10f, 10f, framePaint)
        drawDiagonalWatermark(
            canvas = canvas,
            rect = frontRect,
            purposeText = purposeText.ifBlank { "ใช้สำหรับยืนยันตัวตนเท่านั้น" },
            dateStr = if (includeDateStamp) dateStr else null,
            includeStrikeLines = includeStrikeLines,
            colorInt = accentInt
        )

        var certStartY = frontRect.bottom + 54f

        if (backFile != null) {
            val backTop = frontRect.bottom + 42f
            val backRect = RectF(left, backTop, left + cardW, backTop + cardH)
            canvas.drawText("ด้านหลัง (Back)", left, backTop - 10f, labelPaint)
            drawCardImageOrSummary(canvas, backRect, backFile, card, isFront = false)
            canvas.drawRoundRect(backRect, 10f, 10f, framePaint)
            drawDiagonalWatermark(
                canvas = canvas,
                rect = backRect,
                purposeText = purposeText.ifBlank { "ใช้สำหรับยืนยันตัวตนเท่านั้น" },
                dateStr = if (includeDateStamp) dateStr else null,
                includeStrikeLines = includeStrikeLines,
                colorInt = accentInt
            )
            certStartY = backRect.bottom + 54f
        }

        // Formal Thai Certification Block at bottom
        val certTitlePaint = Paint().apply {
            color = accentInt
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val certSubPaint = Paint().apply {
            color = Color.parseColor("#334155")
            textSize = 11.5f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val centerX = pageWidth / 2f
        canvas.drawText("สำเนาถูกต้อง", centerX, certStartY, certTitlePaint)
        canvas.drawText(purposeText.ifBlank { "ใช้สำหรับยืนยันตัวตนเท่านั้น" }, centerX, certStartY + 22f, certSubPaint)
        if (includeDateStamp) {
            canvas.drawText("วันที่ $dateStr", centerX, certStartY + 42f, certSubPaint)
        }
        canvas.drawText("ลงชื่อ ....................................................................", centerX, certStartY + 84f, certSubPaint)
        val holder = card.holderName.ifBlank { ".................................................." }
        canvas.drawText("( $holder )", centerX, certStartY + 104f, certSubPaint)

        doc.finishPage(page)
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = card.title.replace(Regex("[^a-zA-Z0-9ก-๙_-]"), "_").take(24)
        val outFile = File(exportDir, "AssetVault_Copy_${safeName}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    private fun drawCardImageOrSummary(canvas: Canvas, rect: RectF, imgFile: File?, card: CardItem, isFront: Boolean) {
        if (imgFile != null) {
            val bmp = BitmapFactory.decodeFile(imgFile.absolutePath)
            if (bmp != null) {
                canvas.save()
                val clipPath = android.graphics.Path().apply {
                    addRoundRect(rect, 10f, 10f, android.graphics.Path.Direction.CW)
                }
                canvas.clipPath(clipPath)
                // Center-crop fit inside card rect
                val scale = maxOf(rect.width() / bmp.width, rect.height() / bmp.height)
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val dx = rect.centerX() - dw / 2f
                val dy = rect.centerY() - dh / 2f
                canvas.drawBitmap(bmp, null, RectF(dx, dy, dx + dw, dy + dh), Paint(Paint.FILTER_BITMAP_FLAG))
                canvas.restore()
                bmp.recycle()
                return
            }
        }
        // Fallback text-card rendering if user hasn't photographed the card yet
        val bg = Paint().apply { color = Color.parseColor("#F1F5F9"); style = Paint.Style.FILL }
        canvas.drawRoundRect(rect, 10f, 10f, bg)
        val p1 = Paint().apply { color = Color.parseColor("#0F172A"); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val p2 = Paint().apply { color = Color.parseColor("#334155"); textSize = 11f; isAntiAlias = true }
        canvas.drawText(card.title, rect.left + 18f, rect.top + 38f, p1)
        canvas.drawText("ประเภท: ${card.cardType.labelTh}", rect.left + 18f, rect.top + 60f, p2)
        if (isFront) {
            if (card.holderName.isNotBlank()) canvas.drawText("ชื่อผู้ถือบัตร: ${card.holderName}", rect.left + 18f, rect.top + 82f, p2)
            if (card.cardNumber.isNotBlank()) canvas.drawText("เลขที่: ${card.cardNumber}", rect.left + 18f, rect.top + 104f, p2)
            if (card.expiryDate != null) canvas.drawText("วันหมดอายุ: ${FormatUtils.formatDateThaiBe(card.expiryDate)}", rect.left + 18f, rect.top + 126f, p2)
        }
    }

    private fun drawDiagonalWatermark(
        canvas: Canvas,
        rect: RectF,
        purposeText: String,
        dateStr: String?,
        includeStrikeLines: Boolean,
        colorInt: Int
    ) {
        canvas.save()
        canvas.clipRect(rect)
        canvas.rotate(-24f, rect.centerX(), rect.centerY())

        val alphaColor = Color.argb(175, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
        val linePaint = Paint().apply {
            color = alphaColor
            strokeWidth = 2.2f
            isAntiAlias = true
        }
        val mainTextPaint = Paint().apply {
            color = alphaColor
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val subTextPaint = Paint().apply {
            color = alphaColor
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }

        val cx = rect.centerX()
        val cy = rect.centerY()
        val span = rect.width() * 0.78f

        if (includeStrikeLines) {
            canvas.drawLine(cx - span, cy - 26f, cx + span, cy - 26f, linePaint)
            canvas.drawLine(cx - span, cy + 32f, cx + span, cy + 32f, linePaint)
        }

        canvas.drawText("สำเนาถูกต้อง", cx, cy - 8f, mainTextPaint)
        canvas.drawText(purposeText.take(44), cx, cy + 10f, subTextPaint)
        if (dateStr != null) {
            canvas.drawText("วันที่ $dateStr", cx, cy + 25f, subTextPaint)
        }

        canvas.restore()
    }
}
