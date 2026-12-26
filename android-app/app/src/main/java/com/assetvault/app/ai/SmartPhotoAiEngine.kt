package com.assetvault.app.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.assetvault.app.data.model.*
import com.assetvault.app.ocr.VaultOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

enum class AiPhotoCategory(val labelTh: String, val subtitleTh: String) {
    CARD("บัตรสำคัญ / เอกสารประจำตัว", "เก็บเข้าคลังบัตร + แจ้งเตือนวันหมดอายุ"),
    FUEL_EV_RECEIPT("ใบเสร็จน้ำมัน / ชาร์จ EV", "ลงบันทึกเชื้อเพลิง + คำนวณอัตราสิ้นเปลือง"),
    SERVICE_RECEIPT("ใบเสร็จซ่อมบำรุง / บิลค่าบริการ", "ลงประวัติค่าใช้จ่าย + แนบรูปใบเสร็จ"),
    APPLIANCE_NAMEPLATE("ป้ายรุ่นเครื่องใช้ไฟฟ้า", "สร้างรายการอุปกรณ์ + แยกสเปกอัตโนมัติ"),
    TECH_CONTACT("นามบัตรช่าง / ศูนย์บริการ", "บันทึกลงสมุดช่างคู่ใจพร้อมเบอร์และ LINE"),
    DOCUMENT("เอกสาร / กรมธรรม์ทั่วไป", "เก็บเข้าคลังเอกสารของบ้านหรือรถ")
}

data class AiPhotoTriageResult(
    val imagePath: String,
    val category: AiPhotoCategory,
    val confidencePercent: Int,
    val engineLabel: String, // "On-Device AI" | "Gemini Vision AI"
    val summaryTh: String,
    val rawText: String,
    // Card payload
    val cardSuggestion: OcrCardSuggestion? = null,
    // Receipt / Fuel payload
    val logTitle: String = "",
    val logCategory: ServiceCategory = ServiceCategory.MAINTENANCE,
    val costAmount: Double? = null,
    val energyAmount: Double? = null,
    val energyUnit: EnergyUnit = EnergyUnit.LITER,
    val dateMillis: Long? = null,
    // Appliance nameplate payload
    val applianceName: String = "",
    val applianceBrandModel: String = "",
    val applianceSerial: String = "",
    val extractedSpecs: List<Pair<String, String>> = emptyList(),
    // Technician payload
    val techName: String = "",
    val techSpecialty: String = "",
    val techPhone: String = "",
    val techLineId: String = ""
)

/**
 * Hybrid AI Photo Triage & Smart Extractor:
 * - Default: 100% On-Device Offline AI (ML Kit OCR + multi-signal classifier + MRZ/Thai extractors)
 * - Optional Boost: Gemini 2.5 Flash Multimodal Vision API when user provides their own API key in Settings
 *   (superior for Thai script, handwritten repair bills, PromptPay slips, and Thai ID cards).
 */
object SmartPhotoAiEngine {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    suspend fun analyzeSavedImage(
        context: Context,
        savedImageFile: File,
        geminiApiKey: String? = null
    ): AiPhotoTriageResult = withContext(Dispatchers.IO) {
        // 1. Try Gemini Vision AI if user enabled & configured their API key
        val cleanKey = geminiApiKey?.trim().orEmpty()
        if (cleanKey.length >= 20 && savedImageFile.exists() && savedImageFile.length() <= 4_000_000) {
            val cloudResult = runCatching {
                analyzeWithGeminiVision(savedImageFile, cleanKey)
            }.getOrNull()
            if (cloudResult != null) return@withContext cloudResult
        }

        // 2. Always-available 100% Offline On-Device AI fallback/default
        val rawOcr = runCatching {
            VaultOcrEngine.recognizeTextFromUri(context, Uri.fromFile(savedImageFile))
        }.getOrDefault("")
        classifyAndExtractFromText(rawOcr, savedImageFile.absolutePath)
    }

    /**
     * Pure deterministic On-Device AI classifier & structured extractor (also directly unit-testable).
     */
    fun classifyAndExtractFromText(
        rawText: String,
        imagePath: String = ""
    ): AiPhotoTriageResult {
        val upper = rawText.uppercase()
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }

        // Compute multi-signal category scores
        var scoreCard = 0
        var scoreFuel = 0
        var scoreReceipt = 0
        var scoreAppliance = 0
        var scoreTech = 0

        // --- Signal 1: Cards & IDs ---
        if (upper.contains("PASSPORT") || Regex("P<[A-Z]{3}").containsMatchIn(upper)) scoreCard += 90
        if (upper.contains("DRIVING") || upper.contains("DRIVER") || upper.contains("LICENCE") || upper.contains("LICENSE")) scoreCard += 80
        if (upper.contains("THAI NATIONAL") || upper.contains("IDENTIFICATION CARD") || rawText.contains("บัตรประจำตัวประชาชน")) scoreCard += 90
        if (upper.contains("VISA") || upper.contains("MASTERCARD") || upper.contains("JCB") || upper.contains("VALID THRU")) scoreCard += 75
        if (Regex("\\b[1-8][\\s-]?[0-9]{4}[\\s-]?[0-9]{5}[\\s-]?[0-9]{2}[\\s-]?[0-9]\\b").containsMatchIn(rawText)) scoreCard += 65
        if (Regex("\\b(?:4|5|3)[0-9]{3}[\\s-]?[0-9]{4}[\\s-]?[0-9]{4}[\\s-]?[0-9]{3,4}\\b").containsMatchIn(upper)) scoreCard += 70

        // --- Signal 2: Fuel & EV Charging Receipts ---
        val fuelStations = listOf("PTT", "BANGCHAK", "SHELL", "CALTEX", "ESSO", "SUSCO", "PT STATION", "GASOHOL", "DIESEL", "BENZINE", "E20", "E85")
        val evKeywords = listOf("EV STATION", "PLUZ", "PEA VOLTA", "EA ANYWHERE", "ALTERVIM", "SHARGE", "ELEX", "SUPERCHARGER", "KWH", "KW/H", "CHARGING")
        if (fuelStations.any { upper.contains(it) }) scoreFuel += 65
        if (evKeywords.any { upper.contains(it) }) scoreFuel += 75
        if (Regex("([0-9]+(?:\\.[0-9]+)?)\\s*(?:L|LTR|LITRE|LITER|ลิตร|KWH)", RegexOption.IGNORE_CASE).containsMatchIn(rawText)) scoreFuel += 40

        // --- Signal 3: Service / Repair / Store / Bank Receipts ---
        val receiptKeywords = listOf("TAX INVOICE", "RECEIPT", "GRAND TOTAL", "SUBTOTAL", "VAT", "TOTAL", "B-QUIK", "COCKPIT", "AUTOBACS", "HOMEPRO", "GLOBAL HOUSE", "THAI WATSADU", "ใบเสร็จ", "ใบกำกับภาษี", "ยอดสุทธิ", "โอนเงินสำเร็จ", "จำนวนเงิน")
        receiptKeywords.forEach { kw -> if (upper.contains(kw) || rawText.contains(kw)) scoreReceipt += 28 }
        val receiptParsed = VaultOcrEngine.parseReceiptText(rawText)
        if (receiptParsed.costAmount != null) scoreReceipt += 25

        // --- Signal 4: Appliance Nameplate Stickers ---
        val applianceKeywords = listOf("MODEL", "S/N", "SERIAL", "BTU", "220V", "220-240V", "50HZ", "R32", "R410A", "INVERTER", "WATT", "RATED", "DAIKIN", "MITSUBISHI", "PANASONIC", "SAMSUNG", "LG", "HITACHI", "SHARP", "HAIER", "TOSHIBA", "COWAY", "MAZDA", "HONDA")
        val applianceHits = applianceKeywords.count { upper.contains(it) }
        if (applianceHits >= 2) scoreAppliance += applianceHits * 25
        if (Regex("(?:MODEL|MOD\\.?|TYPE)\\s*[:\\-]?\\s*[A-Z0-9\\-]{4,}", RegexOption.IGNORE_CASE).containsMatchIn(upper)) scoreAppliance += 40
        if (Regex("(?:S/N|SERIAL\\s*(?:NO\\.?)?)\\s*[:\\-]?\\s*[A-Z0-9\\-]{5,}", RegexOption.IGNORE_CASE).containsMatchIn(upper)) scoreAppliance += 45

        // --- Signal 5: Technician Business Cards ---
        val phoneMatch = Regex("(?:0[689][0-9][\\s-]?[0-9]{3}[\\s-]?[0-9]{4}|02[\\s-]?[0-9]{3}[\\s-]?[0-9]{4})").find(rawText)
        val lineMatch = Regex("(?:LINE\\s*(?:ID)?|@)\\s*[:\\-]?\\s*(@?[a-zA-Z0-9._-]{3,28})", RegexOption.IGNORE_CASE).find(rawText)
        val techKeywords = listOf("LINE", "TEL", "MOBILE", "CALL", "SERVICE", "REPAIR", "AIR", "ช่าง", "ซ่อม", "ล้างแอร์", "ประปา", "ไฟฟ้า", "ศูนย์บริการ", "อู่")
        if (phoneMatch != null) scoreTech += 45
        if (lineMatch != null) scoreTech += 35
        techKeywords.forEach { kw -> if (upper.contains(kw) || rawText.contains(kw)) scoreTech += 16 }
        // Don't misclassify a receipt with a store phone number as a business card
        if (scoreReceipt >= 55 || scoreFuel >= 65) scoreTech -= 40

        val ranked = listOf(
            AiPhotoCategory.CARD to scoreCard,
            AiPhotoCategory.FUEL_EV_RECEIPT to scoreFuel,
            AiPhotoCategory.APPLIANCE_NAMEPLATE to scoreAppliance,
            AiPhotoCategory.SERVICE_RECEIPT to scoreReceipt,
            AiPhotoCategory.TECH_CONTACT to scoreTech
        ).sortedByDescending { it.second }

        val top = ranked.first()
        val chosenCategory = if (top.second < 35) AiPhotoCategory.DOCUMENT else top.first
        val confidence = when {
            top.second >= 90 -> 94
            top.second >= 65 -> 86
            top.second >= 40 -> 76
            else -> 60
        }

        return when (chosenCategory) {
            AiPhotoCategory.CARD -> {
                val cardSug = enhanceCardWithMrz(VaultOcrEngine.parseCardText(rawText), rawText)
                AiPhotoTriageResult(
                    imagePath = imagePath,
                    category = AiPhotoCategory.CARD,
                    confidencePercent = confidence,
                    engineLabel = "On-Device AI",
                    summaryTh = "ตรวจพบ ${cardSug.detectedType.labelTh}" +
                        if (cardSug.cardNumber.isNotBlank()) " • เลขที่ลงท้าย ${cardSug.cardNumber.takeLast(4)}" else "",
                    rawText = rawText,
                    cardSuggestion = cardSug
                )
            }

            AiPhotoCategory.FUEL_EV_RECEIPT -> {
                val isEv = evKeywords.any { upper.contains(it) }
                val energyUnit = if (isEv) EnergyUnit.KWH else EnergyUnit.LITER
                val energyAmt = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*(?:KWH|KW/H|L|LTR|LITRE|LITER|ลิตร)", RegexOption.IGNORE_CASE)
                    .find(rawText)?.groupValues?.get(1)?.toDoubleOrNull()
                val station = lines.firstOrNull { l ->
                    (fuelStations + evKeywords).any { l.uppercase().contains(it) }
                } ?: if (isEv) "ชาร์จ EV" else "เติมน้ำมัน"

                AiPhotoTriageResult(
                    imagePath = imagePath,
                    category = AiPhotoCategory.FUEL_EV_RECEIPT,
                    confidencePercent = confidence,
                    engineLabel = "On-Device AI",
                    summaryTh = buildString {
                        append(if (isEv) "สลิปชาร์จ EV" else "สลิปเติมน้ำมัน")
                        if (energyAmt != null) append(" • $energyAmt ${energyUnit.unitShort}")
                        if (receiptParsed.costAmount != null) append(" • ${FormatUtils.formatThb(receiptParsed.costAmount)}")
                    },
                    rawText = rawText,
                    logTitle = station.take(40),
                    logCategory = ServiceCategory.FUEL,
                    costAmount = receiptParsed.costAmount,
                    energyAmount = energyAmt,
                    energyUnit = energyUnit,
                    dateMillis = receiptParsed.dateMillis
                )
            }

            AiPhotoCategory.SERVICE_RECEIPT -> {
                val cat = when {
                    upper.contains("INSURANCE") || rawText.contains("ประกัน") -> ServiceCategory.INSURANCE
                    rawText.contains("พ.ร.บ.") || rawText.contains("ภาษี") -> ServiceCategory.TAX
                    rawText.contains("ซ่อม") || upper.contains("REPAIR") -> ServiceCategory.REPAIR
                    else -> ServiceCategory.MAINTENANCE
                }
                AiPhotoTriageResult(
                    imagePath = imagePath,
                    category = AiPhotoCategory.SERVICE_RECEIPT,
                    confidencePercent = confidence,
                    engineLabel = "On-Device AI",
                    summaryTh = "ใบเสร็จ: ${receiptParsed.title.take(26)}" +
                        (receiptParsed.costAmount?.let { " • ${FormatUtils.formatThb(it)}" } ?: ""),
                    rawText = rawText,
                    logTitle = receiptParsed.title,
                    logCategory = cat,
                    costAmount = receiptParsed.costAmount,
                    dateMillis = receiptParsed.dateMillis
                )
            }

            AiPhotoCategory.APPLIANCE_NAMEPLATE -> {
                val brands = listOf("DAIKIN", "MITSUBISHI", "PANASONIC", "SAMSUNG", "LG", "HITACHI", "SHARP", "HAIER", "TOSHIBA", "COWAY", "HATARI", "ELECTROLUX", "CARRIER")
                val brand = brands.firstOrNull { upper.contains(it) } ?: ""
                val model = Regex("(?:MODEL|MOD\\.?|MODEL\\s*NO\\.?)\\s*[:\\-]?\\s*([A-Z0-9\\-/]{4,24})", RegexOption.IGNORE_CASE)
                    .find(rawText)?.groupValues?.get(1)?.trim() ?: ""
                val serial = Regex("(?:S/N|SERIAL\\s*(?:NO\\.?)?)\\s*[:\\-]?\\s*([A-Z0-9\\-]{5,24})", RegexOption.IGNORE_CASE)
                    .find(rawText)?.groupValues?.get(1)?.trim() ?: ""
                val btu = Regex("([0-9]{4,5})\\s*BTU", RegexOption.IGNORE_CASE).find(rawText)?.groupValues?.get(1)
                val watt = Regex("([0-9]{2,5})\\s*W(?:ATT)?\\b", RegexOption.IGNORE_CASE).find(rawText)?.groupValues?.get(1)

                val specs = mutableListOf<Pair<String, String>>()
                if (brand.isNotBlank() || model.isNotBlank()) specs.add("ยี่ห้อ / รุ่น (Model)" to "$brand $model".trim())
                if (serial.isNotBlank()) specs.add("หมายเลขเครื่อง (Serial No.)" to serial)
                if (btu != null) specs.add("ขนาดทำความเย็น" to "$btu BTU")
                if (watt != null) specs.add("กำลังไฟฟ้า" to "$watt W")

                val guessName = when {
                    btu != null || upper.contains("R32") || upper.contains("AIR") -> "แอร์ ${brand.ifBlank { "ในบ้าน" }}".trim()
                    brand.isNotBlank() -> "เครื่องใช้ไฟฟ้า $brand"
                    else -> "อุปกรณ์ในบ้าน"
                }

                AiPhotoTriageResult(
                    imagePath = imagePath,
                    category = AiPhotoCategory.APPLIANCE_NAMEPLATE,
                    confidencePercent = confidence,
                    engineLabel = "On-Device AI",
                    summaryTh = "ป้ายรุ่นอุปกรณ์: ${"$brand $model".trim().ifBlank { guessName }}" +
                        if (serial.isNotBlank()) " • S/N $serial" else "",
                    rawText = rawText,
                    applianceName = guessName,
                    applianceBrandModel = "$brand $model".trim(),
                    applianceSerial = serial,
                    extractedSpecs = specs
                )
            }

            AiPhotoCategory.TECH_CONTACT -> {
                val phone = phoneMatch?.value?.replace(Regex("[^0-9]"), "") ?: ""
                val lineId = lineMatch?.groupValues?.get(1)?.trim() ?: ""
                val name = lines.firstOrNull { it.length in 2..36 && !it.contains(phone) } ?: "ช่าง / ศูนย์บริการ"
                val specialty = when {
                    rawText.contains("แอร์") || upper.contains("AIR") -> "ช่างแอร์"
                    rawText.contains("ประปา") -> "ช่างประปา"
                    rawText.contains("ไฟ") -> "ช่างไฟฟ้า"
                    rawText.contains("อู่") || upper.contains("AUTO") || upper.contains("MOTOR") -> "ศูนย์ / อู่รถยนต์"
                    else -> "ช่าง / บริการทั่วไป"
                }
                AiPhotoTriageResult(
                    imagePath = imagePath,
                    category = AiPhotoCategory.TECH_CONTACT,
                    confidencePercent = confidence,
                    engineLabel = "On-Device AI",
                    summaryTh = "นามบัตร: $name" + if (phone.isNotBlank()) " • $phone" else "",
                    rawText = rawText,
                    techName = name,
                    techSpecialty = specialty,
                    techPhone = phone,
                    techLineId = lineId
                )
            }

            AiPhotoCategory.DOCUMENT -> {
                val docTitle = lines.firstOrNull { it.length in 3..42 } ?: "เอกสารสแกนใหม่"
                AiPhotoTriageResult(
                    imagePath = imagePath,
                    category = AiPhotoCategory.DOCUMENT,
                    confidencePercent = confidence,
                    engineLabel = "On-Device AI",
                    summaryTh = "เอกสารทั่วไป: $docTitle (ค้นหาข้อความ OCR ได้)",
                    rawText = rawText,
                    logTitle = docTitle
                )
            }
        }
    }

    /**
     * Parses Passport Machine Readable Zone (MRZ) 2-line strip for ~100% accurate passport number & expiry!
     */
    private fun enhanceCardWithMrz(base: OcrCardSuggestion, rawText: String): OcrCardSuggestion {
        val mrzLine2 = rawText.lines()
            .map { it.trim().replace(" ", "").uppercase() }
            .firstOrNull { it.length >= 30 && Regex("^[A-Z0-9<]{9}[0-9][A-Z<]{3}[0-9]{6}[0-9][MF<][0-9]{6}").containsMatchIn(it) }
            ?: return base

        val passNum = mrzLine2.substring(0, 9).replace("<", "")
        val expYYMMDD = mrzLine2.substring(21, 27)
        val expYear = 2000 + (expYYMMDD.substring(0, 2).toIntOrNull() ?: 0)
        val expMonth = expYYMMDD.substring(2, 4).toIntOrNull() ?: 1
        val expDay = expYYMMDD.substring(4, 6).toIntOrNull() ?: 1
        val expMillis = FormatUtils.parseDateInput("%02d/%02d/%04d".format(expDay, expMonth, expYear))

        return base.copy(
            detectedType = CardType.PASSPORT,
            cardNumber = passNum.ifBlank { base.cardNumber },
            expiryDate = expMillis ?: base.expiryDate
        )
    }

    /**
     * Optional Gemini 2.5 Flash Vision API call (only used when user explicitly enters their own API Key).
     */
    private fun analyzeWithGeminiVision(file: File, apiKey: String): AiPhotoTriageResult {
        val imgB64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        val prompt = """
            Analyze this image for a Thai Home, Car, and ID Card Vault app.
            Classify into EXACTLY ONE category:
            CARD, FUEL_EV_RECEIPT, SERVICE_RECEIPT, APPLIANCE_NAMEPLATE, TECH_CONTACT, DOCUMENT.
            Extract structured fields accurately (convert Thai Buddhist Era years to CE YYYY-MM-DD in date fields).
            NEVER return credit card CVV codes.
            Respond strictly as JSON with keys:
            {
              "category": "CARD|FUEL_EV_RECEIPT|SERVICE_RECEIPT|APPLIANCE_NAMEPLATE|TECH_CONTACT|DOCUMENT",
              "confidence": 95,
              "summary_th": "short Thai summary",
              "card_type": "ID_CARD|DRIVER_LICENSE|PASSPORT|CREDIT_CARD|INSURANCE|MEMBER",
              "title": "",
              "issuer": "",
              "holder_name": "",
              "card_number": "",
              "issue_date": "YYYY-MM-DD or null",
              "expiry_date": "YYYY-MM-DD or null",
              "log_category": "MAINTENANCE|INSURANCE|TAX|REPAIR|FUEL|UPGRADE",
              "cost_amount": 0,
              "energy_amount": 0,
              "energy_unit": "LITER|KWH",
              "date": "YYYY-MM-DD or null",
              "appliance_name": "",
              "brand_model": "",
              "serial_number": "",
              "specs": [{"k": "", "v": ""}],
              "tech_name": "",
              "tech_specialty": "",
              "tech_phone": "",
              "tech_line_id": ""
            }
        """.trimIndent()

        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().apply {
                    put(JSONObject().put("text", prompt))
                    put(JSONObject().put("inline_data", JSONObject().apply {
                        put("mime_type", "image/jpeg")
                        put("data", imgB64)
                    }))
                })
            ))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("temperature", 0.1)
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
        val req = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        client.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Gemini HTTP ${resp.code}")
            val root = JSONObject(bodyStr)
            val text = root.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
            val j = JSONObject(text)
            val cat = runCatching { AiPhotoCategory.valueOf(j.optString("category", "DOCUMENT")) }
                .getOrDefault(AiPhotoCategory.DOCUMENT)

            val cardType = runCatching { CardType.valueOf(j.optString("card_type", "ID_CARD")) }
                .getOrDefault(CardType.ID_CARD)
            val logCat = runCatching { ServiceCategory.valueOf(j.optString("log_category", "MAINTENANCE")) }
                .getOrDefault(ServiceCategory.MAINTENANCE)
            val eUnit = runCatching { EnergyUnit.valueOf(j.optString("energy_unit", "LITER")) }
                .getOrDefault(EnergyUnit.LITER)

            val specs = mutableListOf<Pair<String, String>>()
            val specsArr = j.optJSONArray("specs")
            if (specsArr != null) {
                for (i in 0 until specsArr.length()) {
                    val s = specsArr.optJSONObject(i) ?: continue
                    val k = s.optString("k").trim()
                    val v = s.optString("v").trim()
                    if (k.isNotBlank() && v.isNotBlank()) specs.add(k to v)
                }
            }

            val cardSug = if (cat == AiPhotoCategory.CARD) {
                OcrCardSuggestion(
                    detectedType = cardType,
                    title = j.optString("title").ifBlank { cardType.labelTh },
                    issuer = j.optString("issuer"),
                    holderName = j.optString("holder_name"),
                    cardNumber = j.optString("card_number"),
                    issueDate = FormatUtils.parseDateInput(j.optString("issue_date")),
                    expiryDate = FormatUtils.parseDateInput(j.optString("expiry_date")),
                    rawText = text
                )
            } else null

            return AiPhotoTriageResult(
                imagePath = file.absolutePath,
                category = cat,
                confidencePercent = j.optInt("confidence", 92).coerceIn(50, 99),
                engineLabel = "Gemini Vision AI",
                summaryTh = j.optString("summary_th").ifBlank { cat.labelTh },
                rawText = text,
                cardSuggestion = cardSug,
                logTitle = j.optString("title"),
                logCategory = if (cat == AiPhotoCategory.FUEL_EV_RECEIPT) ServiceCategory.FUEL else logCat,
                costAmount = j.optDouble("cost_amount", 0.0).takeIf { it > 0.0 },
                energyAmount = j.optDouble("energy_amount", 0.0).takeIf { it > 0.0 },
                energyUnit = eUnit,
                dateMillis = FormatUtils.parseDateInput(j.optString("date")),
                applianceName = j.optString("appliance_name"),
                applianceBrandModel = j.optString("brand_model"),
                applianceSerial = j.optString("serial_number"),
                extractedSpecs = specs,
                techName = j.optString("tech_name"),
                techSpecialty = j.optString("tech_specialty"),
                techPhone = j.optString("tech_phone"),
                techLineId = j.optString("tech_line_id")
            )
        }
    }
}
