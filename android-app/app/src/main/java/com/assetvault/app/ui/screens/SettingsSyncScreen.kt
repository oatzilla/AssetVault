package com.assetvault.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.assetvault.app.BuildConfig
import com.assetvault.app.data.model.FormatUtils
import com.assetvault.app.data.model.SyncStatusState
import com.assetvault.app.system.SystemBridgeHelper
import com.assetvault.app.ui.AppThemeMode
import com.assetvault.app.ui.AppUpdateUiState
import com.assetvault.app.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsSyncScreen(
    syncStatus: SyncStatusState,
    apiUrl: String,
    apiToken: String,
    themeMode: AppThemeMode,
    useBuddhistEra: Boolean,
    autoSyncEnabled: Boolean,
    notificationsEnabled: Boolean,
    defaultAlertDays: Int,
    biometricAppLock: Boolean,
    secureCardScreen: Boolean,
    geminiApiKey: String,
    githubRepo: String,
    githubToken: String,
    updateState: AppUpdateUiState,
    localRecordCount: Int,
    localVaultSizeBytes: Long,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onSetUseBuddhistEra: (Boolean) -> Unit,
    onSetAutoSyncEnabled: (Boolean) -> Unit,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onSetDefaultAlertDays: (Int) -> Unit,
    onSetGeminiApiKey: (String) -> Unit,
    onSaveGitHubConfig: (String, String) -> Unit,
    onCheckGitHubUpdate: () -> Unit,
    onDownloadGitHubUpdate: () -> Unit,
    onOpenQuickCopy: () -> Unit,
    onUnlockAndSync: (String) -> Unit,
    onLockE2ee: () -> Unit,
    onSyncNow: () -> Unit,
    onSaveEndpoint: (String, String) -> Unit,
    onToggleBiometricAppLock: (Boolean) -> Unit,
    onToggleSecureCardScreen: (Boolean) -> Unit,
    onExportZip: () -> Unit,
    onImportZip: () -> Unit,
    onTestNotification: () -> Unit
) {
    val context = LocalContext.current
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var showEndpointDialog by remember { mutableStateOf(false) }
    var showGeminiKeyDialog by remember { mutableStateOf(false) }
    var showGitHubConfigDialog by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }

    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("ตั้งค่า & ซิงค์", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("ปรับแต่งแอป ความปลอดภัย และ Cloudflare E2EE", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 1. Cloudflare E2EE Sync Card
        item {
            Card(
                shape = BentoCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            imageVector = if (syncStatus.isUnlocked) Icons.Default.CloudDone else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (syncStatus.isUnlocked) UrgencyGreen else MaterialTheme.colorScheme.primary
                        )
                        Column(Modifier.weight(1f)) {
                            Text("Cloudflare D1 (E2EE)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (syncStatus.isUnlocked) "เชื่อมต่อและเข้ารหัส AES-256-GCM แล้ว" else "ยังไม่ได้ปลดล็อกกุญแจ E2EE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (syncStatus.isUnlocked) UrgencyGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = if (syncStatus.isUnlocked) UrgencyGreenBg else MaterialTheme.colorScheme.primaryContainer,
                        shape = ExpressiveChipShape
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (syncStatus.isUnlocked) "✓ ซิงค์แบบเข้ารหัสพร้อมใช้งาน" else "🔐 กรุณาตั้งหรือปลดล็อกรหัสผ่านหลัก E2EE",
                                fontWeight = FontWeight.Bold,
                                color = if (syncStatus.isUnlocked) UrgencyGreen else MaterialTheme.colorScheme.primary
                            )
                            Text(syncStatus.message, style = MaterialTheme.typography.bodySmall, color = Color(0xFF1F2937))
                            val lastSyncStr = if (syncStatus.lastSyncTime > 0) {
                                "${FormatUtils.formatDateThaiBe(syncStatus.lastSyncTime)} เวลา ${timeFmt.format(Date(syncStatus.lastSyncTime))}"
                            } else "ยังไม่เคยซิงค์"
                            Text(
                                text = "บนคลาวด์: ${syncStatus.remoteRecordsActive} รายการ • ${syncStatus.remoteBlobsCount} ไฟล์ | ล่าสุด: $lastSyncStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF4B5563)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("ซิงค์อัตโนมัติ (Auto-Sync)", fontWeight = FontWeight.Medium)
                            Text("เข้ารหัสและส่งขึ้น Cloudflare ทันทีหลังเพิ่ม/แก้ไขข้อมูล", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoSyncEnabled, onCheckedChange = onSetAutoSyncEnabled)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (syncStatus.isUnlocked) {
                            Button(
                                onClick = onSyncNow,
                                enabled = !syncStatus.isSyncing,
                                modifier = Modifier.weight(1.2f),
                                shape = ExpressiveChipShape
                            ) {
                                if (syncStatus.isSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    Spacer(Modifier.width(6.dp))
                                } else {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("ซิงค์ข้อมูลทันที")
                            }
                            OutlinedButton(
                                onClick = onLockE2ee,
                                enabled = !syncStatus.isSyncing,
                                modifier = Modifier.weight(0.8f),
                                shape = ExpressiveChipShape
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ล็อกกุญแจ")
                            }
                        } else {
                            Button(
                                onClick = { showPassphraseDialog = true },
                                enabled = !syncStatus.isSyncing,
                                modifier = Modifier.fillMaxWidth(),
                                shape = ExpressiveChipShape
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("ปลดล็อก / ตั้งรหัสผ่านหลัก E2EE")
                            }
                        }
                    }
                }
            }
        }

        // 2. GitHub In-App OTA Self-Update Card (NEW in v1.4!)
        item {
            Card(
                shape = BentoCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = if (updateState.availableUpdate != null) UrgencyGreen else MaterialTheme.colorScheme.primary
                        )
                        Column(Modifier.weight(1f)) {
                            Text("อัปเดตแอปจาก GitHub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Repo: $githubRepo • v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = if (updateState.availableUpdate != null) UrgencyGreenBg else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = updateState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (updateState.availableUpdate != null) UrgencyGreen else MaterialTheme.colorScheme.onSurface
                            )
                            updateState.availableUpdate?.let { upd ->
                                val mb = String.format(Locale.US, "%.1f MB", upd.assetSizeBytes / (1024.0 * 1024.0))
                                Text(
                                    text = "ไฟล์: ${upd.assetName} ($mb)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF374151)
                                )
                                if (upd.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = upd.releaseNotes.take(180),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF4B5563)
                                    )
                                }
                            }
                        }
                    }

                    if (updateState.isDownloading) {
                        LinearProgressIndicator(
                            progress = { updateState.downloadProgress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(OneUiPillShape)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (updateState.availableUpdate != null) {
                            Button(
                                onClick = onDownloadGitHubUpdate,
                                enabled = !updateState.isDownloading,
                                modifier = Modifier.weight(1.2f),
                                shape = ExpressiveChipShape
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    when {
                                        updateState.isDownloading -> "กำลังโหลด ${(updateState.downloadProgress * 100).toInt()}%"
                                        updateState.downloadedApk != null -> "ติดตั้งทับทันที"
                                        else -> "ดาวน์โหลด & อัปเดต"
                                    }
                                )
                            }
                        } else {
                            Button(
                                onClick = onCheckGitHubUpdate,
                                enabled = !updateState.isChecking && !updateState.isDownloading,
                                modifier = Modifier.weight(1.2f),
                                shape = ExpressiveChipShape
                            ) {
                                if (updateState.isChecking) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    Spacer(Modifier.width(6.dp))
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text("ตรวจสอบอัปเดต")
                            }
                        }
                        OutlinedButton(
                            onClick = { showGitHubConfigDialog = true },
                            modifier = Modifier.weight(0.8f),
                            shape = ExpressiveChipShape
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (githubToken.isNotBlank()) "Token ✓" else "ตั้งค่า")
                        }
                    }
                }
            }
        }

        // 3. Smart AI Photo Triage & System Autofill / Quick Copy Bridge (NEW in v1.3!)
        item {
            Card(
                shape = BentoCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("AI คัดแยกรูป & กรอกอัตโนมัติ (System)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (geminiApiKey.isNotBlank()) "โหมด AI: Gemini Vision AI + On-Device ออฟไลน์" else "โหมด AI: On-Device AI ออฟไลน์ 100% (ฟรี)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (geminiApiKey.isNotBlank()) UrgencyGreen else MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showGeminiKeyDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveChipShape
                    ) {
                        Icon(Icons.Default.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (geminiApiKey.isNotBlank()) "แก้ไข / ล้าง Gemini API Key" else "เพิ่ม Gemini API Key (เสริมอ่านภาษาไทย/ลายมือ)")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = { SystemBridgeHelper.openSystemAutofillSettings(context) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveChipShape
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ตั้งค่า Autofill")
                        }
                        OutlinedButton(
                            onClick = onOpenQuickCopy,
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveChipShape
                        ) {
                            Icon(Icons.Default.ContentPasteGo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("คัดลอกด่วน")
                        }
                    }
                    Text(
                        text = "💡 เคล็ดลับ Samsung: ลากแถบตั้งค่าด่วนด้านบนลงมา → กดแก้ไขปุ่ม → เพิ่ม 'AssetVault คัดลอกด่วน' ใช้กรอกบัตร/ทะเบียนคู่กับ Samsung Pass ได้ไม่ชนกัน!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 3. App Appearance & Display Settings
        item {
            Card(
                shape = OneUiCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("การแสดงผลและรูปแบบวันที่", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Text("ธีมหน้าจอ (One UI)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.labelTh) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("แสดงวันที่แบบ พ.ศ. (เช่น 26/12/2569)", fontWeight = FontWeight.Medium)
                            Text("ปิดหากต้องการแสดงเป็นปี ค.ศ. (2026)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = useBuddhistEra, onCheckedChange = onSetUseBuddhistEra)
                    }
                }
            }
        }

        // 4. Notifications Settings
        item {
            Card(
                shape = OneUiCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("การแจ้งเตือน", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("เปิดการแจ้งเตือนอัตโนมัติ", fontWeight = FontWeight.Medium)
                            Text("เตือนรอบเช็กระยะรถ ล้างแอร์ พ.ร.บ. และบัตรหมดอายุ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = notificationsEnabled, onCheckedChange = onSetNotificationsEnabled)
                    }

                    Text("เตือนล่วงหน้าเริ่มต้น", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(14, 30, 60, 90).forEach { d ->
                            FilterChip(
                                selected = defaultAlertDays == d,
                                onClick = { onSetDefaultAlertDays(d) },
                                label = { Text("$d วัน") }
                            )
                        }
                    }

                    OutlinedButton(onClick = onTestNotification, modifier = Modifier.fillMaxWidth(), shape = ExpressiveChipShape) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ทดสอบการแจ้งเตือน & รีเฟรช Widget หน้าโฮม")
                    }
                }
            }
        }

        // 5. Security & Privacy Settings
        item {
            Card(
                shape = OneUiCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("ความปลอดภัยและความเป็นส่วนตัว", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("ล็อกแอปด้วยลายนิ้วมือ / รหัสเครื่อง", fontWeight = FontWeight.Medium)
                            Text("ถามยืนยันตัวตนทุกครั้งที่เปิด AssetVault", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = biometricAppLock, onCheckedChange = onToggleBiometricAppLock)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("ป้องกันแคปหน้าจอในหน้าบัตร (FLAG_SECURE)", fontWeight = FontWeight.Medium)
                            Text("กันแอปอื่นอัดหน้าจอหรือแคปข้อมูลบัตรสำคัญ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = secureCardScreen, onCheckedChange = onToggleSecureCardScreen)
                    }
                }
            }
        }

        // 6. Local Backup & Storage Info
        item {
            Card(
                shape = OneUiCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ข้อมูลและการสำรองโลคอล", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val mbStr = String.format(Locale.US, "%.2f MB", localVaultSizeBytes / (1024.0 * 1024.0))
                    Text(
                        text = "ข้อมูลในเครื่อง: $localRecordCount รายการ • ไฟล์เอกสาร/รูปใน Vault: $mbStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(onClick = onExportZip, modifier = Modifier.weight(1f), shape = ExpressiveChipShape) {
                            Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("สำรอง .ZIP")
                        }
                        OutlinedButton(onClick = onImportZip, modifier = Modifier.weight(1f), shape = ExpressiveChipShape) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("กู้คืน .ZIP")
                        }
                    }
                    Text(
                        text = "💡 เคล็ดลับ One UI: แตะค้างหน้าจอโฮม → วิดเจ็ต → 'AssetVault' เพื่อเพิ่มการ์ดแจ้งเตือนหน้าแรก",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 7. Collapsible Advanced Section
        item {
            Card(
                shape = OneUiCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvanced = !showAdvanced },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("ตั้งค่าขั้นสูง & เกี่ยวกับแอป", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("AssetVault v${BuildConfig.VERSION_NAME} • Cloudflare Endpoint", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null
                        )
                    }
                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Text("Endpoint: $apiUrl", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(
                                onClick = { showEndpointDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = ExpressiveChipShape
                            ) {
                                Icon(Icons.Default.SettingsEthernet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("แก้ไข Cloudflare API URL / Token")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPassphraseDialog) {
        var pass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            title = { Text("ปลดล็อก / ตั้งรหัสผ่านหลัก E2EE") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "รหัสผ่านนี้ใช้สร้างกุญแจ AES-256-GCM บนมือถือคุณเท่านั้น (ไม่เคยส่งรหัสผ่านขึ้นเซิร์ฟเวอร์)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("รหัสผ่านหลัก (อย่างน้อย 6 ตัวอักษร)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pass.length >= 6,
                    onClick = {
                        onUnlockAndSync(pass)
                        showPassphraseDialog = false
                    }
                ) { Text("ยืนยันและซิงค์") }
            },
            dismissButton = { TextButton(onClick = { showPassphraseDialog = false }) { Text("ยกเลิก") } }
        )
    }

    if (showGitHubConfigDialog) {
        var repoEdit by remember { mutableStateOf(githubRepo) }
        var tokenEdit by remember { mutableStateOf(githubToken) }
        AlertDialog(
            onDismissRequest = { showGitHubConfigDialog = false },
            title = { Text("ตั้งค่า GitHub Updater (Private Repo)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "เนื่องจาก Repo เป็นแบบ Private หากต้องการให้แอปเช็กและโหลด APK ตรงจาก GitHub ให้สร้าง Fine-grained Token (สิทธิ์เฉพาะ Contents: Read-only บน Repo นี้) แล้ววางด้านล่าง (เก็บเฉพาะในเครื่อง)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = repoEdit,
                        onValueChange = { repoEdit = it },
                        label = { Text("GitHub Repo (owner/repo)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = tokenEdit,
                        onValueChange = { tokenEdit = it },
                        label = { Text("GitHub Read-Only Token (github_pat_...)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveGitHubConfig(repoEdit, tokenEdit)
                    showGitHubConfigDialog = false
                }) { Text("บันทึก & ตรวจสอบ") }
            },
            dismissButton = { TextButton(onClick = { showGitHubConfigDialog = false }) { Text("ยกเลิก") } }
        )
    }

    if (showGeminiKeyDialog) {
        var keyEdit by remember { mutableStateOf(geminiApiKey) }
        AlertDialog(
            onDismissRequest = { showGeminiKeyDialog = false },
            title = { Text("Gemini Vision AI (เสริมความแม่นยำ)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "ปกติแอปใช้ On-Device AI ออฟไลน์ฟรีอยู่แล้ว หากใส่ Gemini API Key (ฟรีจาก aistudio.google.com) จะช่วยให้ AI อ่านใบเสร็จภาษาไทย บิลเขียนมือ และสลิปธนาคารได้แม่นยำยิ่งขึ้น (เก็บคีย์ไว้เฉพาะในเครื่องคุณ)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = keyEdit,
                        onValueChange = { keyEdit = it },
                        label = { Text("Gemini API Key (เว้นว่างเพื่อใช้ออฟไลน์)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSetGeminiApiKey(keyEdit)
                    showGeminiKeyDialog = false
                }) { Text("บันทึก") }
            },
            dismissButton = { TextButton(onClick = { showGeminiKeyDialog = false }) { Text("ยกเลิก") } }
        )
    }

    if (showEndpointDialog) {
        var urlEdit by remember { mutableStateOf(apiUrl) }
        var tokenEdit by remember { mutableStateOf(apiToken) }
        AlertDialog(
            onDismissRequest = { showEndpointDialog = false },
            title = { Text("แก้ไข Cloudflare Workers API") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = urlEdit, onValueChange = { urlEdit = it }, label = { Text("Worker URL") }, singleLine = true)
                    OutlinedTextField(
                        value = tokenEdit,
                        onValueChange = { tokenEdit = it },
                        label = { Text("Bearer Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveEndpoint(urlEdit, tokenEdit)
                    showEndpointDialog = false
                }) { Text("บันทึก") }
            },
            dismissButton = { TextButton(onClick = { showEndpointDialog = false }) { Text("ยกเลิก") } }
        )
    }
}
