package com.assetvault.app.data.model

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class AssetType(val labelTh: String) {
    HOME("บ้าน / ที่อยู่อาศัย"),
    CAR("รถยนต์ / ยานพาหนะ"),
    APPLIANCE("อุปกรณ์ในบ้าน"),
    POLICY("กรมธรรม์ / สัญญา")
}

enum class CardType(val labelTh: String, val defaultAlertDays: String) {
    ID_CARD("บัตรประชาชน", "60,30,7,1"),
    DRIVER_LICENSE("ใบขับขี่", "60,30,7,1"),
    PASSPORT("พาสปอร์ต", "180,90,60,30,7"),
    CREDIT_CARD("บัตรเครดิต / เดบิต", "60,30,7,1"),
    INSURANCE("บัตรประกันสุขภาพ", "60,30,7,1"),
    MEMBER("บัตรสมาชิก / อื่นๆ", "30,7,1")
}

enum class ServiceCategory(val labelTh: String) {
    MAINTENANCE("บำรุงรักษา"),
    INSURANCE("ประกันภัย"),
    TAX("ภาษี / พ.ร.บ."),
    REPAIR("ซ่อมแซม"),
    FUEL("น้ำมัน / ชาร์จ EV"),
    UPGRADE("ต่อเติม / อะไหล่")
}

enum class EnergyUnit(val labelTh: String, val unitShort: String, val efficiencyUnit: String) {
    LITER("น้ำมัน (ลิตร)", "ลิตร", "กม./ลิตร"),
    KWH("ชาร์จ EV (kWh)", "kWh", "กม./kWh")
}

enum class WatermarkColor(val labelTh: String, val hex: String) {
    BLUE("น้ำเงินทางการ", "#1D4ED8"),
    RED("แดงชัดเจน", "#DC2626"),
    GRAY("เทาสุภาพ", "#4B5563")
}

enum class TriggerType(val labelTh: String) {
    DATE_ONLY("ตามเวลา"),
    MILEAGE_ONLY("ตามเลขไมล์"),
    BOTH("เวลา หรือ ระยะทาง (อย่างใดถึงก่อน)")
}

enum class UrgencyLevel {
    OVERDUE,
    URGENT_7D,
    SOON_30D,
    OK
}

data class Asset(
    val id: String,
    val parentAssetId: String? = null,
    val type: AssetType,
    val name: String,
    val subtitle: String = "",
    val purchaseDate: Long? = null,
    val purchasePrice: Double = 0.0,
    val warrantyEndDate: Long? = null,
    val currentOdometer: Int = 0,
    val notes: String = "",
    val isArchived: Boolean = false,
    val deleted: Boolean = false,
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class AssetSpec(
    val id: String,
    val assetId: String,
    val specKey: String,
    val specValue: String,
    val category: String = "ทั่วไป",
    val deleted: Boolean = false,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ReminderRule(
    val id: String,
    val assetId: String,
    val title: String,
    val triggerType: TriggerType = TriggerType.DATE_ONLY,
    val intervalMonths: Int = 0,
    val intervalKm: Int = 0,
    val nextDueDate: Long? = null,
    val nextDueOdometer: Int? = null,
    val alertDaysBefore: String = "60,30,7,1",
    val isActive: Boolean = true,
    val deleted: Boolean = false,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ServiceLog(
    val id: String,
    val assetId: String,
    val reminderRuleId: String? = null,
    val techId: String? = null,
    val title: String,
    val category: ServiceCategory = ServiceCategory.MAINTENANCE,
    val performedDate: Long = System.currentTimeMillis(),
    val odometerAtService: Int? = null,
    val fuelLiters: Double? = null,
    val energyUnit: EnergyUnit = EnergyUnit.LITER,
    val isFullTank: Boolean = true,
    val costAmount: Double = 0.0,
    val notes: String = "",
    val deleted: Boolean = false,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class FuelSessionPoint(
    val dateMillis: Long,
    val odometer: Int,
    val distanceKm: Int,
    val energyAmount: Double,
    val efficiencyKmPerUnit: Double,
    val costPerKm: Double,
    val unit: EnergyUnit
)

data class FuelAnalyticsSummary(
    val dominantUnit: EnergyUnit,
    val sessionCount: Int,
    val totalCost: Double,
    val totalEnergy: Double,
    val totalDistanceKm: Int,
    val avgEfficiency: Double?,
    val avgCostPerKm: Double?,
    val avgPricePerUnit: Double?,
    val points: List<FuelSessionPoint>
)

data class CardItem(
    val id: String,
    val assetId: String? = null,
    val cardType: CardType,
    val title: String,
    val issuer: String = "",
    val holderName: String = "",
    val cardNumber: String = "",
    val last4: String = "",
    val issueDate: Long? = null,
    val expiryDate: Long? = null,
    val alertDaysBefore: String = cardType.defaultAlertDays,
    val frontImagePath: String? = null,
    val backImagePath: String? = null,
    val ocrRawText: String = "",
    val notes: String = "",
    val deleted: Boolean = false,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ContactTech(
    val id: String,
    val name: String,
    val specialty: String,
    val phone: String = "",
    val lineId: String = "",
    val notes: String = "",
    val deleted: Boolean = false,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class AttachmentItem(
    val id: String,
    val assetId: String? = null,
    val serviceLogId: String? = null,
    val cardId: String? = null,
    val filePath: String,
    val mimeType: String,
    val label: String,
    val ocrText: String = "",
    val isProtected: Boolean = false,
    val sizeBytes: Long = 0,
    val deleted: Boolean = false,
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

data class UpcomingItem(
    val id: String,
    val sourceType: String, // "REMINDER" | "CARD" | "WARRANTY"
    val refId: String,
    val assetId: String?,
    val title: String,
    val subtitle: String,
    val dueDate: Long?,
    val daysRemaining: Long?,
    val kmRemaining: Int?,
    val urgency: UrgencyLevel
)

data class CategoryExpense(
    val category: ServiceCategory,
    val totalAmount: Double
)

data class VaultSnapshot(
    val assets: List<Asset> = emptyList(),
    val specs: List<AssetSpec> = emptyList(),
    val reminders: List<ReminderRule> = emptyList(),
    val logs: List<ServiceLog> = emptyList(),
    val cards: List<CardItem> = emptyList(),
    val techs: List<ContactTech> = emptyList(),
    val attachments: List<AttachmentItem> = emptyList()
)

data class SyncStatusState(
    val isConfigured: Boolean = false,
    val isUnlocked: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncTime: Long = 0L,
    val remoteRecordsActive: Int = 0,
    val remoteBlobsCount: Int = 0,
    val message: String = "พร้อมซิงค์แบบเข้ารหัส E2EE (Cloudflare D1)"
)

data class OcrCardSuggestion(
    val detectedType: CardType = CardType.ID_CARD,
    val title: String = "",
    val issuer: String = "",
    val holderName: String = "",
    val cardNumber: String = "",
    val issueDate: Long? = null,
    val expiryDate: Long? = null,
    val rawText: String = ""
)

data class OcrReceiptSuggestion(
    val title: String = "",
    val costAmount: Double? = null,
    val dateMillis: Long? = null,
    val rawText: String = ""
)

object FormatUtils {
    private val thLocale = Locale("th", "TH")
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)

    @Volatile
    var preferBuddhistEra: Boolean = true

    fun formatDate(millis: Long?): String {
        if (millis == null || millis <= 0L) return "-"
        return dateFmt.format(Date(millis))
    }

    fun formatDateThaiBe(millis: Long?): String {
        if (millis == null || millis <= 0L) return "-"
        if (!preferBuddhistEra) return formatDate(millis)
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val m = cal.get(Calendar.MONTH) + 1
        val yBe = cal.get(Calendar.YEAR) + 543
        return "%02d/%02d/%04d".format(d, m, yBe)
    }

    fun parseDateInput(text: String): Long? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val parts = clean.split("/", "-", ".")
        if (parts.size != 3) return null
        val a = parts[0].toIntOrNull() ?: return null
        val b = parts[1].toIntOrNull() ?: return null
        var c = parts[2].toIntOrNull() ?: return null
        // Support yyyy-MM-dd or dd/MM/yyyy (both CE & BE)
        val (day, month, rawYear) = if (a > 1900) Triple(c, b, a) else Triple(a, b, c)
        var year = rawYear
        if (year in 2400..2700) year -= 543
        if (year < 100) year += 2000
        if (month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun formatThb(amount: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
        }
        return "฿${nf.format(amount)}"
    }

    fun formatKm(km: Int): String {
        val nf = NumberFormat.getNumberInstance(Locale.US)
        return "${nf.format(km)} กม."
    }

    fun daysUntil(targetMillis: Long?, now: Long = System.currentTimeMillis()): Long? {
        if (targetMillis == null || targetMillis <= 0L) return null
        return TimeUnit.MILLISECONDS.toDays(targetMillis - now)
    }

    fun computeUrgency(daysLeft: Long?, kmLeft: Int?): UrgencyLevel {
        if ((daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft <= 0)) {
            return UrgencyLevel.OVERDUE
        }
        if ((daysLeft != null && daysLeft <= 7) || (kmLeft != null && kmLeft <= 500)) {
            return UrgencyLevel.URGENT_7D
        }
        if ((daysLeft != null && daysLeft <= 30) || (kmLeft != null && kmLeft <= 1500)) {
            return UrgencyLevel.SOON_30D
        }
        return UrgencyLevel.OK
    }

    fun maskCardNumber(number: String, last4: String): String {
        val digits = number.filter { it.isDigit() }
        val tail = if (last4.isNotBlank()) last4 else digits.takeLast(4)
        return if (tail.isNotBlank()) "•••• •••• •••• $tail" else "ยังไม่ได้ระบุเลขบัตร"
    }

    fun addMonths(fromMillis: Long, months: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = fromMillis
            add(Calendar.MONTH, months)
        }
        return cal.timeInMillis
    }

    /**
     * Predicts average km/month from odometer history and estimates next service date.
     */
    fun predictMileageRateKmPerMonth(logs: List<ServiceLog>, currentOdometer: Int): Double? {
        val points = logs.mapNotNull { l ->
            val odo = l.odometerAtService
            if (odo != null && odo > 0) Pair(l.performedDate, odo) else null
        }.sortedBy { it.first }
        if (points.isEmpty()) return null
        val earliest = points.first()
        val latest = if (currentOdometer > points.last().second) {
            Pair(System.currentTimeMillis(), currentOdometer)
        } else {
            points.last()
        }
        val days = TimeUnit.MILLISECONDS.toDays(latest.first - earliest.first).coerceAtLeast(1)
        val deltaKm = latest.second - earliest.second
        if (deltaKm <= 0 || days < 7) return null
        return (deltaKm.toDouble() / days.toDouble()) * 30.0
    }

    fun predictDaysToTargetKm(currentOdometer: Int, targetOdometer: Int, kmPerMonth: Double?): Long? {
        if (kmPerMonth == null || kmPerMonth <= 10.0) return null
        val remaining = targetOdometer - currentOdometer
        if (remaining <= 0) return 0L
        return ((remaining / kmPerMonth) * 30.0).roundToInt().toLong()
    }

    /**
     * Computes Fuel (km/L) and EV (km/kWh) efficiency & THB/km running cost from service logs.
     * Accurately accumulates partial fill-ups/charges until the next full tank / 100% charge.
     */
    fun computeFuelAnalytics(logs: List<ServiceLog>): FuelAnalyticsSummary? {
        val fuelLogs = logs
            .filter { !it.deleted && it.category == ServiceCategory.FUEL }
            .sortedWith(compareBy<ServiceLog> { it.performedDate }.thenBy { it.odometerAtService ?: 0 })
        if (fuelLogs.isEmpty()) return null

        val kwhCount = fuelLogs.count { it.energyUnit == EnergyUnit.KWH }
        val dominantUnit = if (kwhCount > fuelLogs.size / 2) EnergyUnit.KWH else EnergyUnit.LITER

        val totalCost = fuelLogs.sumOf { it.costAmount }
        val totalEnergy = fuelLogs.mapNotNull { it.fuelLiters }.filter { it > 0.0 }.sum()
        val avgPricePerUnit = if (totalEnergy > 0.0) totalCost / totalEnergy else null

        val points = mutableListOf<FuelSessionPoint>()
        var lastFullOdo: Int? = null
        var accEnergy = 0.0
        var accCost = 0.0

        for (log in fuelLogs) {
            val odo = log.odometerAtService ?: continue
            val amount = log.fuelLiters ?: 0.0
            if (lastFullOdo == null) {
                if (log.isFullTank) {
                    lastFullOdo = odo
                    accEnergy = 0.0
                    accCost = 0.0
                }
                continue
            }
            accEnergy += amount
            accCost += log.costAmount
            if (log.isFullTank) {
                val dist = odo - lastFullOdo
                if (dist > 0 && accEnergy > 0.0) {
                    points.add(
                        FuelSessionPoint(
                            dateMillis = log.performedDate,
                            odometer = odo,
                            distanceKm = dist,
                            energyAmount = accEnergy,
                            efficiencyKmPerUnit = dist.toDouble() / accEnergy,
                            costPerKm = accCost / dist.toDouble(),
                            unit = log.energyUnit
                        )
                    )
                }
                lastFullOdo = odo
                accEnergy = 0.0
                accCost = 0.0
            }
        }

        val totalTrackedDist = points.sumOf { it.distanceKm }
        val totalTrackedEnergy = points.sumOf { it.energyAmount }
        val totalTrackedCost = points.sumOf { it.costPerKm * it.distanceKm }

        val avgEff = if (totalTrackedDist > 0 && totalTrackedEnergy > 0.0) {
            totalTrackedDist.toDouble() / totalTrackedEnergy
        } else null
        val avgCostKm = if (totalTrackedDist > 0 && totalTrackedCost > 0.0) {
            totalTrackedCost / totalTrackedDist.toDouble()
        } else null

        return FuelAnalyticsSummary(
            dominantUnit = dominantUnit,
            sessionCount = fuelLogs.size,
            totalCost = totalCost,
            totalEnergy = totalEnergy,
            totalDistanceKm = totalTrackedDist,
            avgEfficiency = avgEff,
            avgCostPerKm = avgCostKm,
            avgPricePerUnit = avgPricePerUnit,
            points = points
        )
    }
}

object ThaiTemplates {
    val carSpecs = listOf(
        "ทะเบียนรถ" to "ข้อมูลรถ",
        "เลขตัวถัง (VIN)" to "ข้อมูลรถ",
        "ขนาดยาง / ลมยาง" to "อะไหล่",
        "รุ่นแบตเตอรี่" to "อะไหล่",
        "เบอร์น้ำมันเครื่อง" to "อะไหล่",
        "ศูนย์บริการประจำ" to "บริการ",
        "เบอร์เคลมประกันฉุกเฉิน" to "ประกันภัย",
        "เลขกรมธรรม์ประกันรถ" to "ประกันภัย"
    )

    val homeSpecs = listOf(
        "รหัสสีทาบ้าน (ภายใน/ภายนอก)" to "ตกแต่ง",
        "ขนาดบานหน้าต่าง / ผ้าม่าน" to "ตกแต่ง",
        "หมายเลขผู้ใช้ไฟฟ้า (MEA/PEA)" to "สาธารณูปโภค",
        "หมายเลขผู้ใช้น้ำประปา (MWA/PWA)" to "สาธารณูปโภค",
        "รุ่นไส้กรองน้ำดื่ม" to "อุปกรณ์",
        "รุ่นปั๊มน้ำ / ถังเก็บน้ำ" to "อุปกรณ์",
        "รหัส Wi-Fi / กล้องวงจรปิด" to "ระบบบ้าน",
        "เบอร์นิติบุคคล / รปภ." to "ติดต่อด่วน"
    )

    val applianceSpecs = listOf(
        "ยี่ห้อ / รุ่น (Model)" to "ข้อมูลเครื่อง",
        "หมายเลขเครื่อง (Serial No.)" to "ข้อมูลเครื่อง",
        "ร้านที่ซื้อ" to "การรับประกัน",
        "เบอร์ศูนย์บริการ" to "การรับประกัน"
    )
}
