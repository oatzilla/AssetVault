package com.assetvault.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.assetvault.app.AssetVaultApp
import com.assetvault.app.BuildConfig
import com.assetvault.app.ai.AiPhotoTriageResult
import com.assetvault.app.ai.SmartPhotoAiEngine
import com.assetvault.app.data.model.*
import com.assetvault.app.data.repo.SearchHit
import com.assetvault.app.export.PdfReportExporter
import com.assetvault.app.ocr.VaultOcrEngine
import com.assetvault.app.qr.AssetQrHelper
import com.assetvault.app.updater.GitHubUpdater
import com.assetvault.app.updater.ReleaseUpdateInfo
import com.assetvault.app.updater.UpdateCheckResult
import com.assetvault.app.widget.AssetVaultWidgetProvider
import com.assetvault.app.worker.ReminderWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class AppThemeMode(val labelTh: String) {
    SYSTEM("ตามระบบ"),
    LIGHT("สว่าง"),
    DARK("มืด AMOLED")
}

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableUpdate: ReleaseUpdateInfo? = null,
    val downloadedApk: File? = null,
    val statusMessage: String = "เวอร์ชันปัจจุบัน v${BuildConfig.VERSION_NAME}",
    val needsToken: Boolean = false
)

class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AssetVaultApp
    val repo = app.repository
    val crypto = app.cryptoEngine
    val sync = app.syncEngine

    private val prefs = application.getSharedPreferences("assetvault_ui_prefs", Context.MODE_PRIVATE)
    private var autoSyncJob: Job? = null

    val snapshot: StateFlow<VaultSnapshot> = repo.snapshot
    val syncStatus: StateFlow<SyncStatusState> = sync.status

    val upcomingItems: StateFlow<List<UpcomingItem>> = snapshot
        .map { repo.buildUpcomingItems(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchHits = MutableStateFlow<List<SearchHit>>(emptyList())
    val searchHits: StateFlow<List<SearchHit>> = _searchHits.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    // App Settings States
    private val _themeMode = MutableStateFlow(
        runCatching { AppThemeMode.valueOf(prefs.getString("theme_mode", "SYSTEM") ?: "SYSTEM") }
            .getOrDefault(AppThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _useBuddhistEra = MutableStateFlow(prefs.getBoolean("use_buddhist_era", true)).also {
        FormatUtils.preferBuddhistEra = it.value
    }
    val useBuddhistEra: StateFlow<Boolean> = _useBuddhistEra.asStateFlow()

    private val _autoSyncEnabled = MutableStateFlow(prefs.getBoolean("auto_sync_enabled", true))
    val autoSyncEnabled: StateFlow<Boolean> = _autoSyncEnabled.asStateFlow()

    private val _notificationsEnabled = MutableStateFlow(prefs.getBoolean("notifications_enabled", true))
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    private val _defaultAlertDays = MutableStateFlow(prefs.getInt("default_alert_days", 30))
    val defaultAlertDays: StateFlow<Int> = _defaultAlertDays.asStateFlow()

    private val _biometricAppLock = MutableStateFlow(prefs.getBoolean("bio_app_lock", false))
    val biometricAppLock: StateFlow<Boolean> = _biometricAppLock.asStateFlow()

    private val _secureCardScreen = MutableStateFlow(prefs.getBoolean("secure_card_screen", true))
    val secureCardScreen: StateFlow<Boolean> = _secureCardScreen.asStateFlow()

    private val _geminiApiKey = MutableStateFlow(prefs.getString("gemini_api_key", "") ?: "")
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    private val _isAiAnalyzing = MutableStateFlow(false)
    val isAiAnalyzing: StateFlow<Boolean> = _isAiAnalyzing.asStateFlow()

    private val _githubRepo = MutableStateFlow(
        prefs.getString("github_repo", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.GITHUB_REPO
    )
    val githubRepo: StateFlow<String> = _githubRepo.asStateFlow()

    private val _githubToken = MutableStateFlow(prefs.getString("github_token", "") ?: "")
    val githubToken: StateFlow<String> = _githubToken.asStateFlow()

    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    init {
        viewModelScope.launch {
            sync.fetchRemoteStatsOnly()
        }
        viewModelScope.launch {
            checkForGitHubUpdate(silent = true)
        }
    }

    fun showMessage(msg: String) {
        _toastMessage.tryEmit(msg)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _themeMode.value = mode
    }

    fun setUseBuddhistEra(enabled: Boolean) {
        prefs.edit().putBoolean("use_buddhist_era", enabled).apply()
        FormatUtils.preferBuddhistEra = enabled
        _useBuddhistEra.value = enabled
        repo.reloadSnapshotSync()
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("auto_sync_enabled", enabled).apply()
        _autoSyncEnabled.value = enabled
        _toastMessage.tryEmit(if (enabled) "เปิดซิงค์อัตโนมัติขึ้น Cloudflare แล้ว" else "ปิดซิงค์อัตโนมัติแล้ว")
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("notifications_enabled", enabled).apply()
        _notificationsEnabled.value = enabled
        if (enabled) ReminderWorker.schedulePeriodic(app)
        _toastMessage.tryEmit(if (enabled) "เปิดการแจ้งเตือนรอบบำรุงรักษาแล้ว" else "ปิดการแจ้งเตือนแล้ว")
    }

    fun setDefaultAlertDays(days: Int) {
        prefs.edit().putInt("default_alert_days", days).apply()
        _defaultAlertDays.value = days
    }

    fun setBiometricAppLock(enabled: Boolean) {
        prefs.edit().putBoolean("bio_app_lock", enabled).apply()
        _biometricAppLock.value = enabled
    }

    fun setSecureCardScreen(enabled: Boolean) {
        prefs.edit().putBoolean("secure_card_screen", enabled).apply()
        _secureCardScreen.value = enabled
    }

    fun setGeminiApiKey(key: String) {
        val clean = key.trim()
        prefs.edit().putString("gemini_api_key", clean).apply()
        _geminiApiKey.value = clean
        _toastMessage.tryEmit(
            if (clean.isNotBlank()) "เปิดใช้งาน Gemini Vision AI สำหรับคัดแยกรูปแล้ว"
            else "สลับกลับไปใช้ On-Device AI ออฟไลน์แล้ว"
        )
    }

    // ---------- GITHUB OTA SELF-UPDATER ----------
    fun saveGitHubUpdateConfig(repo: String, token: String) {
        val cleanRepo = repo.trim().ifBlank { BuildConfig.GITHUB_REPO }
        val cleanToken = token.trim()
        prefs.edit()
            .putString("github_repo", cleanRepo)
            .putString("github_token", cleanToken)
            .apply()
        _githubRepo.value = cleanRepo
        _githubToken.value = cleanToken
        _toastMessage.tryEmit("บันทึกการตั้งค่า GitHub Updater แล้ว")
        checkForGitHubUpdate(silent = false)
    }

    fun checkForGitHubUpdate(silent: Boolean = false) {
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isChecking = true,
                needsToken = false,
                statusMessage = "กำลังตรวจสอบเวอร์ชันล่าสุดบน GitHub..."
            )
            val res = GitHubUpdater.checkLatestRelease(
                repoSlug = _githubRepo.value,
                githubToken = _githubToken.value,
                cloudflareApiUrl = sync.getApiUrl(),
                cloudflareApiToken = sync.getApiToken(),
                currentVersion = BuildConfig.VERSION_NAME
            )
            when (res) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        availableUpdate = res.info,
                        needsToken = false,
                        statusMessage = "พบเวอร์ชันใหม่ ${res.info.tagName} พร้อมดาวน์โหลด!"
                    )
                    if (!silent) _toastMessage.tryEmit("พบอัปเดตใหม่ ${res.info.tagName}")
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        availableUpdate = null,
                        needsToken = false,
                        statusMessage = "เป็นเวอร์ชันล่าสุดแล้ว (v${res.currentVersion})"
                    )
                    if (!silent) _toastMessage.tryEmit("แอปเป็นเวอร์ชันล่าสุดแล้ว (v${res.currentVersion})")
                }
                is UpdateCheckResult.NeedsToken -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        needsToken = true,
                        statusMessage = if (silent) "เวอร์ชันปัจจุบัน v${BuildConfig.VERSION_NAME}" else res.message
                    )
                    if (!silent) _toastMessage.tryEmit("กรุณาใส่ GitHub Token (Read-only) สำหรับ Private Repo")
                }
                is UpdateCheckResult.Error -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        statusMessage = if (silent) "เวอร์ชันปัจจุบัน v${BuildConfig.VERSION_NAME}" else res.message
                    )
                    if (!silent) _toastMessage.tryEmit(res.message)
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val current = _updateState.value
        val existingApk = current.downloadedApk
        if (existingApk != null && existingApk.exists()) {
            val started = GitHubUpdater.triggerApkInstall(context, existingApk)
            if (!started) {
                _toastMessage.tryEmit("กรุณาเปิดสิทธิ์ 'อนุญาตจากแหล่งนี้' แล้วกดติดตั้งอีกครั้ง")
            }
            return
        }
        val info = current.availableUpdate ?: return
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isDownloading = true,
                downloadProgress = 0f,
                statusMessage = "กำลังดาวน์โหลด ${info.tagName}..."
            )
            val result = GitHubUpdater.downloadUpdateApk(
                context = app,
                info = info,
                githubToken = _githubToken.value,
                cloudflareApiToken = sync.getApiToken(),
                onProgress = { frac ->
                    _updateState.value = _updateState.value.copy(
                        downloadProgress = frac,
                        statusMessage = "กำลังดาวน์โหลด ${info.tagName} (${(frac * 100).toInt()}%)"
                    )
                }
            )
            if (result.isSuccess) {
                val apkFile = result.getOrThrow()
                _updateState.value = _updateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 1f,
                    downloadedApk = apkFile,
                    statusMessage = "ดาวน์โหลด ${info.tagName} เสร็จแล้ว — พร้อมติดตั้ง"
                )
                val started = GitHubUpdater.triggerApkInstall(context, apkFile)
                if (!started) {
                    _toastMessage.tryEmit("กรุณาเปิดสิทธิ์ 'อนุญาตจากแหล่งนี้' แล้วกลับมากดติดตั้งอีกครั้ง")
                }
            } else {
                val msg = result.exceptionOrNull()?.message ?: "ดาวน์โหลดไม่สำเร็จ"
                _updateState.value = _updateState.value.copy(
                    isDownloading = false,
                    statusMessage = "ดาวน์โหลดไม่สำเร็จ: $msg"
                )
                _toastMessage.tryEmit("ดาวน์โหลดไม่สำเร็จ: $msg")
            }
        }
    }

    // ---------- HYBRID AI PHOTO TRIAGE & SMART ORGANIZATION ----------
    fun analyzePhotoWithAi(uri: Uri, onResult: (AiPhotoTriageResult) -> Unit) {
        viewModelScope.launch {
            _isAiAnalyzing.value = true
            try {
                val (savedFile, _) = repo.saveCompressedImageToVault(uri, "ai")
                val key = _geminiApiKey.value.takeIf { it.isNotBlank() }
                val res = SmartPhotoAiEngine.analyzeSavedImage(app, savedFile, key)
                withContext(Dispatchers.Main) {
                    _isAiAnalyzing.value = false
                    onResult(res)
                }
            } catch (e: Exception) {
                _isAiAnalyzing.value = false
                _toastMessage.tryEmit("AI วิเคราะห์รูปไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun analyzeSharedTextWithAi(sharedText: String, onResult: (AiPhotoTriageResult) -> Unit) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                SmartPhotoAiEngine.classifyAndExtractFromText(sharedText, imagePath = "")
            }
            onResult(res)
        }
    }

    fun saveAiLogWithPhoto(assetId: String, log: ServiceLog, imagePath: String?, rawOcr: String) {
        viewModelScope.launch {
            repo.upsertServiceLog(log)
            if (!imagePath.isNullOrBlank()) {
                val f = File(imagePath)
                if (f.exists()) {
                    repo.upsertAttachment(
                        AttachmentItem(
                            id = UUID.randomUUID().toString(),
                            assetId = assetId,
                            serviceLogId = log.id,
                            filePath = f.absolutePath,
                            mimeType = "image/jpeg",
                            label = "ใบเสร็จ: ${log.title}",
                            ocrText = rawOcr,
                            sizeBytes = f.length()
                        )
                    )
                }
            }
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("AI บันทึก '${log.title}' พร้อมแนบใบเสร็จเรียบร้อย")
            scheduleAutoSync()
        }
    }

    fun saveAiApplianceWithSpecs(
        parentHomeId: String?,
        name: String,
        subtitle: String,
        specs: List<Pair<String, String>>,
        imagePath: String?,
        rawOcr: String
    ) {
        viewModelScope.launch {
            val newAssetId = UUID.randomUUID().toString()
            repo.upsertAsset(
                Asset(
                    id = newAssetId,
                    parentAssetId = parentHomeId,
                    type = AssetType.APPLIANCE,
                    name = name,
                    subtitle = subtitle
                )
            )
            specs.forEach { (k, v) ->
                repo.upsertSpec(
                    AssetSpec(
                        id = UUID.randomUUID().toString(),
                        assetId = newAssetId,
                        specKey = k,
                        specValue = v,
                        category = "ข้อมูลเครื่อง"
                    )
                )
            }
            if (!imagePath.isNullOrBlank()) {
                val f = File(imagePath)
                if (f.exists()) {
                    repo.upsertAttachment(
                        AttachmentItem(
                            id = UUID.randomUUID().toString(),
                            assetId = newAssetId,
                            filePath = f.absolutePath,
                            mimeType = "image/jpeg",
                            label = "ป้ายรุ่น $name",
                            ocrText = rawOcr,
                            sizeBytes = f.length()
                        )
                    )
                }
            }
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("AI สร้างอุปกรณ์ '$name' พร้อมสเปก ${specs.size} รายการแล้ว")
            scheduleAutoSync()
        }
    }

    fun attachSavedImageToAsset(assetId: String, imagePath: String, label: String, rawOcr: String) {
        viewModelScope.launch {
            val f = File(imagePath)
            if (f.exists()) {
                repo.upsertAttachment(
                    AttachmentItem(
                        id = UUID.randomUUID().toString(),
                        assetId = assetId,
                        filePath = f.absolutePath,
                        mimeType = "image/jpeg",
                        label = label,
                        ocrText = rawOcr,
                        sizeBytes = f.length()
                    )
                )
                _toastMessage.tryEmit("เก็บเอกสาร '$label' เข้า Vault แล้ว")
                scheduleAutoSync()
            }
        }
    }

    fun getLocalVaultSizeBytes(): Long {
        return repo.vaultFilesDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    }

    private fun scheduleAutoSync() {
        if (!_autoSyncEnabled.value) return
        if (!crypto.isUnlocked() && !crypto.tryAutoUnlockFromKeystore()) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            delay(1500)
            sync.syncNow()
        }
    }

    fun updateSearch(q: String) {
        _searchQuery.value = q
        viewModelScope.launch {
            _searchHits.value = if (q.isBlank()) emptyList() else repo.searchVault(q)
        }
    }

    fun saveAsset(asset: Asset) {
        viewModelScope.launch {
            repo.upsertAsset(asset)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("บันทึก ${asset.name} เรียบร้อย")
            scheduleAutoSync()
        }
    }

    fun deleteAsset(assetId: String) {
        viewModelScope.launch {
            repo.deleteAsset(assetId)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("ลบรายการแล้ว")
            scheduleAutoSync()
        }
    }

    fun saveSpec(spec: AssetSpec) {
        viewModelScope.launch {
            repo.upsertSpec(spec)
            _toastMessage.tryEmit("บันทึกสเปก ${spec.specKey} แล้ว")
            scheduleAutoSync()
        }
    }

    fun deleteSpec(specId: String) {
        viewModelScope.launch {
            repo.deleteSpec(specId)
            scheduleAutoSync()
        }
    }

    fun addTemplateSpecs(assetId: String, type: AssetType) {
        val list = when (type) {
            AssetType.CAR -> ThaiTemplates.carSpecs
            AssetType.HOME -> ThaiTemplates.homeSpecs
            else -> ThaiTemplates.applianceSpecs
        }
        viewModelScope.launch {
            val existingKeys = snapshot.value.specs.filter { it.assetId == assetId }.map { it.specKey }.toSet()
            var added = 0
            list.forEach { (k, cat) ->
                if (k !in existingKeys) {
                    repo.upsertSpec(AssetSpec(UUID.randomUUID().toString(), assetId, k, "-", cat))
                    added++
                }
            }
            _toastMessage.tryEmit("เพิ่มแม่แบบสเปกแล้ว $added รายการ")
            if (added > 0) scheduleAutoSync()
        }
    }

    fun saveReminder(rule: ReminderRule) {
        viewModelScope.launch {
            repo.upsertReminder(rule)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("ตั้งเตือน ${rule.title} แล้ว")
            scheduleAutoSync()
        }
    }

    fun completeReminder(rule: ReminderRule, cost: Double, odo: Int?, notes: String, techId: String? = null) {
        viewModelScope.launch {
            repo.completeReminder(rule, cost, odo, notes, techId)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("บันทึกเสร็จสิ้นและเลื่อนรอบถัดไปให้อัตโนมัติแล้ว")
            scheduleAutoSync()
        }
    }

    fun deleteReminder(ruleId: String) {
        viewModelScope.launch {
            repo.deleteReminder(ruleId)
            AssetVaultWidgetProvider.updateAll(app)
            scheduleAutoSync()
        }
    }

    fun saveServiceLog(log: ServiceLog) {
        viewModelScope.launch {
            repo.upsertServiceLog(log)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("บันทึกประวัติ ${log.title} แล้ว")
            scheduleAutoSync()
        }
    }

    fun deleteServiceLog(logId: String) {
        viewModelScope.launch {
            repo.deleteServiceLog(logId)
            scheduleAutoSync()
        }
    }

    fun saveCard(card: CardItem) {
        viewModelScope.launch {
            repo.upsertCard(card)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("บันทึกบัตร ${card.title} แล้ว")
            scheduleAutoSync()
        }
    }

    fun deleteCard(cardId: String) {
        viewModelScope.launch {
            repo.deleteCard(cardId)
            AssetVaultWidgetProvider.updateAll(app)
            _toastMessage.tryEmit("ลบบัตรแล้ว")
            scheduleAutoSync()
        }
    }

    fun saveTech(tech: ContactTech) {
        viewModelScope.launch {
            repo.upsertTech(tech)
            _toastMessage.tryEmit("บันทึกช่าง ${tech.name} แล้ว")
            scheduleAutoSync()
        }
    }

    fun deleteTech(techId: String) {
        viewModelScope.launch {
            repo.deleteTech(techId)
            scheduleAutoSync()
        }
    }

    fun attachImageWithOcr(
        uri: Uri,
        assetId: String?,
        serviceLogId: String?,
        label: String,
        isProtected: Boolean,
        onOcrReady: ((OcrReceiptSuggestion) -> Unit)? = null
    ) {
        viewModelScope.launch {
            try {
                val (file, size) = repo.saveCompressedImageToVault(uri, "doc")
                val ocrText = runCatching { VaultOcrEngine.recognizeTextFromUri(app, Uri.fromFile(file)) }.getOrDefault("")
                val att = AttachmentItem(
                    id = UUID.randomUUID().toString(),
                    assetId = assetId,
                    serviceLogId = serviceLogId,
                    filePath = file.absolutePath,
                    mimeType = "image/jpeg",
                    label = label.ifBlank { "รูปเอกสาร/ใบเสร็จ" },
                    ocrText = ocrText,
                    isProtected = isProtected,
                    sizeBytes = size
                )
                repo.upsertAttachment(att)
                if (onOcrReady != null && ocrText.isNotBlank()) {
                    onOcrReady(VaultOcrEngine.parseReceiptText(ocrText))
                }
                _toastMessage.tryEmit("แนบรูปและสแกนข้อความ OCR เรียบร้อย")
                scheduleAutoSync()
            } catch (e: Exception) {
                _toastMessage.tryEmit("แนบรูปไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun attachPdf(uri: Uri, assetId: String?, label: String, isProtected: Boolean) {
        viewModelScope.launch {
            try {
                val (file, size) = repo.saveFileUriToVault(uri, "pdf")
                repo.upsertAttachment(
                    AttachmentItem(
                        id = UUID.randomUUID().toString(),
                        assetId = assetId,
                        filePath = file.absolutePath,
                        mimeType = "application/pdf",
                        label = label.ifBlank { "เอกสาร PDF" },
                        isProtected = isProtected,
                        sizeBytes = size
                    )
                )
                _toastMessage.tryEmit("แนบไฟล์ PDF ลง Vault เรียบร้อย")
                scheduleAutoSync()
            } catch (e: Exception) {
                _toastMessage.tryEmit("แนบ PDF ไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun deleteAttachment(attId: String) {
        viewModelScope.launch {
            repo.deleteAttachment(attId)
            scheduleAutoSync()
        }
    }

    fun scanCardImageUri(uri: Uri, onResult: (savedPath: String, suggestion: OcrCardSuggestion) -> Unit) {
        viewModelScope.launch {
            try {
                val (file, _) = repo.saveCompressedImageToVault(uri, "card")
                val raw = runCatching { VaultOcrEngine.recognizeTextFromUri(app, Uri.fromFile(file)) }.getOrDefault("")
                val suggestion = VaultOcrEngine.parseCardText(raw)
                withContext(Dispatchers.Main) {
                    onResult(file.absolutePath, suggestion)
                }
            } catch (e: Exception) {
                _toastMessage.tryEmit("อ่าน OCR บัตรไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun scanReceiptImageUri(uri: Uri, onResult: (OcrReceiptSuggestion) -> Unit) {
        viewModelScope.launch {
            try {
                val raw = VaultOcrEngine.recognizeTextFromUri(app, uri)
                val parsed = VaultOcrEngine.parseReceiptText(raw)
                withContext(Dispatchers.Main) { onResult(parsed) }
            } catch (e: Exception) {
                _toastMessage.tryEmit("สแกนใบเสร็จไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun saveCardSideImageUri(uri: Uri, prefix: String, onSaved: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val (file, _) = repo.saveCompressedImageToVault(uri, prefix)
                withContext(Dispatchers.Main) { onSaved(file.absolutePath) }
            } catch (e: Exception) {
                _toastMessage.tryEmit("บันทึกรูปบัตรไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun exportCardWatermarkPdf(
        card: CardItem,
        purposeText: String,
        includeStrikeLines: Boolean,
        includeDateStamp: Boolean,
        color: WatermarkColor,
        onFileReady: (File) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    PdfReportExporter.exportWatermarkedCardCopyPdf(
                        context = app,
                        card = card,
                        purposeText = purposeText,
                        includeStrikeLines = includeStrikeLines,
                        includeDateStamp = includeDateStamp,
                        watermarkColor = color
                    )
                }
                withContext(Dispatchers.Main) { onFileReady(file) }
            } catch (e: Exception) {
                _toastMessage.tryEmit("สร้างสำเนา PDF ไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun exportAssetQrStickerPdf(assetId: String, onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            val snap = snapshot.value
            val asset = snap.assets.find { it.id == assetId } ?: return@launch
            try {
                val file = withContext(Dispatchers.IO) {
                    AssetQrHelper.exportStickerPdf(
                        context = app,
                        asset = asset,
                        specs = snap.specs.filter { it.assetId == assetId }
                    )
                }
                withContext(Dispatchers.Main) { onFileReady(file) }
            } catch (e: Exception) {
                _toastMessage.tryEmit("สร้างป้าย QR ไม่สำเร็จ: ${e.message}")
            }
        }
    }

    // ---------- CLOUDFLARE E2EE SYNC ----------
    fun unlockAndSyncCloudflare(passphrase: String) {
        viewModelScope.launch {
            val res = sync.setupOrUnlockE2eeVault(passphrase)
            if (res.isSuccess) {
                val syncRes = sync.syncNow()
                _toastMessage.tryEmit(syncRes.getOrElse { it.message ?: "ซิงค์ไม่สำเร็จ" })
            } else {
                _toastMessage.tryEmit(res.exceptionOrNull()?.message ?: "รหัสผ่านหลักไม่ถูกต้อง")
            }
        }
    }

    fun lockE2eeVault() {
        crypto.lockMemory()
        sync.refreshLocalStatus("ล็อกกุญแจ E2EE แล้ว — กรุณาใส่รหัสผ่านหลักเมื่อต้องการซิงค์อีกครั้ง")
        _toastMessage.tryEmit("ล็อกกุญแจ E2EE เรียบร้อย")
    }

    fun syncNow() {
        viewModelScope.launch {
            val res = sync.syncNow()
            _toastMessage.tryEmit(res.getOrElse { it.message ?: "ซิงค์ไม่สำเร็จ" })
            AssetVaultWidgetProvider.updateAll(app)
        }
    }

    fun saveCloudflareConfig(url: String, token: String) {
        sync.saveEndpointConfig(url, token)
        viewModelScope.launch { sync.fetchRemoteStatsOnly() }
        _toastMessage.tryEmit("อัปเดต Cloudflare Endpoint แล้ว")
    }

    // ---------- PDF & ZIP EXPORT ----------
    fun exportAssetPdf(assetId: String, onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            val snap = snapshot.value
            val asset = snap.assets.find { it.id == assetId } ?: return@launch
            val file = withContext(Dispatchers.IO) {
                PdfReportExporter.exportAssetHistoryPdf(
                    context = app,
                    asset = asset,
                    specs = snap.specs.filter { it.assetId == assetId },
                    reminders = snap.reminders.filter { it.assetId == assetId },
                    logs = snap.logs.filter { it.assetId == assetId }
                )
            }
            onFileReady(file)
        }
    }

    fun exportLocalZip(onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            val dir = File(app.cacheDir, "exports").apply { mkdirs() }
            val out = File(dir, "AssetVault_Backup_${System.currentTimeMillis()}.zip")
            repo.exportLocalBackupZip(out)
            onFileReady(out)
        }
    }

    fun importLocalZip(uri: Uri) {
        viewModelScope.launch {
            try {
                val count = repo.importLocalBackupZip(uri)
                AssetVaultWidgetProvider.updateAll(app)
                _toastMessage.tryEmit("กู้คืนข้อมูลสำเร็จ $count รายการ")
                scheduleAutoSync()
            } catch (e: Exception) {
                _toastMessage.tryEmit("กู้คืนไม่สำเร็จ: ${e.message}")
            }
        }
    }

    fun testReminderNow() {
        ReminderWorker.runNow(app)
        _toastMessage.tryEmit("ส่งคำสั่งตรวจสอบและแจ้งเตือนรายการเร่งด่วนแล้ว")
    }
}
