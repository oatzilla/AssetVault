package com.assetvault.app.data.repo

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.assetvault.app.data.db.AssetVaultDbHelper
import com.assetvault.app.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class SearchHit(
    val entityId: String,
    val entityType: String,
    val title: String,
    val snippet: String
)

class AssetVaultRepository(
    private val context: Context,
    private val dbHelper: AssetVaultDbHelper
) {
    private val _snapshot = MutableStateFlow(VaultSnapshot())
    val snapshot: StateFlow<VaultSnapshot> = _snapshot.asStateFlow()

    val vaultFilesDir: File
        get() = File(context.filesDir, "vault").apply { mkdirs() }

    init {
        reloadSnapshotSync()
    }

    fun reloadSnapshotSync() {
        val db = dbHelper.readableDatabase
        val assets = queryAssets(db, includeDeleted = false)
        val specs = querySpecs(db, includeDeleted = false)
        val reminders = queryReminders(db, includeDeleted = false)
        val logs = queryLogs(db, includeDeleted = false)
        val cards = queryCards(db, includeDeleted = false)
        val techs = queryTechs(db, includeDeleted = false)
        val attachments = queryAttachments(db, includeDeleted = false)
        _snapshot.value = VaultSnapshot(
            assets = assets,
            specs = specs,
            reminders = reminders,
            logs = logs,
            cards = cards,
            techs = techs,
            attachments = attachments
        )
    }

    fun getAllForSync(): VaultSnapshot {
        val db = dbHelper.readableDatabase
        return VaultSnapshot(
            assets = queryAssets(db, includeDeleted = true),
            specs = querySpecs(db, includeDeleted = true),
            reminders = queryReminders(db, includeDeleted = true),
            logs = queryLogs(db, includeDeleted = true),
            cards = queryCards(db, includeDeleted = true),
            techs = queryTechs(db, includeDeleted = true),
            attachments = queryAttachments(db, includeDeleted = true)
        )
    }

    // ---------- ASSETS ----------
    suspend fun upsertAsset(asset: Asset) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = System.currentTimeMillis()
        val updated = asset.copy(updatedAt = now, version = asset.version + 1)
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("parent_asset_id", updated.parentAssetId)
            put("type", updated.type.name)
            put("name", updated.name)
            put("subtitle", updated.subtitle)
            put("purchase_date", updated.purchaseDate)
            put("purchase_price", updated.purchasePrice)
            put("warranty_end_date", updated.warrantyEndDate)
            put("current_odometer", updated.currentOdometer)
            put("notes", updated.notes)
            put("is_archived", if (updated.isArchived) 1 else 0)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("created_at", updated.createdAt)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("assets", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(db, updated.id, "ASSET", updated.name, "${updated.subtitle} ${updated.notes}", updated.deleted)
        reloadSnapshotSync()
    }

    suspend fun deleteAsset(assetId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.assets.find { it.id == assetId } ?: return@withContext
        upsertAsset(existing.copy(deleted = true))
    }

    // ---------- SPECS ----------
    suspend fun upsertSpec(spec: AssetSpec) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val updated = spec.copy(updatedAt = System.currentTimeMillis(), version = spec.version + 1)
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("asset_id", updated.assetId)
            put("spec_key", updated.specKey)
            put("spec_value", updated.specValue)
            put("category", updated.category)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("asset_specs", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(db, updated.id, "ASSET_SPEC", updated.specKey, "${updated.specValue} ${updated.category}", updated.deleted)
        reloadSnapshotSync()
    }

    suspend fun deleteSpec(specId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.specs.find { it.id == specId } ?: return@withContext
        upsertSpec(existing.copy(deleted = true))
    }

    // ---------- REMINDERS ----------
    suspend fun upsertReminder(rule: ReminderRule) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val updated = rule.copy(updatedAt = System.currentTimeMillis(), version = rule.version + 1)
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("asset_id", updated.assetId)
            put("title", updated.title)
            put("trigger_type", updated.triggerType.name)
            put("interval_months", updated.intervalMonths)
            put("interval_km", updated.intervalKm)
            put("next_due_date", updated.nextDueDate)
            put("next_due_odometer", updated.nextDueOdometer)
            put("alert_days_before", updated.alertDaysBefore)
            put("is_active", if (updated.isActive) 1 else 0)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("reminder_rules", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(db, updated.id, "REMINDER", updated.title, updated.triggerType.labelTh, updated.deleted)
        reloadSnapshotSync()
    }

    suspend fun completeReminder(
        rule: ReminderRule,
        costAmount: Double,
        odometer: Int?,
        notes: String,
        techId: String? = null
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        // 1. Insert ServiceLog
        val log = ServiceLog(
            id = UUID.randomUUID().toString(),
            assetId = rule.assetId,
            reminderRuleId = rule.id,
            techId = techId,
            title = rule.title,
            category = when {
                rule.title.contains("ประกัน") -> ServiceCategory.INSURANCE
                rule.title.contains("ภาษี") || rule.title.contains("พ.ร.บ.") -> ServiceCategory.TAX
                else -> ServiceCategory.MAINTENANCE
            },
            performedDate = now,
            odometerAtService = odometer,
            costAmount = costAmount,
            notes = notes
        )
        upsertServiceLog(log)

        // 2. Advance ReminderRule to next cycle
        val nextDate = if (rule.intervalMonths > 0) FormatUtils.addMonths(now, rule.intervalMonths) else null
        val asset = _snapshot.value.assets.find { it.id == rule.assetId }
        val baseOdo = odometer ?: asset?.currentOdometer ?: 0
        val nextOdo = if (rule.intervalKm > 0 && baseOdo > 0) baseOdo + rule.intervalKm else rule.nextDueOdometer
        val updatedRule = rule.copy(
            nextDueDate = nextDate ?: rule.nextDueDate,
            nextDueOdometer = nextOdo,
            isActive = (rule.intervalMonths > 0 || rule.intervalKm > 0)
        )
        upsertReminder(updatedRule)
    }

    suspend fun deleteReminder(ruleId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.reminders.find { it.id == ruleId } ?: return@withContext
        upsertReminder(existing.copy(deleted = true))
    }

    // ---------- SERVICE LOGS ----------
    suspend fun upsertServiceLog(log: ServiceLog) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val updated = log.copy(updatedAt = System.currentTimeMillis(), version = log.version + 1)
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("asset_id", updated.assetId)
            put("reminder_rule_id", updated.reminderRuleId)
            put("tech_id", updated.techId)
            put("title", updated.title)
            put("category", updated.category.name)
            put("performed_date", updated.performedDate)
            put("odometer_at_service", updated.odometerAtService)
            put("fuel_liters", updated.fuelLiters)
            put("energy_unit", updated.energyUnit.name)
            put("is_full_tank", if (updated.isFullTank) 1 else 0)
            put("cost_amount", updated.costAmount)
            put("notes", updated.notes)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("service_logs", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(db, updated.id, "SERVICE_LOG", updated.title, "${updated.category.labelTh} ${updated.notes}", updated.deleted)

        // Auto-advance car odometer if newer reading is higher
        val odo = updated.odometerAtService
        if (!updated.deleted && odo != null && odo > 0) {
            val asset = _snapshot.value.assets.find { it.id == updated.assetId }
            if (asset != null && odo > asset.currentOdometer) {
                upsertAsset(asset.copy(currentOdometer = odo))
                return@withContext
            }
        }
        reloadSnapshotSync()
    }

    suspend fun deleteServiceLog(logId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.logs.find { it.id == logId } ?: return@withContext
        upsertServiceLog(existing.copy(deleted = true))
    }

    // ---------- CARD & ID VAULT ----------
    suspend fun upsertCard(card: CardItem) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val digits = card.cardNumber.filter { it.isDigit() }
        val derivedLast4 = if (card.last4.isNotBlank()) card.last4 else digits.takeLast(4)
        val updated = card.copy(
            last4 = derivedLast4,
            updatedAt = System.currentTimeMillis(),
            version = card.version + 1
        )
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("asset_id", updated.assetId)
            put("card_type", updated.cardType.name)
            put("title", updated.title)
            put("issuer", updated.issuer)
            put("holder_name", updated.holderName)
            put("card_number", updated.cardNumber)
            put("last4", updated.last4)
            put("issue_date", updated.issueDate)
            put("expiry_date", updated.expiryDate)
            put("alert_days_before", updated.alertDaysBefore)
            put("front_image_path", updated.frontImagePath)
            put("back_image_path", updated.backImagePath)
            put("ocr_raw_text", updated.ocrRawText)
            put("notes", updated.notes)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("card_items", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(
            db,
            updated.id,
            "CARD",
            updated.title,
            "${updated.cardType.labelTh} ${updated.issuer} ${updated.holderName} ${updated.last4} ${updated.notes}",
            updated.deleted
        )
        reloadSnapshotSync()
    }

    suspend fun deleteCard(cardId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.cards.find { it.id == cardId } ?: return@withContext
        upsertCard(existing.copy(deleted = true))
    }

    // ---------- TECHNICIANS ----------
    suspend fun upsertTech(tech: ContactTech) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val updated = tech.copy(updatedAt = System.currentTimeMillis(), version = tech.version + 1)
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("name", updated.name)
            put("specialty", updated.specialty)
            put("phone", updated.phone)
            put("line_id", updated.lineId)
            put("notes", updated.notes)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("contact_techs", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(db, updated.id, "TECH", updated.name, "${updated.specialty} ${updated.phone} ${updated.lineId} ${updated.notes}", updated.deleted)
        reloadSnapshotSync()
    }

    suspend fun deleteTech(techId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.techs.find { it.id == techId } ?: return@withContext
        upsertTech(existing.copy(deleted = true))
    }

    // ---------- ATTACHMENTS (Private Vault Storage) ----------
    suspend fun saveCompressedImageToVault(uri: Uri, prefix: String = "img"): Pair<File, Long> =
        withContext(Dispatchers.IO) {
            val outFile = File(vaultFilesDir, "${prefix}_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bmp = BitmapFactory.decodeStream(input)
                if (bmp != null) {
                    val maxDim = 1600
                    val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                        val ratio = maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat()
                        Bitmap.createScaledBitmap(
                            bmp,
                            (bmp.width * ratio).toInt().coerceAtLeast(1),
                            (bmp.height * ratio).toInt().coerceAtLeast(1),
                            true
                        )
                    } else bmp
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                    }
                    if (scaled !== bmp) scaled.recycle()
                    bmp.recycle()
                }
            }
            Pair(outFile, outFile.length())
        }

    suspend fun saveFileUriToVault(uri: Uri, ext: String = "pdf"): Pair<File, Long> =
        withContext(Dispatchers.IO) {
            val outFile = File(vaultFilesDir, "doc_${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { out -> input.copyTo(out) }
            }
            Pair(outFile, outFile.length())
        }

    suspend fun upsertAttachment(att: AttachmentItem) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val updated = att.copy(updatedAt = System.currentTimeMillis(), version = att.version + 1)
        val cv = ContentValues().apply {
            put("id", updated.id)
            put("asset_id", updated.assetId)
            put("service_log_id", updated.serviceLogId)
            put("card_id", updated.cardId)
            put("file_path", updated.filePath)
            put("mime_type", updated.mimeType)
            put("label", updated.label)
            put("ocr_text", updated.ocrText)
            put("is_protected", if (updated.isProtected) 1 else 0)
            put("size_bytes", updated.sizeBytes)
            put("deleted", if (updated.deleted) 1 else 0)
            put("version", updated.version)
            put("updated_at", updated.updatedAt)
        }
        db.insertWithOnConflict("attachments", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        updateFts(db, updated.id, "ATTACHMENT", updated.label, updated.ocrText, updated.deleted)
        reloadSnapshotSync()
    }

    suspend fun deleteAttachment(attId: String) = withContext(Dispatchers.IO) {
        val existing = _snapshot.value.attachments.find { it.id == attId } ?: return@withContext
        upsertAttachment(existing.copy(deleted = true))
    }

    // ---------- SYNC APPLY (from Cloudflare pull) ----------
    fun applyRemoteEntity(entityType: String, json: JSONObject, updatedAt: Long, version: Int, deleted: Boolean) {
        val db = dbHelper.writableDatabase
        val id = json.optString("id")
        if (id.isBlank()) return
        when (entityType) {
            "ASSET" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("parent_asset_id", json.optString("parentAssetId").ifBlank { null })
                    put("type", json.optString("type", "HOME"))
                    put("name", json.optString("name"))
                    put("subtitle", json.optString("subtitle"))
                    if (json.has("purchaseDate") && !json.isNull("purchaseDate")) put("purchase_date", json.optLong("purchaseDate")) else putNull("purchase_date")
                    put("purchase_price", json.optDouble("purchasePrice", 0.0))
                    if (json.has("warrantyEndDate") && !json.isNull("warrantyEndDate")) put("warranty_end_date", json.optLong("warrantyEndDate")) else putNull("warranty_end_date")
                    put("current_odometer", json.optInt("currentOdometer", 0))
                    put("notes", json.optString("notes"))
                    put("is_archived", if (json.optBoolean("isArchived", false)) 1 else 0)
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("created_at", json.optLong("createdAt", updatedAt))
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("assets", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "ASSET", json.optString("name"), "${json.optString("subtitle")} ${json.optString("notes")}", deleted)
            }
            "ASSET_SPEC" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("asset_id", json.optString("assetId"))
                    put("spec_key", json.optString("specKey"))
                    put("spec_value", json.optString("specValue"))
                    put("category", json.optString("category", "ทั่วไป"))
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("asset_specs", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "ASSET_SPEC", json.optString("specKey"), json.optString("specValue"), deleted)
            }
            "REMINDER_RULE" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("asset_id", json.optString("assetId"))
                    put("title", json.optString("title"))
                    put("trigger_type", json.optString("triggerType", "DATE_ONLY"))
                    put("interval_months", json.optInt("intervalMonths", 0))
                    put("interval_km", json.optInt("intervalKm", 0))
                    if (json.has("nextDueDate") && !json.isNull("nextDueDate")) put("next_due_date", json.optLong("nextDueDate")) else putNull("next_due_date")
                    if (json.has("nextDueOdometer") && !json.isNull("nextDueOdometer")) put("next_due_odometer", json.optInt("nextDueOdometer")) else putNull("next_due_odometer")
                    put("alert_days_before", json.optString("alertDaysBefore", "60,30,7,1"))
                    put("is_active", if (json.optBoolean("isActive", true)) 1 else 0)
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("reminder_rules", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "REMINDER", json.optString("title"), "", deleted)
            }
            "SERVICE_LOG" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("asset_id", json.optString("assetId"))
                    put("reminder_rule_id", json.optString("reminderRuleId").ifBlank { null })
                    put("tech_id", json.optString("techId").ifBlank { null })
                    put("title", json.optString("title"))
                    put("category", json.optString("category", "MAINTENANCE"))
                    put("performed_date", json.optLong("performedDate", updatedAt))
                    if (json.has("odometerAtService") && !json.isNull("odometerAtService")) put("odometer_at_service", json.optInt("odometerAtService")) else putNull("odometer_at_service")
                    if (json.has("fuelLiters") && !json.isNull("fuelLiters")) put("fuel_liters", json.optDouble("fuelLiters")) else putNull("fuel_liters")
                    put("energy_unit", json.optString("energyUnit", "LITER").ifBlank { "LITER" })
                    put("is_full_tank", if (json.optBoolean("isFullTank", true)) 1 else 0)
                    put("cost_amount", json.optDouble("costAmount", 0.0))
                    put("notes", json.optString("notes"))
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("service_logs", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "SERVICE_LOG", json.optString("title"), json.optString("notes"), deleted)
            }
            "CARD_ITEM" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("asset_id", json.optString("assetId").ifBlank { null })
                    put("card_type", json.optString("cardType", "ID_CARD"))
                    put("title", json.optString("title"))
                    put("issuer", json.optString("issuer"))
                    put("holder_name", json.optString("holderName"))
                    put("card_number", json.optString("cardNumber"))
                    put("last4", json.optString("last4"))
                    if (json.has("issueDate") && !json.isNull("issueDate")) put("issue_date", json.optLong("issueDate")) else putNull("issue_date")
                    if (json.has("expiryDate") && !json.isNull("expiryDate")) put("expiry_date", json.optLong("expiryDate")) else putNull("expiry_date")
                    put("alert_days_before", json.optString("alertDaysBefore", "60,30,7,1"))
                    put("front_image_path", json.optString("frontImagePath").ifBlank { null })
                    put("back_image_path", json.optString("backImagePath").ifBlank { null })
                    put("ocr_raw_text", json.optString("ocrRawText"))
                    put("notes", json.optString("notes"))
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("card_items", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "CARD", json.optString("title"), "${json.optString("issuer")} ${json.optString("holderName")} ${json.optString("notes")}", deleted)
            }
            "CONTACT_TECH" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("name", json.optString("name"))
                    put("specialty", json.optString("specialty"))
                    put("phone", json.optString("phone"))
                    put("line_id", json.optString("lineId"))
                    put("notes", json.optString("notes"))
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("contact_techs", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "TECH", json.optString("name"), "${json.optString("specialty")} ${json.optString("phone")}", deleted)
            }
            "ATTACHMENT_META" -> {
                val cv = ContentValues().apply {
                    put("id", id)
                    put("asset_id", json.optString("assetId").ifBlank { null })
                    put("service_log_id", json.optString("serviceLogId").ifBlank { null })
                    put("card_id", json.optString("cardId").ifBlank { null })
                    put("file_path", json.optString("filePath"))
                    put("mime_type", json.optString("mimeType"))
                    put("label", json.optString("label"))
                    put("ocr_text", json.optString("ocrText"))
                    put("is_protected", if (json.optBoolean("isProtected", false)) 1 else 0)
                    put("size_bytes", json.optLong("sizeBytes", 0))
                    put("deleted", if (deleted) 1 else 0)
                    put("version", version)
                    put("updated_at", updatedAt)
                }
                db.insertWithOnConflict("attachments", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                updateFts(db, id, "ATTACHMENT", json.optString("label"), json.optString("ocrText"), deleted)
            }
        }
    }

    // ---------- FULL-TEXT SEARCH (FTS) ----------
    suspend fun searchVault(query: String): List<SearchHit> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val db = dbHelper.readableDatabase
        val results = mutableListOf<SearchHit>()
        // Use LIKE fallback alongside FTS for seamless Thai substring matching!
        val likePattern = "%$q%"
        db.rawQuery(
            "SELECT entity_id, entity_type, title, body FROM vault_fts WHERE title LIKE ? OR body LIKE ? LIMIT 40",
            arrayOf(likePattern, likePattern)
        ).use { c ->
            while (c.moveToNext()) {
                results.add(
                    SearchHit(
                        entityId = c.getString(0),
                        entityType = c.getString(1),
                        title = c.getString(2),
                        snippet = c.getString(3).take(100)
                    )
                )
            }
        }
        results
    }

    // ---------- UPCOMING ENGINE (Reminders + Card Expiries + Warranties) ----------
    fun buildUpcomingItems(snap: VaultSnapshot = _snapshot.value): List<UpcomingItem> {
        val now = System.currentTimeMillis()
        val assetMap = snap.assets.associateBy { it.id }
        val items = mutableListOf<UpcomingItem>()

        // 1. Maintenance & Tax/Insurance Reminders (Date OR Mileage)
        for (r in snap.reminders.filter { it.isActive && !it.deleted }) {
            val asset = assetMap[r.assetId] ?: continue
            val daysByDate = FormatUtils.daysUntil(r.nextDueDate, now)
            val kmLeft = if (r.nextDueOdometer != null && asset.currentOdometer > 0) {
                r.nextDueOdometer - asset.currentOdometer
            } else null

            // Dual-trigger Mileage Predictor
            val assetLogs = snap.logs.filter { it.assetId == asset.id }
            val kmPerMonth = FormatUtils.predictMileageRateKmPerMonth(assetLogs, asset.currentOdometer)
            val predictedDaysByKm = if (r.nextDueOdometer != null) {
                FormatUtils.predictDaysToTargetKm(asset.currentOdometer, r.nextDueOdometer, kmPerMonth)
            } else null

            val effectiveDays = listOfNotNull(daysByDate, predictedDaysByKm).minOrNull()
            val urgency = FormatUtils.computeUrgency(effectiveDays, kmLeft)
            val subParts = mutableListOf(asset.name)
            if (r.nextDueDate != null) subParts.add("ครบกำหนด ${FormatUtils.formatDateThaiBe(r.nextDueDate)}")
            if (kmLeft != null) subParts.add("เหลืออีก ${FormatUtils.formatKm(kmLeft.coerceAtLeast(0))}")

            items.add(
                UpcomingItem(
                    id = "rem_${r.id}",
                    sourceType = "REMINDER",
                    refId = r.id,
                    assetId = asset.id,
                    title = r.title,
                    subtitle = subParts.joinToString(" • "),
                    dueDate = r.nextDueDate,
                    daysRemaining = effectiveDays,
                    kmRemaining = kmLeft,
                    urgency = urgency
                )
            )
        }

        // 2. Card & ID Expiry Alerts
        for (c in snap.cards.filter { !it.deleted && it.expiryDate != null }) {
            val daysLeft = FormatUtils.daysUntil(c.expiryDate, now)
            // Passport special rule: warn earlier if < 180 days (6-month travel rule!)
            val urgency = when {
                daysLeft != null && daysLeft < 0 -> UrgencyLevel.OVERDUE
                daysLeft != null && daysLeft <= 7 -> UrgencyLevel.URGENT_7D
                c.cardType == CardType.PASSPORT && daysLeft != null && daysLeft <= 180 -> UrgencyLevel.SOON_30D
                daysLeft != null && daysLeft <= 30 -> UrgencyLevel.SOON_30D
                else -> UrgencyLevel.OK
            }
            items.add(
                UpcomingItem(
                    id = "card_${c.id}",
                    sourceType = "CARD",
                    refId = c.id,
                    assetId = c.assetId,
                    title = "บัตรหมดอายุ: ${c.title}",
                    subtitle = "${c.cardType.labelTh} • หมดอายุ ${FormatUtils.formatDateThaiBe(c.expiryDate)}",
                    dueDate = c.expiryDate,
                    daysRemaining = daysLeft,
                    kmRemaining = null,
                    urgency = urgency
                )
            )
        }

        // 3. Asset Warranty Expirations
        for (a in snap.assets.filter { !it.deleted && it.warrantyEndDate != null }) {
            val daysLeft = FormatUtils.daysUntil(a.warrantyEndDate, now)
            if (daysLeft != null && daysLeft >= -14 && daysLeft <= 60) {
                items.add(
                    UpcomingItem(
                        id = "war_${a.id}",
                        sourceType = "WARRANTY",
                        refId = a.id,
                        assetId = a.id,
                        title = "รับประกันใกล้หมด: ${a.name}",
                        subtitle = "หมดประกัน ${FormatUtils.formatDateThaiBe(a.warrantyEndDate)}",
                        dueDate = a.warrantyEndDate,
                        daysRemaining = daysLeft,
                        kmRemaining = null,
                        urgency = FormatUtils.computeUrgency(daysLeft, null)
                    )
                )
            }
        }

        return items.sortedWith(
            compareBy<UpcomingItem> { it.urgency.ordinal }
                .thenBy { it.daysRemaining ?: Long.MAX_VALUE }
        )
    }

    // ---------- LOCAL ZIP BACKUP & RESTORE ----------
    suspend fun exportLocalBackupZip(destFile: File): File = withContext(Dispatchers.IO) {
        val snap = getAllForSync()
        val rootJson = JSONObject().apply {
            put("schema_version", 1)
            put("exported_at", System.currentTimeMillis())
            put("assets", JSONArray(snap.assets.map { it.toJson() }))
            put("specs", JSONArray(snap.specs.map { it.toJson() }))
            put("reminders", JSONArray(snap.reminders.map { it.toJson() }))
            put("logs", JSONArray(snap.logs.map { it.toJson() }))
            put("cards", JSONArray(snap.cards.map { it.toJson() }))
            put("techs", JSONArray(snap.techs.map { it.toJson() }))
            put("attachments", JSONArray(snap.attachments.map { it.toJson() }))
        }

        destFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(destFile)).use { zos ->
            zos.putNextEntry(ZipEntry("vault_data.json"))
            zos.write(rootJson.toString(2).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            vaultFilesDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    zos.putNextEntry(ZipEntry("files/${file.name}"))
                    FileInputStream(file).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
        destFile
    }

    suspend fun importLocalBackupZip(uri: Uri): Int = withContext(Dispatchers.IO) {
        var count = 0
        var jsonText: String? = null
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "vault_data.json") {
                        jsonText = zis.bufferedReader(Charsets.UTF_8).readText()
                    } else if (entry.name.startsWith("files/") && !entry.isDirectory) {
                        val name = File(entry.name).name
                        val target = File(vaultFilesDir, name)
                        FileOutputStream(target).use { out -> zis.copyTo(out) }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        val text = jsonText ?: return@withContext 0
        val root = JSONObject(text)
        fun importArr(key: String, entityType: String) {
            val arr = root.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                applyRemoteEntity(
                    entityType,
                    obj,
                    obj.optLong("updatedAt", System.currentTimeMillis()),
                    obj.optInt("version", 1),
                    obj.optBoolean("deleted", false)
                )
                count++
            }
        }
        importArr("assets", "ASSET")
        importArr("specs", "ASSET_SPEC")
        importArr("reminders", "REMINDER_RULE")
        importArr("logs", "SERVICE_LOG")
        importArr("cards", "CARD_ITEM")
        importArr("techs", "CONTACT_TECH")
        importArr("attachments", "ATTACHMENT_META")
        reloadSnapshotSync()
        count
    }

    // ---------- SEED SAMPLE DATA (Optional helper on fresh launch) ----------
    suspend fun seedStarterTemplatesIfEmpty() = withContext(Dispatchers.IO) {
        if (_snapshot.value.assets.isNotEmpty() || _snapshot.value.cards.isNotEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val homeId = UUID.randomUUID().toString()
        val carId = UUID.randomUUID().toString()

        upsertAsset(
            Asset(
                id = homeId,
                type = AssetType.HOME,
                name = "บ้านของฉัน",
                subtitle = "เพิ่มสเปกบ้าน รหัสสี มิเตอร์ไฟ/น้ำ และอุปกรณ์ในบ้าน",
                createdAt = now,
                updatedAt = now
            )
        )
        upsertSpec(AssetSpec(UUID.randomUUID().toString(), homeId, "รหัสสีทาบ้าน", "แตะแก้ไขเพื่อใส่เบอร์สี", "ตกแต่ง"))
        upsertSpec(AssetSpec(UUID.randomUUID().toString(), homeId, "หมายเลขผู้ใช้ไฟฟ้า", "แตะแก้ไขเพื่อใส่เลขมิเตอร์", "สาธารณูปโภค"))
        upsertReminder(
            ReminderRule(
                id = UUID.randomUUID().toString(),
                assetId = homeId,
                title = "ล้างแอร์ประจำรอบ (ทุก 6 เดือน)",
                triggerType = TriggerType.DATE_ONLY,
                intervalMonths = 6,
                nextDueDate = FormatUtils.addMonths(now, 1)
            )
        )

        upsertAsset(
            Asset(
                id = carId,
                type = AssetType.CAR,
                name = "รถยนต์ส่วนตัว",
                subtitle = "เพิ่มทะเบียนรถ ระยะเช็กระยะ พ.ร.บ. และประกันภัย",
                currentOdometer = 25000,
                createdAt = now,
                updatedAt = now
            )
        )
        upsertSpec(AssetSpec(UUID.randomUUID().toString(), carId, "ขนาดยาง / ลมยาง", "เช่น 225/55 R18 • 33 PSI", "อะไหล่"))
        upsertReminder(
            ReminderRule(
                id = UUID.randomUUID().toString(),
                assetId = carId,
                title = "เช็กระยะ / เปลี่ยนน้ำมันเครื่อง",
                triggerType = TriggerType.BOTH,
                intervalMonths = 6,
                intervalKm = 10000,
                nextDueDate = FormatUtils.addMonths(now, 2),
                nextDueOdometer = 35000
            )
        )
        upsertReminder(
            ReminderRule(
                id = UUID.randomUUID().toString(),
                assetId = carId,
                title = "ต่อ พ.ร.บ. และภาษีรถยนต์ประจำปี",
                triggerType = TriggerType.DATE_ONLY,
                intervalMonths = 12,
                nextDueDate = FormatUtils.addMonths(now, 3)
            )
        )
    }

    // ---------- SYNC META KV ----------
    fun getMeta(key: String): String? {
        dbHelper.readableDatabase.rawQuery("SELECT v FROM sync_meta WHERE k = ?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun putMeta(key: String, value: String) {
        val cv = ContentValues().apply {
            put("k", key)
            put("v", value)
        }
        dbHelper.writableDatabase.insertWithOnConflict("sync_meta", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---------- INTERNAL HELPERS ----------
    private fun updateFts(
        db: android.database.sqlite.SQLiteDatabase,
        entityId: String,
        entityType: String,
        title: String,
        body: String,
        deleted: Boolean
    ) {
        db.delete("vault_fts", "entity_id = ?", arrayOf(entityId))
        if (!deleted) {
            val cv = ContentValues().apply {
                put("entity_id", entityId)
                put("entity_type", entityType)
                put("title", title)
                put("body", body)
            }
            db.insert("vault_fts", null, cv)
        }
    }

    private fun queryAssets(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<Asset> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<Asset>()
        db.rawQuery("SELECT * FROM assets $where ORDER BY type ASC, name ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Asset(
                        id = c.str("id"),
                        parentAssetId = c.strNull("parent_asset_id"),
                        type = runCatching { AssetType.valueOf(c.str("type")) }.getOrDefault(AssetType.HOME),
                        name = c.str("name"),
                        subtitle = c.str("subtitle"),
                        purchaseDate = c.longNull("purchase_date"),
                        purchasePrice = c.dbl("purchase_price"),
                        warrantyEndDate = c.longNull("warranty_end_date"),
                        currentOdometer = c.int("current_odometer"),
                        notes = c.str("notes"),
                        isArchived = c.int("is_archived") == 1,
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        createdAt = c.lng("created_at"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun querySpecs(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<AssetSpec> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<AssetSpec>()
        db.rawQuery("SELECT * FROM asset_specs $where ORDER BY category ASC, spec_key ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    AssetSpec(
                        id = c.str("id"),
                        assetId = c.str("asset_id"),
                        specKey = c.str("spec_key"),
                        specValue = c.str("spec_value"),
                        category = c.str("category"),
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun queryReminders(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<ReminderRule> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<ReminderRule>()
        db.rawQuery("SELECT * FROM reminder_rules $where ORDER BY next_due_date ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ReminderRule(
                        id = c.str("id"),
                        assetId = c.str("asset_id"),
                        title = c.str("title"),
                        triggerType = runCatching { TriggerType.valueOf(c.str("trigger_type")) }.getOrDefault(TriggerType.DATE_ONLY),
                        intervalMonths = c.int("interval_months"),
                        intervalKm = c.int("interval_km"),
                        nextDueDate = c.longNull("next_due_date"),
                        nextDueOdometer = c.intNull("next_due_odometer"),
                        alertDaysBefore = c.str("alert_days_before"),
                        isActive = c.int("is_active") == 1,
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun queryLogs(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<ServiceLog> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<ServiceLog>()
        db.rawQuery("SELECT * FROM service_logs $where ORDER BY performed_date DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ServiceLog(
                        id = c.str("id"),
                        assetId = c.str("asset_id"),
                        reminderRuleId = c.strNull("reminder_rule_id"),
                        techId = c.strNull("tech_id"),
                        title = c.str("title"),
                        category = runCatching { ServiceCategory.valueOf(c.str("category")) }.getOrDefault(ServiceCategory.MAINTENANCE),
                        performedDate = c.lng("performed_date"),
                        odometerAtService = c.intNull("odometer_at_service"),
                        fuelLiters = c.dblNull("fuel_liters"),
                        energyUnit = runCatching { EnergyUnit.valueOf(c.str("energy_unit")) }.getOrDefault(EnergyUnit.LITER),
                        isFullTank = c.int("is_full_tank") == 1,
                        costAmount = c.dbl("cost_amount"),
                        notes = c.str("notes"),
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun queryCards(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<CardItem> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<CardItem>()
        db.rawQuery("SELECT * FROM card_items $where ORDER BY expiry_date ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    CardItem(
                        id = c.str("id"),
                        assetId = c.strNull("asset_id"),
                        cardType = runCatching { CardType.valueOf(c.str("card_type")) }.getOrDefault(CardType.ID_CARD),
                        title = c.str("title"),
                        issuer = c.str("issuer"),
                        holderName = c.str("holder_name"),
                        cardNumber = c.str("card_number"),
                        last4 = c.str("last4"),
                        issueDate = c.longNull("issue_date"),
                        expiryDate = c.longNull("expiry_date"),
                        alertDaysBefore = c.str("alert_days_before"),
                        frontImagePath = c.strNull("front_image_path"),
                        backImagePath = c.strNull("back_image_path"),
                        ocrRawText = c.str("ocr_raw_text"),
                        notes = c.str("notes"),
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun queryTechs(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<ContactTech> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<ContactTech>()
        db.rawQuery("SELECT * FROM contact_techs $where ORDER BY name ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ContactTech(
                        id = c.str("id"),
                        name = c.str("name"),
                        specialty = c.str("specialty"),
                        phone = c.str("phone"),
                        lineId = c.str("line_id"),
                        notes = c.str("notes"),
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun queryAttachments(db: android.database.sqlite.SQLiteDatabase, includeDeleted: Boolean): List<AttachmentItem> {
        val where = if (includeDeleted) "" else "WHERE deleted = 0"
        val out = mutableListOf<AttachmentItem>()
        db.rawQuery("SELECT * FROM attachments $where ORDER BY updated_at DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    AttachmentItem(
                        id = c.str("id"),
                        assetId = c.strNull("asset_id"),
                        serviceLogId = c.strNull("service_log_id"),
                        cardId = c.strNull("card_id"),
                        filePath = c.str("file_path"),
                        mimeType = c.str("mime_type"),
                        label = c.str("label"),
                        ocrText = c.str("ocr_text"),
                        isProtected = c.int("is_protected") == 1,
                        sizeBytes = c.lng("size_bytes"),
                        deleted = c.int("deleted") == 1,
                        version = c.int("version"),
                        updatedAt = c.lng("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col)) ?: ""
    private fun Cursor.strNull(col: String): String? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getString(idx)
    }
    private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))
    private fun Cursor.intNull(col: String): Int? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getInt(idx)
    }
    private fun Cursor.lng(col: String): Long = getLong(getColumnIndexOrThrow(col))
    private fun Cursor.longNull(col: String): Long? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getLong(idx)
    }
    private fun Cursor.dbl(col: String): Double = getDouble(getColumnIndexOrThrow(col))
    private fun Cursor.dblNull(col: String): Double? {
        val idx = getColumnIndexOrThrow(col)
        return if (isNull(idx)) null else getDouble(idx)
    }
}

// ---------- JSON Serializers for E2EE Cloudflare Sync & Backup ----------
fun Asset.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("parentAssetId", parentAssetId)
    put("type", type.name)
    put("name", name)
    put("subtitle", subtitle)
    put("purchaseDate", purchaseDate)
    put("purchasePrice", purchasePrice)
    put("warrantyEndDate", warrantyEndDate)
    put("currentOdometer", currentOdometer)
    put("notes", notes)
    put("isArchived", isArchived)
    put("deleted", deleted)
    put("version", version)
    put("createdAt", createdAt)
    put("updatedAt", updatedAt)
}

fun AssetSpec.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("assetId", assetId)
    put("specKey", specKey)
    put("specValue", specValue)
    put("category", category)
    put("deleted", deleted)
    put("version", version)
    put("updatedAt", updatedAt)
}

fun ReminderRule.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("assetId", assetId)
    put("title", title)
    put("triggerType", triggerType.name)
    put("intervalMonths", intervalMonths)
    put("intervalKm", intervalKm)
    put("nextDueDate", nextDueDate)
    put("nextDueOdometer", nextDueOdometer)
    put("alertDaysBefore", alertDaysBefore)
    put("isActive", isActive)
    put("deleted", deleted)
    put("version", version)
    put("updatedAt", updatedAt)
}

fun ServiceLog.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("assetId", assetId)
    put("reminderRuleId", reminderRuleId)
    put("techId", techId)
    put("title", title)
    put("category", category.name)
    put("performedDate", performedDate)
    put("odometerAtService", odometerAtService)
    put("fuelLiters", fuelLiters)
    put("energyUnit", energyUnit.name)
    put("isFullTank", isFullTank)
    put("costAmount", costAmount)
    put("notes", notes)
    put("deleted", deleted)
    put("version", version)
    put("updatedAt", updatedAt)
}

fun CardItem.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("assetId", assetId)
    put("cardType", cardType.name)
    put("title", title)
    put("issuer", issuer)
    put("holderName", holderName)
    put("cardNumber", cardNumber)
    put("last4", last4)
    put("issueDate", issueDate)
    put("expiryDate", expiryDate)
    put("alertDaysBefore", alertDaysBefore)
    put("frontImagePath", frontImagePath)
    put("backImagePath", backImagePath)
    put("ocrRawText", ocrRawText)
    put("notes", notes)
    put("deleted", deleted)
    put("version", version)
    put("updatedAt", updatedAt)
}

fun ContactTech.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("specialty", specialty)
    put("phone", phone)
    put("lineId", lineId)
    put("notes", notes)
    put("deleted", deleted)
    put("version", version)
    put("updatedAt", updatedAt)
}

fun AttachmentItem.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("assetId", assetId)
    put("serviceLogId", serviceLogId)
    put("cardId", cardId)
    put("filePath", filePath)
    put("mimeType", mimeType)
    put("label", label)
    put("ocrText", ocrText)
    put("isProtected", isProtected)
    put("sizeBytes", sizeBytes)
    put("deleted", deleted)
    put("version", version)
    put("updatedAt", updatedAt)
}
