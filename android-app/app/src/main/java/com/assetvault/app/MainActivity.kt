package com.assetvault.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.assetvault.app.ai.AiPhotoTriageResult
import com.assetvault.app.data.model.AssetType
import com.assetvault.app.data.model.OcrCardSuggestion
import com.assetvault.app.data.model.OcrReceiptSuggestion
import com.assetvault.app.qr.AssetQrHelper
import com.assetvault.app.ui.AppThemeMode
import com.assetvault.app.ui.VaultViewModel
import com.assetvault.app.ui.camera.CardCameraOverlay
import com.assetvault.app.ui.camera.QrScannerOverlay
import com.assetvault.app.ui.screens.*
import com.assetvault.app.ui.security.BiometricHelper
import com.assetvault.app.ui.theme.AssetVaultTheme
import com.assetvault.app.ui.theme.OneUiPillShape
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

private enum class VaultTab(val label: String, val icon: ImageVector) {
    DASHBOARD("ภาพรวม", Icons.Default.Dashboard),
    ASSETS("บ้าน & รถ", Icons.Default.HomeWork),
    CARDS("บัตร", Icons.Default.CreditCard),
    TECHS("ช่าง", Icons.Default.Engineering),
    SYNC("ตั้งค่า", Icons.Default.Settings)
}

class MainActivity : FragmentActivity() {

    companion object {
        const val ACTION_AI_SCAN = "com.assetvault.app.ACTION_AI_SCAN"
        const val ACTION_QR_SCAN = "com.assetvault.app.ACTION_QR_SCAN"
        const val ACTION_QUICK_COPY = "com.assetvault.app.ACTION_QUICK_COPY"
        const val ACTION_FUEL_LOG = "com.assetvault.app.ACTION_FUEL_LOG"
    }

    private val incomingIntentFlow = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incomingIntentFlow.value = intent

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }

        setContent {
            val vm: VaultViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            val pendingIntent by incomingIntentFlow.collectAsStateWithLifecycle()
            val isDark = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            AssetVaultTheme(darkTheme = isDark) {
                AssetVaultRoot(
                    activity = this,
                    vm = vm,
                    incomingIntent = pendingIntent,
                    onConsumeIntent = { incomingIntentFlow.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingIntentFlow.value = intent
    }

    fun shareFile(file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    fun viewFile(file: File, mimeType: String) {
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure { shareFile(file, mimeType, "เปิดเอกสาร") }
    }
}

@Composable
private fun AssetVaultRoot(
    activity: MainActivity,
    vm: VaultViewModel = viewModel(),
    incomingIntent: Intent? = null,
    onConsumeIntent: () -> Unit = {}
) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val upcoming by vm.upcomingItems.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchHits by vm.searchHits.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val useBuddhistEra by vm.useBuddhistEra.collectAsStateWithLifecycle()
    val autoSyncEnabled by vm.autoSyncEnabled.collectAsStateWithLifecycle()
    val notificationsEnabled by vm.notificationsEnabled.collectAsStateWithLifecycle()
    val defaultAlertDays by vm.defaultAlertDays.collectAsStateWithLifecycle()
    val biometricAppLock by vm.biometricAppLock.collectAsStateWithLifecycle()
    val secureCardScreen by vm.secureCardScreen.collectAsStateWithLifecycle()
    val geminiApiKey by vm.geminiApiKey.collectAsStateWithLifecycle()
    val isAiAnalyzing by vm.isAiAnalyzing.collectAsStateWithLifecycle()
    val githubRepo by vm.githubRepo.collectAsStateWithLifecycle()
    val githubToken by vm.githubToken.collectAsStateWithLifecycle()
    val updateState by vm.updateState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(VaultTab.DASHBOARD) }
    var assetBackStack by remember { mutableStateOf<List<String>>(emptyList()) }
    val selectedAssetId = assetBackStack.lastOrNull()
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var showQuickCopyDialog by remember { mutableStateOf(false) }
    var pendingAiTriage by remember { mutableStateOf<AiPhotoTriageResult?>(null) }
    var pendingSharedPdfUri by remember { mutableStateOf<Uri?>(null) }
    var autoOpenFuelLog by remember { mutableStateOf(false) }
    var isAppUnlocked by remember { mutableStateOf(!biometricAppLock) }
    var showCameraMode by remember { mutableStateOf<String?>(null) } // "CARD" | "RECEIPT" | "CARD_SIDE" | "QR" | "AI_PHOTO"
    var pendingOcrImagePath by remember { mutableStateOf<String?>(null) }
    var pendingOcrSuggestion by remember { mutableStateOf<OcrCardSuggestion?>(null) }
    var pendingReceiptCallback by remember { mutableStateOf<((OcrReceiptSuggestion) -> Unit)?>(null) }
    var pendingCardSidePrefix by remember { mutableStateOf("card_back") }
    var pendingCardSideCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var pendingAttachAssetId by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Toggle FLAG_SECURE automatically when viewing Card Vault screen
    DisposableEffect(currentTab, secureCardScreen) {
        if (currentTab == VaultTab.CARDS && secureCardScreen) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { }
    }

    // Launchers
    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            showCameraMode = null
            vm.showMessage("กรุณาอนุญาตสิทธิ์กล้องเพื่อสแกน")
        }
    }

    val pickCardImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            vm.scanCardImageUri(uri) { path, sug ->
                pendingOcrImagePath = path
                pendingOcrSuggestion = sug
            }
        }
    }

    val pickCardSideLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val cb = pendingCardSideCallback
        pendingCardSideCallback = null
        if (uri != null && cb != null) {
            vm.saveCardSideImageUri(uri, pendingCardSidePrefix, cb)
        }
    }

    val pickAssetImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val aid = pendingAttachAssetId
        if (uri != null && aid != null) {
            vm.attachImageWithOcr(uri, aid, null, "รูปเอกสาร/ใบเสร็จ", false)
        }
    }

    val pickAssetPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val aid = pendingAttachAssetId
        if (uri != null && aid != null) {
            vm.attachPdf(uri, aid, "เอกสาร PDF", false)
        }
    }

    val pickImportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) vm.importLocalZip(uri)
    }

    fun launchCamera(mode: String) {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            showCameraMode = mode
        } else {
            showCameraMode = mode
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Handle Android Share Sheet (ACTION_SEND), App Shortcuts, and Quick Settings Tile intents!
    LaunchedEffect(incomingIntent, isAppUnlocked) {
        val intent = incomingIntent ?: return@LaunchedEffect
        if (!isAppUnlocked) return@LaunchedEffect
        when (intent.action) {
            MainActivity.ACTION_AI_SCAN -> launchCamera("AI_PHOTO")
            MainActivity.ACTION_QR_SCAN -> launchCamera("QR")
            MainActivity.ACTION_QUICK_COPY -> showQuickCopyDialog = true
            MainActivity.ACTION_FUEL_LOG -> {
                val firstCar = snapshot.assets.firstOrNull { it.type == AssetType.CAR }
                if (firstCar != null) {
                    assetBackStack = listOf(firstCar.id)
                    autoOpenFuelLog = true
                    currentTab = VaultTab.ASSETS
                } else {
                    currentTab = VaultTab.ASSETS
                }
            }
            Intent.ACTION_SEND -> {
                val mime = intent.type.orEmpty()
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                when {
                    mime.startsWith("image/") && streamUri != null -> {
                        vm.analyzePhotoWithAi(streamUri) { pendingAiTriage = it }
                    }
                    mime == "application/pdf" && streamUri != null -> {
                        pendingSharedPdfUri = streamUri
                    }
                    mime.startsWith("text/") -> {
                        val txt = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                        if (txt.isNotBlank()) {
                            vm.analyzeSharedTextWithAi(txt) { pendingAiTriage = it }
                        }
                    }
                }
            }
        }
        onConsumeIntent()
    }

    // Full Android Edge-Swipe Back Navigation + Exit Confirmation Gate
    BackHandler(enabled = true) {
        when {
            biometricAppLock && !isAppUnlocked -> {
                activity.finish()
            }
            showExitConfirmDialog -> {
                showExitConfirmDialog = false
            }
            showQuickCopyDialog -> {
                showQuickCopyDialog = false
            }
            pendingAiTriage != null -> {
                pendingAiTriage = null
            }
            pendingSharedPdfUri != null -> {
                pendingSharedPdfUri = null
            }
            showCameraMode != null -> {
                showCameraMode = null
                pendingReceiptCallback = null
                pendingCardSideCallback = null
            }
            currentTab == VaultTab.ASSETS && assetBackStack.isNotEmpty() -> {
                assetBackStack = assetBackStack.dropLast(1)
            }
            currentTab == VaultTab.DASHBOARD && searchQuery.isNotBlank() -> {
                vm.updateSearch("")
            }
            currentTab != VaultTab.DASHBOARD -> {
                assetBackStack = emptyList()
                currentTab = VaultTab.DASHBOARD
            }
            else -> {
                showExitConfirmDialog = true
            }
        }
    }

    // App-level Biometric Lock Gate
    if (biometricAppLock && !isAppUnlocked) {
        LaunchedEffect(Unit) {
            if (BiometricHelper.canAuthenticate(activity)) {
                BiometricHelper.authenticate(
                    activity = activity,
                    title = "ปลดล็อก AssetVault",
                    subtitle = "ยืนยันตัวตนเพื่อเข้าถึงข้อมูลบ้าน รถ และบัตรสำคัญ",
                    onSuccess = { isAppUnlocked = true },
                    onError = {}
                )
            } else {
                isAppUnlocked = true
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Text("AssetVault ถูกล็อกอยู่", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Button(onClick = {
                    BiometricHelper.authenticate(
                        activity = activity,
                        title = "ปลดล็อก AssetVault",
                        subtitle = "สแกนลายนิ้วมือหรือรหัสผ่านเครื่อง",
                        onSuccess = { isAppUnlocked = true },
                        onError = {}
                    )
                }) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("ปลดล็อก")
                }
            }
        }
        return
    }

    // Full-screen QR Scanner Overlay
    if (showCameraMode == "QR" && ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
        QrScannerOverlay(
            onQrDetected = { raw ->
                showCameraMode = null
                val assetId = AssetQrHelper.parseAssetIdFromQr(raw)
                val target = assetId?.let { id -> snapshot.assets.find { it.id == id } }
                if (target != null) {
                    assetBackStack = listOf(target.id)
                    currentTab = VaultTab.ASSETS
                    vm.showMessage("เปิดข้อมูล: ${target.name}")
                } else {
                    vm.showMessage("ไม่พบทรัพย์สินสำหรับ QR นี้ในคลังข้อมูล")
                }
            },
            onDismiss = { showCameraMode = null }
        )
        return
    }

    // Full-screen CameraX Overlay when scanning Card, Card Back Side, or Receipt
    if (showCameraMode != null && showCameraMode != "QR" && ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
        CardCameraOverlay(
            guideTitle = when (showCameraMode) {
                "AI_PHOTO" -> "✨ ถ่ายรูปอะไรก็ได้ (บัตร / สลิป / ใบเสร็จ / ป้ายรุ่นแอร์ / นามบัตร) AI จะคัดแยกให้"
                "CARD" -> "วางด้านหน้าบัตรในกรอบ เพื่อดึงข้อมูล OCR"
                "CARD_SIDE" -> "วางบัตรให้อยู่ในกรอบ แล้วกดถ่ายรูป"
                else -> "ถ่ายรูปใบเสร็จเพื่อดึงยอดเงินและวันที่"
            },
            onCaptured = { uri ->
                val mode = showCameraMode
                showCameraMode = null
                when (mode) {
                    "AI_PHOTO" -> {
                        vm.analyzePhotoWithAi(uri) { res ->
                            pendingAiTriage = res
                        }
                    }
                    "CARD" -> {
                        vm.scanCardImageUri(uri) { path, sug ->
                            pendingOcrImagePath = path
                            pendingOcrSuggestion = sug
                            currentTab = VaultTab.CARDS
                        }
                    }
                    "CARD_SIDE" -> {
                        val cb = pendingCardSideCallback
                        pendingCardSideCallback = null
                        if (cb != null) vm.saveCardSideImageUri(uri, pendingCardSidePrefix, cb)
                    }
                    "RECEIPT" -> {
                        val cb = pendingReceiptCallback
                        pendingReceiptCallback = null
                        if (cb != null) vm.scanReceiptImageUri(uri, cb)
                    }
                }
            },
            onDismiss = {
                showCameraMode = null
                pendingReceiptCallback = null
                pendingCardSideCallback = null
            }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 86.dp)
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "tabTransition"
                ) { tab ->
                    when (tab) {
                        VaultTab.DASHBOARD -> DashboardScreen(
                            snapshot = snapshot,
                            upcoming = upcoming,
                            syncStatus = syncStatus,
                            updateState = updateState,
                            searchQuery = searchQuery,
                            searchHits = searchHits,
                            onSearchChange = vm::updateSearch,
                            onSyncClick = vm::syncNow,
                            onOpenAsset = { aid ->
                                assetBackStack = listOf(aid)
                                currentTab = VaultTab.ASSETS
                            },
                            onGoCards = { currentTab = VaultTab.CARDS },
                            onGoSyncSettings = { currentTab = VaultTab.SYNC },
                            onLaunchQrScanner = { launchCamera("QR") },
                            onLaunchAiScan = { launchCamera("AI_PHOTO") },
                            onOpenQuickCopy = { showQuickCopyDialog = true },
                            onQuickLogFuel = {
                                val firstCar = snapshot.assets.firstOrNull { it.type == AssetType.CAR }
                                if (firstCar != null) {
                                    assetBackStack = listOf(firstCar.id)
                                    autoOpenFuelLog = true
                                    currentTab = VaultTab.ASSETS
                                } else {
                                    currentTab = VaultTab.ASSETS
                                    vm.showMessage("กรุณาเพิ่มข้อมูลรถยนต์ก่อนบันทึกน้ำมัน/EV")
                                }
                            },
                            onDownloadUpdate = { vm.downloadAndInstallUpdate(activity) }
                        )

                        VaultTab.ASSETS -> AssetsScreen(
                            snapshot = snapshot,
                            selectedAssetId = selectedAssetId,
                            autoOpenFuelLog = autoOpenFuelLog,
                            onConsumeAutoOpenFuelLog = { autoOpenFuelLog = false },
                            onSelectAsset = { aid ->
                                assetBackStack = if (aid == null) {
                                    assetBackStack.dropLast(1)
                                } else if (assetBackStack.lastOrNull() == aid) {
                                    assetBackStack
                                } else {
                                    assetBackStack + aid
                                }
                            },
                            onLaunchQrScanner = { launchCamera("QR") },
                            onSaveAsset = vm::saveAsset,
                            onDeleteAsset = vm::deleteAsset,
                            onSaveSpec = vm::saveSpec,
                            onDeleteSpec = vm::deleteSpec,
                            onAddTemplateSpecs = vm::addTemplateSpecs,
                            onSaveReminder = vm::saveReminder,
                            onCompleteReminder = vm::completeReminder,
                            onDeleteReminder = vm::deleteReminder,
                            onSaveLog = vm::saveServiceLog,
                            onDeleteLog = vm::deleteServiceLog,
                            onPickImageForAsset = { aid ->
                                pendingAttachAssetId = aid
                                pickAssetImageLauncher.launch("image/*")
                            },
                            onPickPdfForAsset = { aid ->
                                pendingAttachAssetId = aid
                                pickAssetPdfLauncher.launch("application/pdf")
                            },
                            onScanReceiptForLog = { cb ->
                                pendingReceiptCallback = cb
                                launchCamera("RECEIPT")
                            },
                            onOpenAttachment = { att ->
                                activity.viewFile(File(att.filePath), att.mimeType)
                            },
                            onDeleteAttachment = vm::deleteAttachment,
                            onExportPdf = { aid ->
                                vm.exportAssetPdf(aid) { file ->
                                    activity.shareFile(file, "application/pdf", "ส่งออกรายงานประวัติ PDF")
                                }
                            },
                            onExportQrStickerPdf = { aid ->
                                vm.exportAssetQrStickerPdf(aid) { file ->
                                    activity.shareFile(file, "application/pdf", "พิมพ์ / แชร์สติ๊กเกอร์ QR PDF")
                                }
                            }
                        )

                        VaultTab.CARDS -> CardsScreen(
                            cards = snapshot.cards,
                            pendingOcrImagePath = pendingOcrImagePath,
                            pendingOcrSuggestion = pendingOcrSuggestion,
                            onClearPendingOcr = {
                                pendingOcrImagePath = null
                                pendingOcrSuggestion = null
                            },
                            onLaunchCameraScan = { launchCamera("CARD") },
                            onLaunchGalleryScan = { pickCardImageLauncher.launch("image/*") },
                            onCaptureCardSide = { prefix, onSaved ->
                                pendingCardSidePrefix = prefix
                                pendingCardSideCallback = onSaved
                                launchCamera("CARD_SIDE")
                            },
                            onPickCardSideFromGallery = { prefix, onSaved ->
                                pendingCardSidePrefix = prefix
                                pendingCardSideCallback = onSaved
                                pickCardSideLauncher.launch("image/*")
                            },
                            onExportWatermarkedCopy = { card, purpose, strike, includeDate, color ->
                                vm.exportCardWatermarkPdf(card, purpose, strike, includeDate, color) { file ->
                                    activity.shareFile(file, "application/pdf", "แชร์สำเนาบัตรพร้อมลายน้ำ A4")
                                }
                            },
                            onSaveCard = vm::saveCard,
                            onDeleteCard = vm::deleteCard,
                            onRequestBiometricReveal = { onUnlocked ->
                                if (BiometricHelper.canAuthenticate(activity)) {
                                    BiometricHelper.authenticate(
                                        activity = activity,
                                        title = "ยืนยันตัวตนเพื่อดูเลขบัตร",
                                        subtitle = "สแกนลายนิ้วมือเพื่อแสดงหมายเลขบัตรเต็ม",
                                        onSuccess = onUnlocked,
                                        onError = {}
                                    )
                                } else {
                                    onUnlocked()
                                }
                            },
                            onShowMessage = vm::showMessage
                        )

                        VaultTab.TECHS -> TechsScreen(
                            techs = snapshot.techs,
                            onSaveTech = vm::saveTech,
                            onDeleteTech = vm::deleteTech,
                            onShowMessage = vm::showMessage
                        )

                        VaultTab.SYNC -> SettingsSyncScreen(
                            syncStatus = syncStatus,
                            apiUrl = vm.sync.getApiUrl(),
                            apiToken = vm.sync.getApiToken(),
                            themeMode = themeMode,
                            useBuddhistEra = useBuddhistEra,
                            autoSyncEnabled = autoSyncEnabled,
                            notificationsEnabled = notificationsEnabled,
                            defaultAlertDays = defaultAlertDays,
                            biometricAppLock = biometricAppLock,
                            secureCardScreen = secureCardScreen,
                            geminiApiKey = geminiApiKey,
                            githubRepo = githubRepo,
                            githubToken = githubToken,
                            updateState = updateState,
                            localRecordCount = snapshot.assets.size + snapshot.specs.size + snapshot.reminders.size + snapshot.logs.size + snapshot.cards.size + snapshot.techs.size,
                            localVaultSizeBytes = remember(snapshot.attachments, snapshot.cards) { vm.getLocalVaultSizeBytes() },
                            onSetThemeMode = vm::setThemeMode,
                            onSetUseBuddhistEra = vm::setUseBuddhistEra,
                            onSetAutoSyncEnabled = vm::setAutoSyncEnabled,
                            onSetNotificationsEnabled = vm::setNotificationsEnabled,
                            onSetDefaultAlertDays = vm::setDefaultAlertDays,
                            onSetGeminiApiKey = vm::setGeminiApiKey,
                            onSaveGitHubConfig = vm::saveGitHubUpdateConfig,
                            onCheckGitHubUpdate = { vm.checkForGitHubUpdate(silent = false) },
                            onDownloadGitHubUpdate = { vm.downloadAndInstallUpdate(activity) },
                            onOpenQuickCopy = { showQuickCopyDialog = true },
                            onUnlockAndSync = vm::unlockAndSyncCloudflare,
                            onLockE2ee = vm::lockE2eeVault,
                            onSyncNow = vm::syncNow,
                            onSaveEndpoint = vm::saveCloudflareConfig,
                            onToggleBiometricAppLock = vm::setBiometricAppLock,
                            onToggleSecureCardScreen = vm::setSecureCardScreen,
                            onExportZip = {
                                vm.exportLocalZip { file ->
                                    activity.shareFile(file, "application/zip", "บันทึกไฟล์สำรอง AssetVault (.zip)")
                                }
                            },
                            onImportZip = { pickImportZipLauncher.launch("application/zip") },
                            onTestNotification = vm::testReminderNow
                        )
                    }
                }
            }
        }

        // Expressive Floating Pill Bottom Navigation Island (hidden inside Asset Detail view)
        if (!(currentTab == VaultTab.ASSETS && selectedAssetId != null)) {
            FloatingNavIsland(
                currentTab = currentTab,
                onSelectTab = { tab ->
                    if (tab != VaultTab.ASSETS) assetBackStack = emptyList()
                    currentTab = tab
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        if (showExitConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showExitConfirmDialog = false },
                icon = {
                    Icon(
                        Icons.Default.ExitToApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("ออกจาก AssetVault?") },
                text = { Text("ต้องการปิดแอป AssetVault หรือไม่? ข้อมูลของคุณถูกบันทึกและซิงค์ไว้อย่างปลอดภัยแล้ว") },
                confirmButton = {
                    Button(
                        onClick = {
                            showExitConfirmDialog = false
                            activity.finish()
                        }
                    ) {
                        Text("ออกจากแอป")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showExitConfirmDialog = false }) {
                        Text("อยู่ต่อ")
                    }
                }
            )
        }

        // AI Analyzing Loading Overlay
        if (isAiAnalyzing) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("✨ AI กำลังวิเคราะห์และคัดแยกภาพ...") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Text("กำลังอ่านข้อความ แยกประเภท และดึงข้อมูลสำคัญให้คุณ", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {}
            )
        }

        // AI Photo Triage Review Dialog (from Camera AI Scan or Android Share Sheet!)
        pendingAiTriage?.let { triage ->
            AiPhotoTriageDialog(
                result = triage,
                snapshot = snapshot,
                onDismiss = { pendingAiTriage = null },
                onSaveCard = { card ->
                    vm.saveCard(card)
                    pendingAiTriage = null
                    currentTab = VaultTab.CARDS
                },
                onSaveLogWithPhoto = { aid, log, path, ocr ->
                    vm.saveAiLogWithPhoto(aid, log, path, ocr)
                    pendingAiTriage = null
                    assetBackStack = listOf(aid)
                    currentTab = VaultTab.ASSETS
                },
                onSaveApplianceWithSpecs = { homeId, name, sub, specs, path, ocr ->
                    vm.saveAiApplianceWithSpecs(homeId, name, sub, specs, path, ocr)
                    pendingAiTriage = null
                    currentTab = VaultTab.ASSETS
                },
                onSaveTech = { tech ->
                    vm.saveTech(tech)
                    pendingAiTriage = null
                    currentTab = VaultTab.TECHS
                },
                onSaveDocument = { aid, path, label, ocr ->
                    vm.attachSavedImageToAsset(aid, path, label, ocr)
                    pendingAiTriage = null
                    assetBackStack = listOf(aid)
                    currentTab = VaultTab.ASSETS
                }
            )
        }

        // Shared PDF Import Dialog (from LINE / Gmail / Files)
        pendingSharedPdfUri?.let { pdfUri ->
            SharedPdfImportDialog(
                assets = snapshot.assets,
                onDismiss = { pendingSharedPdfUri = null },
                onConfirm = { aid, label ->
                    vm.attachPdf(pdfUri, aid, label, false)
                    pendingSharedPdfUri = null
                    if (aid != null) {
                        assetBackStack = listOf(aid)
                        currentTab = VaultTab.ASSETS
                    }
                }
            )
        }

        // Quick Copy Sheet (from Samsung Quick Settings Tile, App Shortcut, or Dashboard)
        if (showQuickCopyDialog) {
            QuickCopyOverlayDialog(
                snapshot = snapshot,
                onDismiss = { showQuickCopyDialog = false },
                onRequestBiometric = { onUnlocked ->
                    if (BiometricHelper.canAuthenticate(activity)) {
                        BiometricHelper.authenticate(
                            activity = activity,
                            title = "ยืนยันตัวตนเพื่อคัดลอกเลขบัตร",
                            subtitle = "สแกนลายนิ้วมือเพื่อคัดลอกข้อมูลสำคัญ",
                            onSuccess = onUnlocked,
                            onError = {}
                        )
                    } else {
                        onUnlocked()
                    }
                },
                onCopied = vm::showMessage
            )
        }
    }
}

@Composable
private fun FloatingNavIsland(
    currentTab: VaultTab,
    onSelectTab: (VaultTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        shadowElevation = 10.dp,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            VaultTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                val fg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(bg)
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = fg,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
