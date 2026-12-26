package com.assetvault.app.sync

import android.content.Context
import android.os.Build
import com.assetvault.app.BuildConfig
import com.assetvault.app.crypto.VaultCryptoEngine
import com.assetvault.app.data.model.SyncStatusState
import com.assetvault.app.data.repo.AssetVaultRepository
import com.assetvault.app.data.repo.toJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class CloudflareSyncEngine(
    private val context: Context,
    private val repo: AssetVaultRepository,
    private val crypto: VaultCryptoEngine
) {
    companion object {
        private const val PREFS = "assetvault_sync_prefs"
        private const val KEY_URL = "api_url"
        private const val KEY_TOKEN = "api_token"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_LAST_PULL_CURSOR = "last_pull_cursor"
        private const val KEY_LAST_SYNC_TIME = "last_sync_time"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _status = MutableStateFlow(buildInitialStatus())
    val status: StateFlow<SyncStatusState> = _status.asStateFlow()

    init {
        // Persist BuildConfig endpoint & token once into device SharedPreferences so future OTA updates keep config
        if (prefs.getString(KEY_URL, null).isNullOrBlank() && BuildConfig.CLOUDFLARE_API_URL.isNotBlank()) {
            prefs.edit().putString(KEY_URL, BuildConfig.CLOUDFLARE_API_URL.trimEnd('/')).apply()
        }
        if (prefs.getString(KEY_TOKEN, null).isNullOrBlank() && BuildConfig.CLOUDFLARE_API_TOKEN.isNotBlank()) {
            prefs.edit().putString(KEY_TOKEN, BuildConfig.CLOUDFLARE_API_TOKEN.trim()).apply()
        }
    }

    fun getApiUrl(): String =
        prefs.getString(KEY_URL, null)?.takeIf { it.isNotBlank() } ?: BuildConfig.CLOUDFLARE_API_URL

    fun getApiToken(): String =
        prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: BuildConfig.CLOUDFLARE_API_TOKEN

    fun saveEndpointConfig(url: String, token: String) {
        prefs.edit()
            .putString(KEY_URL, url.trim().trimEnd('/'))
            .putString(KEY_TOKEN, token.trim())
            .apply()
        refreshLocalStatus("บันทึกการตั้งค่า Cloudflare เรียบร้อย")
    }

    private fun getDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (existing != null) return existing
        val created = "${Build.MODEL.replace(" ", "_")}_${UUID.randomUUID().toString().take(8)}"
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    private fun buildInitialStatus(): SyncStatusState {
        val configured = getApiUrl().isNotBlank() && getApiToken().isNotBlank()
        val last = prefs.getLong(KEY_LAST_SYNC_TIME, 0L)
        return SyncStatusState(
            isConfigured = configured,
            isUnlocked = crypto.isUnlocked(),
            isSyncing = false,
            lastSyncTime = last,
            message = if (crypto.isUnlocked()) "พร้อมซิงค์แบบเข้ารหัส E2EE (Cloudflare D1)" else "กรุณาตั้งหรือปลดล็อกรหัสผ่านหลัก E2EE ก่อนซิงค์"
        )
    }

    fun refreshLocalStatus(msg: String? = null) {
        _status.value = _status.value.copy(
            isConfigured = getApiUrl().isNotBlank() && getApiToken().isNotBlank(),
            isUnlocked = crypto.isUnlocked(),
            lastSyncTime = prefs.getLong(KEY_LAST_SYNC_TIME, 0L),
            message = msg ?: _status.value.message
        )
    }

    /**
     * Setup or unlock Zero-Knowledge E2EE Vault against Cloudflare D1 vault_meta.
     */
    suspend fun setupOrUnlockE2eeVault(passphrase: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val remoteMeta = fetchRemoteVaultMeta()
            if (remoteMeta != null) {
                val ok = crypto.unlockWithRemoteMeta(
                    passphrase = passphrase,
                    saltB64 = remoteMeta.getString("salt_b64"),
                    expectedVerifierB64 = remoteMeta.getString("verifier_b64"),
                    iterations = remoteMeta.optInt("kdf_iterations", VaultCryptoEngine.KDF_ITERATIONS)
                )
                if (!ok) {
                    return@withContext Result.failure(IllegalArgumentException("รหัสผ่านหลักไม่ตรงกับฐานข้อมูล Cloudflare"))
                }
                refreshLocalStatus("ปลดล็อกกุญแจ E2EE สำเร็จ กำลังซิงค์...")
                Result.success("ปลดล็อกสำเร็จ")
            } else {
                val (saltB64, verifierB64) = if (crypto.isVaultInitialized() && crypto.unlockWithPassphrase(passphrase)) {
                    Pair(crypto.getSaltB64()!!, crypto.getVerifierB64()!!)
                } else {
                    crypto.initializeNewVault(passphrase)
                }
                uploadRemoteVaultMeta(saltB64, verifierB64)
                refreshLocalStatus("สร้างกุญแจเข้ารหัส AES-256-GCM บน Cloudflare สำเร็จ")
                Result.success("ตั้งค่ารหัสผ่านหลัก E2EE สำเร็จ")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Full bidirectional E2EE Delta Sync: Push encrypted local records + blobs -> Pull & decrypt remote updates.
     */
    suspend fun syncNow(): Result<String> = withContext(Dispatchers.IO) {
        if (!crypto.isUnlocked()) {
            if (!crypto.tryAutoUnlockFromKeystore()) {
                return@withContext Result.failure(IllegalStateException("กรุณาตั้งหรือปลดล็อกรหัสผ่านหลัก E2EE ก่อนซิงค์"))
            }
        }
        val baseUrl = getApiUrl()
        val token = getApiToken()
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("ยังไม่ได้ตั้งค่า Cloudflare URL หรือ Token"))
        }

        _status.value = _status.value.copy(isSyncing = true, message = "กำลังเข้ารหัส AES-256-GCM และซิงค์กับ Cloudflare D1...")
        try {
            // Ensure vault_meta exists on Cloudflare
            val remoteMeta = fetchRemoteVaultMeta()
            if (remoteMeta == null) {
                val salt = crypto.getSaltB64()
                val verifier = crypto.getVerifierB64()
                if (salt != null && verifier != null) {
                    uploadRemoteVaultMeta(salt, verifier)
                }
            }

            // 1. PUSH all local records (encrypted client-side)
            val snap = repo.getAllForSync()
            val deviceId = getDeviceId()
            val payloadRecords = mutableListOf<JSONObject>()

            fun enqueue(id: String, entityType: String, json: JSONObject, version: Int, deleted: Boolean, updatedAt: Long) {
                val enc = crypto.encryptString(json.toString())
                payloadRecords.add(
                    JSONObject().apply {
                        put("id", id)
                        put("entity_type", entityType)
                        put("ciphertext_b64", enc.ciphertextB64)
                        put("iv_b64", enc.ivB64)
                        put("version", version)
                        put("deleted", deleted)
                        put("device_id", deviceId)
                        put("updated_at", updatedAt)
                    }
                )
            }

            snap.assets.forEach { enqueue(it.id, "ASSET", it.toJson(), it.version, it.deleted, it.updatedAt) }
            snap.specs.forEach { enqueue(it.id, "ASSET_SPEC", it.toJson(), it.version, it.deleted, it.updatedAt) }
            snap.reminders.forEach { enqueue(it.id, "REMINDER_RULE", it.toJson(), it.version, it.deleted, it.updatedAt) }
            snap.logs.forEach { enqueue(it.id, "SERVICE_LOG", it.toJson(), it.version, it.deleted, it.updatedAt) }
            snap.cards.forEach { enqueue(it.id, "CARD_ITEM", it.toJson(), it.version, it.deleted, it.updatedAt) }
            snap.techs.forEach { enqueue(it.id, "CONTACT_TECH", it.toJson(), it.version, it.deleted, it.updatedAt) }
            snap.attachments.forEach { enqueue(it.id, "ATTACHMENT_META", it.toJson(), it.version, it.deleted, it.updatedAt) }

            var pushedCount = 0
            payloadRecords.chunked(100).forEach { chunk ->
                val reqJson = JSONObject().apply {
                    put("records", JSONArray(chunk))
                }
                val resp = execAuthed("POST", "/v1/sync/push", reqJson.toString())
                pushedCount += resp.optInt("accepted", chunk.size)
            }

            // 2. PUSH encrypted file blobs for attachments & card images (up to 1.8 MB each)
            var blobsUploaded = 0
            val blobCandidates = mutableListOf<Triple<String, File, String>>()
            snap.attachments.filter { !it.deleted }.forEach { att ->
                val f = File(att.filePath)
                if (f.exists() && f.length() in 1..1_800_000) {
                    blobCandidates.add(Triple(att.id, f, att.mimeType))
                }
            }
            snap.cards.filter { !it.deleted }.forEach { card ->
                card.frontImagePath?.let { p ->
                    val f = File(p)
                    if (f.exists() && f.length() in 1..1_800_000) {
                        blobCandidates.add(Triple("card_front_${card.id}", f, "image/jpeg"))
                    }
                }
                card.backImagePath?.let { p ->
                    val f = File(p)
                    if (f.exists() && f.length() in 1..1_800_000) {
                        blobCandidates.add(Triple("card_back_${card.id}", f, "image/jpeg"))
                    }
                }
            }

            for ((blobId, file, mime) in blobCandidates) {
                val uploadedStamp = repo.getMeta("blob_synced_$blobId")?.toLongOrNull() ?: 0L
                if (file.lastModified() <= uploadedStamp) continue
                val bytes = file.readBytes()
                val enc = crypto.encryptBytes(bytes)
                val sha = crypto.sha256Hex(bytes)
                val body = JSONObject().apply {
                    put("mime_type", mime)
                    put("ciphertext_b64", enc.ciphertextB64)
                    put("iv_b64", enc.ivB64)
                    put("size_bytes", bytes.size)
                    put("sha256", sha)
                }
                execAuthed("PUT", "/v1/blobs/$blobId", body.toString())
                repo.putMeta("blob_synced_$blobId", System.currentTimeMillis().toString())
                blobsUploaded++
            }

            // 3. PULL delta updates from Cloudflare D1 and decrypt locally
            var cursor = prefs.getLong(KEY_LAST_PULL_CURSOR, 0L)
            var pulledCount = 0
            while (true) {
                val pullResp = execAuthed("GET", "/v1/sync/pull?since=$cursor&limit=200", null)
                val arr = pullResp.optJSONArray("records") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val rec = arr.getJSONObject(i)
                    val entityType = rec.getString("entity_type")
                    val plain = crypto.decryptString(rec.getString("ciphertext_b64"), rec.getString("iv_b64"))
                    val obj = JSONObject(plain)
                    repo.applyRemoteEntity(
                        entityType = entityType,
                        json = obj,
                        updatedAt = rec.getLong("updated_at"),
                        version = rec.optInt("version", 1),
                        deleted = rec.optInt("deleted", 0) == 1
                    )
                    pulledCount++
                }
                cursor = pullResp.optLong("next_since", cursor)
                if (!pullResp.optBoolean("has_more", false) || arr.length() == 0) break
            }
            prefs.edit().putLong(KEY_LAST_PULL_CURSOR, cursor).apply()
            repo.reloadSnapshotSync()

            // 4. Fetch live Cloudflare D1 stats
            val stats = execAuthed("GET", "/v1/stats", null)
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_SYNC_TIME, now).apply()

            val msg = "ซิงค์สำเร็จ (ส่ง $pushedCount รายการ, ไฟล์ $blobsUploaded, รับ $pulledCount)"
            _status.value = SyncStatusState(
                isConfigured = true,
                isUnlocked = true,
                isSyncing = false,
                lastSyncTime = now,
                remoteRecordsActive = stats.optInt("records_active", 0),
                remoteBlobsCount = stats.optInt("blobs_count", 0),
                message = msg
            )
            Result.success(msg)
        } catch (e: Exception) {
            val errMsg = "ซิงค์ไม่สำเร็จ: ${e.message ?: "unknown error"}"
            _status.value = _status.value.copy(isSyncing = false, message = errMsg)
            Result.failure(e)
        }
    }

    suspend fun fetchRemoteStatsOnly(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val stats = execAuthed("GET", "/v1/stats", null)
            _status.value = _status.value.copy(
                isConfigured = true,
                isUnlocked = crypto.isUnlocked(),
                remoteRecordsActive = stats.optInt("records_active", 0),
                remoteBlobsCount = stats.optInt("blobs_count", 0)
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchRemoteVaultMeta(): JSONObject? {
        val resp = execAuthed("GET", "/v1/vault/meta", null)
        return if (resp.has("meta") && !resp.isNull("meta")) resp.getJSONObject("meta") else null
    }

    private fun uploadRemoteVaultMeta(saltB64: String, verifierB64: String) {
        val body = JSONObject().apply {
            put("salt_b64", saltB64)
            put("verifier_b64", verifierB64)
            put("kdf_iterations", VaultCryptoEngine.KDF_ITERATIONS)
        }
        execAuthed("PUT", "/v1/vault/meta", body.toString())
    }

    private fun execAuthed(method: String, path: String, jsonBody: String?): JSONObject {
        val url = "${getApiUrl()}$path"
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${getApiToken()}")
            .header("Accept", "application/json")
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "POST" -> builder.post((jsonBody ?: "{}").toRequestBody(JSON_MEDIA))
            "PUT" -> builder.put((jsonBody ?: "{}").toRequestBody(JSON_MEDIA))
        }
        client.newCall(builder.build()).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: $bodyStr")
            }
            return if (bodyStr.isBlank()) JSONObject() else JSONObject(bodyStr)
        }
    }
}
