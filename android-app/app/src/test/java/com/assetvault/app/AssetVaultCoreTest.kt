package com.assetvault.app

import com.assetvault.app.ai.AiPhotoCategory
import com.assetvault.app.ai.SmartPhotoAiEngine
import com.assetvault.app.data.model.*
import com.assetvault.app.ocr.VaultOcrEngine
import com.assetvault.app.qr.AssetQrHelper
import com.assetvault.app.updater.GitHubUpdater
import org.junit.Assert.*
import org.junit.Test

class AssetVaultCoreTest {

    @Test
    fun parseThaiBuddhistEraDate_convertsToChristianEra() {
        val ms = FormatUtils.parseDateInput("15/12/2573")
        assertNotNull(ms)
        assertEquals("15/12/2030", FormatUtils.formatDate(ms))
    }

    @Test
    fun parseCreditCardOcr_extractsTypeIssuerNumberAndExpiry() {
        val sample = """
            KTC VISA SIGNATURE
            4532 1234 5678 9012
            VALID THRU 08/29
            MR. CHALERMCHAI B.
        """.trimIndent()
        val sug = VaultOcrEngine.parseCardText(sample)
        assertEquals(CardType.CREDIT_CARD, sug.detectedType)
        assertEquals("KTC", sug.issuer)
        assertTrue(sug.cardNumber.endsWith("9012"))
        assertNotNull(sug.expiryDate)
        assertTrue(FormatUtils.formatDate(sug.expiryDate).endsWith("/2029"))
    }

    @Test
    fun parsePassportOcr_detectsPassportAndExpiry() {
        val sample = """
            THAILAND PASSPORT
            AA1234567
            DATE OF ISSUE 10 JAN 2022
            DATE OF EXPIRY 09 JAN 2032
        """.trimIndent()
        val sug = VaultOcrEngine.parseCardText(sample)
        assertEquals(CardType.PASSPORT, sug.detectedType)
        assertEquals("AA1234567", sug.cardNumber)
        assertEquals("09/01/2032", FormatUtils.formatDate(sug.expiryDate))
    }

    @Test
    fun parseReceiptOcr_extractsAmountAndDate() {
        val sample = """
            B-QUIK SERVICE CENTER
            Date: 26/12/2026
            Engine Oil 5W-30   1,850.00
            GRAND TOTAL        2,450.50
        """.trimIndent()
        val sug = VaultOcrEngine.parseReceiptText(sample)
        assertEquals(2450.50, sug.costAmount ?: 0.0, 0.01)
        assertEquals("26/12/2026", FormatUtils.formatDate(sug.dateMillis))
    }

    @Test
    fun mileagePredictor_calculatesRateAndDays() {
        val dayMs = 86_400_000L
        val now = System.currentTimeMillis()
        val logs = listOf(
            ServiceLog("1", "c1", title = "Oil", performedDate = now - 90 * dayMs, odometerAtService = 20000),
            ServiceLog("2", "c1", title = "Check", performedDate = now, odometerAtService = 24500)
        )
        val rate = FormatUtils.predictMileageRateKmPerMonth(logs, 24500)
        assertNotNull(rate)
        assertEquals(1500.0, rate!!, 100.0)
        val daysTo30k = FormatUtils.predictDaysToTargetKm(24500, 30000, rate)
        assertNotNull(daysTo30k)
        assertTrue(daysTo30k!! in 95L..125L)
    }

    @Test
    fun fuelAnalytics_handlesPartialFillupsAndEvKwh() {
        val dayMs = 86_400_000L
        val base = 1_700_000_000_000L
        // ICE car with 1 baseline full tank, 1 partial top-up, and 1 full tank:
        // Total distance = 600 km, total fuel = 15 + 25 = 40 L => 15.0 km/L, cost = 1500 THB => 2.50 THB/km
        val iceLogs = listOf(
            ServiceLog("1", "c1", title = "Full 1", category = ServiceCategory.FUEL, performedDate = base, odometerAtService = 10000, fuelLiters = 40.0, energyUnit = EnergyUnit.LITER, isFullTank = true, costAmount = 1400.0),
            ServiceLog("2", "c1", title = "Partial", category = ServiceCategory.FUEL, performedDate = base + 5 * dayMs, odometerAtService = 10250, fuelLiters = 15.0, energyUnit = EnergyUnit.LITER, isFullTank = false, costAmount = 550.0),
            ServiceLog("3", "c1", title = "Full 2", category = ServiceCategory.FUEL, performedDate = base + 10 * dayMs, odometerAtService = 10600, fuelLiters = 25.0, energyUnit = EnergyUnit.LITER, isFullTank = true, costAmount = 950.0)
        )
        val ice = FormatUtils.computeFuelAnalytics(iceLogs)
        assertNotNull(ice)
        assertEquals(EnergyUnit.LITER, ice!!.dominantUnit)
        assertEquals(15.0, ice.avgEfficiency ?: 0.0, 0.01)
        assertEquals(2.5, ice.avgCostPerKm ?: 0.0, 0.01)

        // EV car charging in kWh: 350 km / 50 kWh = 7.0 km/kWh, 350 THB => 1.00 THB/km
        val evLogs = listOf(
            ServiceLog("e1", "ev1", title = "Charge 1", category = ServiceCategory.FUEL, performedDate = base, odometerAtService = 5000, fuelLiters = 45.0, energyUnit = EnergyUnit.KWH, isFullTank = true, costAmount = 315.0),
            ServiceLog("e2", "ev1", title = "Charge 2", category = ServiceCategory.FUEL, performedDate = base + 7 * dayMs, odometerAtService = 5350, fuelLiters = 50.0, energyUnit = EnergyUnit.KWH, isFullTank = true, costAmount = 350.0)
        )
        val ev = FormatUtils.computeFuelAnalytics(evLogs)
        assertNotNull(ev)
        assertEquals(EnergyUnit.KWH, ev!!.dominantUnit)
        assertEquals(7.0, ev.avgEfficiency ?: 0.0, 0.01)
        assertEquals(1.0, ev.avgCostPerKm ?: 0.0, 0.01)
    }

    @Test
    fun qrHelper_roundTripsAssetDeepLink() {
        val uri = AssetQrHelper.encodeAssetUri("asset-home-123")
        assertEquals("assetvault://asset/asset-home-123", uri)
        assertEquals("asset-home-123", AssetQrHelper.parseAssetIdFromQr(uri))
        assertNull(AssetQrHelper.parseAssetIdFromQr("https://example.com/other"))
    }

    @Test
    fun smartPhotoAi_classifiesEvReceiptNameplateTechAndPassportMrz() {
        // 1. EV Charging receipt
        val evRes = SmartPhotoAiEngine.classifyAndExtractFromText(
            "EV STATION PLUZ\nCHARGING 48.5 kWh\nGRAND TOTAL 363.75\n26/12/2026"
        )
        assertEquals(AiPhotoCategory.FUEL_EV_RECEIPT, evRes.category)
        assertEquals(EnergyUnit.KWH, evRes.energyUnit)
        assertEquals(48.5, evRes.energyAmount ?: 0.0, 0.01)
        assertEquals(363.75, evRes.costAmount ?: 0.0, 0.01)

        // 2. Appliance Nameplate Sticker
        val appRes = SmartPhotoAiEngine.classifyAndExtractFromText(
            "DAIKIN INVERTER\nMODEL: FTKZ18YV2S\nS/N: E01928374\n18000 BTU 220V 50Hz R32"
        )
        assertEquals(AiPhotoCategory.APPLIANCE_NAMEPLATE, appRes.category)
        assertTrue(appRes.applianceBrandModel.contains("FTKZ18YV2S"))
        assertEquals("E01928374", appRes.applianceSerial)
        assertTrue(appRes.extractedSpecs.any { it.second.contains("18000 BTU") })

        // 3. Technician Business Card
        val techRes = SmartPhotoAiEngine.classifyAndExtractFromText(
            "ช่างสมชาย ล้างแอร์ด่วน\nTel: 089-123-4567\nLINE ID: @somchaiair"
        )
        assertEquals(AiPhotoCategory.TECH_CONTACT, techRes.category)
        assertEquals("0891234567", techRes.techPhone)
        assertEquals("@somchaiair", techRes.techLineId)

        // 4. Passport MRZ 2-line decode
        val passRes = SmartPhotoAiEngine.classifyAndExtractFromText(
            "PASSPORT THAILAND\nP<THABUNMA<<CHALERMCHAI<<<<<<<<<<<<<<<<<<<<<\nAB12345674THA9001015M3205158<<<<<<<<<<<<<<<2"
        )
        assertEquals(AiPhotoCategory.CARD, passRes.category)
        assertEquals(CardType.PASSPORT, passRes.cardSuggestion?.detectedType)
        assertEquals("AB1234567", passRes.cardSuggestion?.cardNumber)
        assertEquals("15/05/2032", FormatUtils.formatDate(passRes.cardSuggestion?.expiryDate))
    }

    @Test
    fun githubUpdater_comparesSemanticVersionsAccurately() {
        assertTrue(GitHubUpdater.isNewerVersion("v1.4.1", "1.4.0"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.5.0", "1.4.9"))
        assertTrue(GitHubUpdater.isNewerVersion("v2.0.0", "1.9.9"))
        assertFalse(GitHubUpdater.isNewerVersion("v1.4.0", "1.4.0"))
        assertFalse(GitHubUpdater.isNewerVersion("v1.3.9", "1.4.0"))
    }
}
