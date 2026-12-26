package com.assetvault.app.ocr

import android.content.Context
import android.net.Uri
import com.assetvault.app.data.model.CardType
import com.assetvault.app.data.model.OcrCardSuggestion
import com.assetvault.app.data.model.OcrReceiptSuggestion
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Calendar
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 100% On-Device Offline OCR (Google ML Kit) + Smart Thai/International Card & Receipt Parser.
 */
object VaultOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeTextFromUri(context: Context, uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    cont.resume(visionText.text)
                }
                .addOnFailureListener { e ->
                    cont.resumeWithException(e)
                }
        }
    }

    /**
     * Parses raw OCR text from a card (Passport, Driver License, Thai ID, Credit Card, Insurance, Member)
     * into editable pre-filled fields so the user can review and correct before saving.
     */
    fun parseCardText(rawText: String): OcrCardSuggestion {
        val upper = rawText.uppercase()
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }

        // 1. Detect Card Type
        val detectedType = when {
            upper.contains("PASSPORT") || Regex("P<[A-Z]{3}").containsMatchIn(upper) -> CardType.PASSPORT
            upper.contains("DRIVING") || upper.contains("DRIVER") || upper.contains("LICENCE") || upper.contains("LICENSE") || upper.contains("TRANSPORT") -> CardType.DRIVER_LICENSE
            upper.contains("VISA") || upper.contains("MASTERCARD") || upper.contains("JCB") || upper.contains("UNIONPAY") || upper.contains("VALID THRU") || upper.contains("EXPIRES") || Regex("\\b(?:4|5|3)[0-9]{3}[\\s-]?[0-9]{4}[\\s-]?[0-9]{4}[\\s-]?[0-9]{3,4}\\b").containsMatchIn(upper) -> CardType.CREDIT_CARD
            upper.contains("IDENTIFICATION") || upper.contains("THAI NATIONAL") || Regex("\\b[1-8][\\s-]?[0-9]{4}[\\s-]?[0-9]{5}[\\s-]?[0-9]{2}[\\s-]?[0-9]\\b").containsMatchIn(rawText) -> CardType.ID_CARD
            upper.contains("INSURANCE") || upper.contains("AIA") || upper.contains("FWD") || upper.contains("ALLIANZ") || upper.contains("MUANG THAI") || upper.contains("POLICY") -> CardType.INSURANCE
            else -> CardType.MEMBER
        }

        // 2. Detect Issuer / Bank
        val issuer = when {
            upper.contains("KTC") -> "KTC"
            upper.contains("KASIKORN") || upper.contains("KBANK") || upper.contains("K PLUS") -> "กสิกรไทย (KBank)"
            upper.contains("SCB") || upper.contains("CARDX") -> "SCB / CardX"
            upper.contains("UOB") -> "UOB"
            upper.contains("TTB") || upper.contains("TMB") -> "ttb"
            upper.contains("KRUNGTHAI") || upper.contains("KTB") -> "กรุงไทย (KTB)"
            upper.contains("BANGKOK BANK") || upper.contains("BBL") -> "ธนาคารกรุงเทพ"
            upper.contains("KRUNGSRI") || upper.contains("FIRST CHOICE") -> "กรุงศรี"
            upper.contains("AIA") -> "AIA"
            upper.contains("FWD") -> "FWD"
            upper.contains("ALLIANZ") -> "Allianz Ayudhya"
            detectedType == CardType.PASSPORT -> "กรมการกงสุล (Passport)"
            detectedType == CardType.DRIVER_LICENSE -> "กรมการขนส่งทางบก"
            detectedType == CardType.ID_CARD -> "กรมการปกครอง"
            else -> ""
        }

        // 3. Extract Card Number
        val cardNumber = when (detectedType) {
            CardType.CREDIT_CARD -> {
                Regex("\\b([0-9]{4}[\\s-]?[0-9]{4}[\\s-]?[0-9]{4}[\\s-]?[0-9]{3,4})\\b")
                    .find(rawText)?.groupValues?.get(1)?.replace(Regex("[^0-9]"), "")
                    ?.chunked(4)?.joinToString(" ") ?: ""
            }
            CardType.ID_CARD -> {
                Regex("\\b([1-8][\\s-]?[0-9]{4}[\\s-]?[0-9]{5}[\\s-]?[0-9]{2}[\\s-]?[0-9])\\b")
                    .find(rawText)?.groupValues?.get(1)?.replace(Regex("[^0-9]"), "") ?: ""
            }
            CardType.PASSPORT -> {
                Regex("\\b([A-Z]{1,2}[0-9]{7})\\b").find(upper)?.groupValues?.get(1) ?: ""
            }
            else -> {
                Regex("\\b([0-9]{8,16})\\b").find(rawText.replace("-", "").replace(" ", ""))?.groupValues?.get(1) ?: ""
            }
        }

        // 4. Extract Dates (supports dd MMM yyyy, dd/MM/yyyy, MM/YY, both BE & CE!)
        val extractedDates = extractAllDates(rawText)
        var expiryDate: Long? = null
        var issueDate: Long? = null

        // Credit card MM/YY pattern
        val mmYyRegex = Regex("(?:VALID\\s*THRU|EXP(?:IRY|IRES)?|THRU)?\\s*\\b(0[1-9]|1[0-2])\\s*/\\s*([2-4][0-9])\\b")
        val mmYyMatches = mmYyRegex.findAll(upper).toList()
        if (detectedType == CardType.CREDIT_CARD && mmYyMatches.isNotEmpty()) {
            val lastMatch = mmYyMatches.last()
            val m = lastMatch.groupValues[1].toInt()
            val y = 2000 + lastMatch.groupValues[2].toInt()
            expiryDate = endOfMonthMillis(y, m)
        }

        if (extractedDates.isNotEmpty()) {
            val sorted = extractedDates.sorted()
            if (expiryDate == null) expiryDate = sorted.last()
            if (sorted.size >= 2) issueDate = sorted.first()
        }

        // 5. Extract Holder Name (look for MR. / MRS. / MS. / MISS / DR. or uppercase full name line)
        val holderLine = lines.firstOrNull { line ->
            val u = line.uppercase()
            u.startsWith("MR.") || u.startsWith("MRS.") || u.startsWith("MS.") || u.startsWith("MISS ") || u.startsWith("DR.")
        } ?: lines.firstOrNull { line ->
            Regex("^[A-Z]{2,}\\s+[A-Z]{2,}(?:\\s+[A-Z]{2,})?$").matches(line) &&
                !line.contains("PASSPORT") && !line.contains("THAILAND") && !line.contains("DRIVING") &&
                !line.contains("VALID THRU") && !line.contains("CREDIT") && !line.contains("BANK")
        } ?: ""

        val suggestedTitle = when {
            issuer.isNotBlank() && detectedType == CardType.CREDIT_CARD -> "บัตรเครดิต $issuer"
            issuer.isNotBlank() && detectedType == CardType.INSURANCE -> "บัตรประกัน $issuer"
            else -> detectedType.labelTh
        }

        return OcrCardSuggestion(
            detectedType = detectedType,
            title = suggestedTitle,
            issuer = issuer,
            holderName = holderLine,
            cardNumber = cardNumber,
            issueDate = issueDate,
            expiryDate = expiryDate,
            rawText = rawText
        )
    }

    /**
     * Parses raw OCR text from a service receipt or bill to prefill ServiceLog cost & date.
     */
    fun parseReceiptText(rawText: String): OcrReceiptSuggestion {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val title = lines.firstOrNull { it.length in 3..45 } ?: "ใบเสร็จค่าบริการ"

        // Find total amount near keywords like TOTAL, NET, AMOUNT, THB, BAHT, or largest decimal currency number
        val keywordAmountRegex = Regex(
            "(?:GRAND\\s*TOTAL|TOTAL|NET\\s*AMOUNT|AMOUNT|BAHT|THB)[^0-9]{0,12}([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]{2})|[0-9]+\\.[0-9]{2})",
            RegexOption.IGNORE_CASE
        )
        val kwAmount = keywordAmountRegex.findAll(rawText)
            .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
            .maxOrNull()

        val fallbackAmount = Regex("\\b([0-9]{1,3}(?:,[0-9]{3})+\\.[0-9]{2}|[0-9]{2,6}\\.[0-9]{2})\\b")
            .findAll(rawText)
            .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
            .filter { it in 10.0..5_000_000.0 }
            .maxOrNull()

        val dates = extractAllDates(rawText)
        return OcrReceiptSuggestion(
            title = title,
            costAmount = kwAmount ?: fallbackAmount,
            dateMillis = dates.lastOrNull(),
            rawText = rawText
        )
    }

    private fun extractAllDates(text: String): List<Long> {
        val results = mutableListOf<Long>()
        val upper = text.uppercase()

        // 1. dd MMM yyyy (e.g., 15 DEC 2030 or 15 OCT 2028)
        val monthMap = mapOf(
            "JAN" to 1, "FEB" to 2, "MAR" to 3, "APR" to 4, "MAY" to 5, "JUN" to 6,
            "JUL" to 7, "AUG" to 8, "SEP" to 9, "OCT" to 10, "NOV" to 11, "DEC" to 12
        )
        val alphaRegex = Regex("\\b([0-3]?[0-9])\\s+(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*\\s+([12][0-9]{3})\\b")
        alphaRegex.findAll(upper).forEach { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@forEach
            val mo = monthMap[m.groupValues[2]] ?: return@forEach
            var y = m.groupValues[3].toIntOrNull() ?: return@forEach
            if (y in 2400..2700) y -= 543
            if (d in 1..31 && y in 1990..2060) {
                results.add(dateMillis(y, mo, d))
            }
        }

        // 2. dd/MM/yyyy or dd-MM-yyyy or dd.MM.yyyy
        val numRegex = Regex("\\b([0-3]?[0-9])[/\\-.]([01]?[0-9])[/\\-.]([12][0-9]{3})\\b")
        numRegex.findAll(text).forEach { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@forEach
            val mo = m.groupValues[2].toIntOrNull() ?: return@forEach
            var y = m.groupValues[3].toIntOrNull() ?: return@forEach
            if (y in 2400..2700) y -= 543
            if (d in 1..31 && mo in 1..12 && y in 1990..2060) {
                results.add(dateMillis(y, mo, d))
            }
        }

        return results.distinct()
    }

    private fun dateMillis(year: Int, month1Based: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun endOfMonthMillis(year: Int, month1Based: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
