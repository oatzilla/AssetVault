package com.assetvault.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.assetvault.app.data.model.*
import com.assetvault.app.qr.AssetQrHelper
import com.assetvault.app.system.SystemBridgeHelper
import com.assetvault.app.ui.theme.*
import java.util.Locale
import java.util.UUID

@Composable
fun AssetsScreen(
    snapshot: VaultSnapshot,
    selectedAssetId: String?,
    autoOpenFuelLog: Boolean,
    onConsumeAutoOpenFuelLog: () -> Unit,
    onSelectAsset: (String?) -> Unit,
    onLaunchQrScanner: () -> Unit,
    onSaveAsset: (Asset) -> Unit,
    onDeleteAsset: (String) -> Unit,
    onSaveSpec: (AssetSpec) -> Unit,
    onDeleteSpec: (String) -> Unit,
    onAddTemplateSpecs: (String, AssetType) -> Unit,
    onSaveReminder: (ReminderRule) -> Unit,
    onCompleteReminder: (ReminderRule, Double, Int?, String) -> Unit,
    onDeleteReminder: (String) -> Unit,
    onSaveLog: (ServiceLog) -> Unit,
    onDeleteLog: (String) -> Unit,
    onPickImageForAsset: (String) -> Unit,
    onPickPdfForAsset: (String) -> Unit,
    onScanReceiptForLog: ((OcrReceiptSuggestion) -> Unit) -> Unit,
    onOpenAttachment: (AttachmentItem) -> Unit,
    onDeleteAttachment: (String) -> Unit,
    onExportPdf: (String) -> Unit,
    onExportQrStickerPdf: (String) -> Unit
) {
    val activeAsset = snapshot.assets.find { it.id == selectedAssetId }
    if (activeAsset != null) {
        AssetDetailScreen(
            asset = activeAsset,
            snapshot = snapshot,
            autoOpenFuelLog = autoOpenFuelLog,
            onConsumeAutoOpenFuelLog = onConsumeAutoOpenFuelLog,
            onBack = { onSelectAsset(null) },
            onSaveAsset = onSaveAsset,
            onDeleteAsset = {
                onDeleteAsset(activeAsset.id)
                onSelectAsset(null)
            },
            onSaveSpec = onSaveSpec,
            onDeleteSpec = onDeleteSpec,
            onAddTemplateSpecs = { onAddTemplateSpecs(activeAsset.id, activeAsset.type) },
            onSaveReminder = onSaveReminder,
            onCompleteReminder = onCompleteReminder,
            onDeleteReminder = onDeleteReminder,
            onSaveLog = onSaveLog,
            onDeleteLog = onDeleteLog,
            onPickImage = { onPickImageForAsset(activeAsset.id) },
            onPickPdf = { onPickPdfForAsset(activeAsset.id) },
            onScanReceiptForLog = onScanReceiptForLog,
            onOpenAttachment = onOpenAttachment,
            onDeleteAttachment = onDeleteAttachment,
            onExportPdf = { onExportPdf(activeAsset.id) },
            onExportQrStickerPdf = { onExportQrStickerPdf(activeAsset.id) },
            onOpenChildAsset = { onSelectAsset(it) }
        )
        return
    }

    var filterType by remember { mutableStateOf<AssetType?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(snapshot.assets, filterType) {
        snapshot.assets.filter { filterType == null || it.type == filterType }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "บ้าน รถ และอุปกรณ์",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "แตะรายการเพื่อดูสเปก กราฟน้ำมัน/EV และป้าย QR",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = onLaunchQrScanner,
                        shape = OneUiPillShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("สแกน QR", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = filterType == null,
                        onClick = { filterType = null },
                        label = { Text("ทั้งหมด (${snapshot.assets.size})") }
                    )
                    AssetType.entries.forEach { t ->
                        val cnt = snapshot.assets.count { it.type == t }
                        FilterChip(
                            selected = filterType == t,
                            onClick = { filterType = if (filterType == t) null else t },
                            label = { Text("${t.labelTh} ($cnt)") }
                        )
                    }
                }
            }

            items(filtered, key = { it.id }) { asset ->
                val remCount = snapshot.reminders.count { it.assetId == asset.id && it.isActive }
                val logCount = snapshot.logs.count { it.assetId == asset.id }
                val childCount = snapshot.assets.count { it.parentAssetId == asset.id }
                val parentName = asset.parentAssetId?.let { pid -> snapshot.assets.find { it.id == pid }?.name }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectAsset(asset.id) },
                    shape = OneUiCardShape,
                    border = bentoBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (asset.type) {
                                    AssetType.HOME -> Icons.Default.Home
                                    AssetType.CAR -> Icons.Default.DirectionsCar
                                    AssetType.APPLIANCE -> Icons.Default.Kitchen
                                    AssetType.POLICY -> Icons.Default.Description
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(asset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (asset.subtitle.isNotBlank()) {
                                Text(
                                    asset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val meta = buildList {
                                if (parentName != null) add("อยู่ใน: $parentName")
                                if (asset.type == AssetType.CAR && asset.currentOdometer > 0) add(FormatUtils.formatKm(asset.currentOdometer))
                                if (childCount > 0) add("$childCount อุปกรณ์")
                                add("$remCount แจ้งเตือน")
                                add("$logCount ประวัติ")
                            }.joinToString(" • ")
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 96.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape
        ) {
            Icon(Icons.Default.Add, contentDescription = "เพิ่มทรัพย์สิน")
        }
    }

    if (showAddDialog) {
        AssetEditDialog(
            initial = null,
            homes = snapshot.assets.filter { it.type == AssetType.HOME },
            onDismiss = { showAddDialog = false },
            onSave = {
                onSaveAsset(it)
                showAddDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssetDetailScreen(
    asset: Asset,
    snapshot: VaultSnapshot,
    autoOpenFuelLog: Boolean,
    onConsumeAutoOpenFuelLog: () -> Unit,
    onBack: () -> Unit,
    onSaveAsset: (Asset) -> Unit,
    onDeleteAsset: () -> Unit,
    onSaveSpec: (AssetSpec) -> Unit,
    onDeleteSpec: (String) -> Unit,
    onAddTemplateSpecs: () -> Unit,
    onSaveReminder: (ReminderRule) -> Unit,
    onCompleteReminder: (ReminderRule, Double, Int?, String) -> Unit,
    onDeleteReminder: (String) -> Unit,
    onSaveLog: (ServiceLog) -> Unit,
    onDeleteLog: (String) -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onScanReceiptForLog: ((OcrReceiptSuggestion) -> Unit) -> Unit,
    onOpenAttachment: (AttachmentItem) -> Unit,
    onDeleteAttachment: (String) -> Unit,
    onExportPdf: () -> Unit,
    onExportQrStickerPdf: () -> Unit,
    onOpenChildAsset: (String) -> Unit
) {
    val context = LocalContext.current
    val specs = remember(snapshot.specs, asset.id) { snapshot.specs.filter { it.assetId == asset.id } }
    val reminders = remember(snapshot.reminders, asset.id) { snapshot.reminders.filter { it.assetId == asset.id } }
    val logs = remember(snapshot.logs, asset.id) { snapshot.logs.filter { it.assetId == asset.id } }
    val attachments = remember(snapshot.attachments, asset.id) { snapshot.attachments.filter { it.assetId == asset.id } }
    val childAssets = remember(snapshot.assets, asset.id) { snapshot.assets.filter { it.parentAssetId == asset.id } }

    var showEditAsset by remember { mutableStateOf(false) }
    var showQrStickerDialog by remember { mutableStateOf(false) }
    var editingSpec by remember { mutableStateOf<AssetSpec?>(null) }
    var showAddSpec by remember { mutableStateOf(false) }
    var showAddReminder by remember { mutableStateOf(false) }
    var completingRule by remember { mutableStateOf<ReminderRule?>(null) }
    var showAddLog by remember { mutableStateOf(false) }
    var initialLogCategory by remember { mutableStateOf(ServiceCategory.MAINTENANCE) }
    var prefillLogOcr by remember { mutableStateOf<OcrReceiptSuggestion?>(null) }

    LaunchedEffect(autoOpenFuelLog) {
        if (autoOpenFuelLog) {
            initialLogCategory = ServiceCategory.FUEL
            prefillLogOcr = null
            showAddLog = true
            onConsumeAutoOpenFuelLog()
        }
    }

    val kmPerMonth = remember(logs, asset.currentOdometer) {
        if (asset.type == AssetType.CAR) FormatUtils.predictMileageRateKmPerMonth(logs, asset.currentOdometer) else null
    }
    val fuelAnalytics = remember(logs) {
        if (asset.type == AssetType.CAR) FormatUtils.computeFuelAnalytics(logs) else null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(asset.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ")
                    }
                },
                actions = {
                    IconButton(onClick = { showQrStickerDialog = true }) {
                        Icon(Icons.Default.QrCode2, contentDescription = "ป้าย QR แปะของ")
                    }
                    IconButton(onClick = onExportPdf) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "ส่งออก PDF")
                    }
                    IconButton(onClick = { showEditAsset = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "แก้ไข")
                    }
                    IconButton(onClick = onDeleteAsset) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "ลบ")
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Overview Card (Odometer + Warranty + Cost + QR Quick Action)
            item {
                Card(
                    shape = BentoCardShape,
                    border = bentoBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = OneUiPillShape) {
                                Text(
                                    asset.type.labelTh,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            TextButton(onClick = { showQrStickerDialog = true }) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("สร้างป้าย QR แปะของ")
                            }
                        }
                        if (asset.subtitle.isNotBlank()) Text(asset.subtitle, style = MaterialTheme.typography.bodyMedium)
                        if (asset.type == AssetType.CAR) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("เลขไมล์: ${FormatUtils.formatKm(asset.currentOdometer)}", fontWeight = FontWeight.Bold)
                                if (kmPerMonth != null) {
                                    Text("เฉลี่ย ~${kmPerMonth.toInt()} กม./เดือน", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (asset.warrantyEndDate != null) {
                            val dLeft = FormatUtils.daysUntil(asset.warrantyEndDate)
                            Text(
                                "รับประกันถึง ${FormatUtils.formatDateThaiBe(asset.warrantyEndDate)}" +
                                    if (dLeft != null) " (เหลือ $dLeft วัน)" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (dLeft != null && dLeft <= 30) UrgencyOrange else UrgencyGreen
                            )
                        }
                        val totalCost = logs.sumOf { it.costAmount }
                        Text(
                            "ค่าใช้จ่ายสะสม: ${FormatUtils.formatThb(totalCost)} (${logs.size} รายการ)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Fuel & EV (kWh) Consumption Analytics Bento Card (NEW in v1.2 for CAR!)
            if (asset.type == AssetType.CAR) {
                item {
                    FuelEvAnalyticsCard(
                        analytics = fuelAnalytics,
                        onAddFuelLog = {
                            initialLogCategory = ServiceCategory.FUEL
                            prefillLogOcr = null
                            showAddLog = true
                        }
                    )
                }
            }

            // Child Appliances (if Home)
            if (childAssets.isNotEmpty()) {
                item {
                    SectionCard(title = "อุปกรณ์ภายในบ้าน (${childAssets.size})") {
                        childAssets.forEach { child ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenChildAsset(child.id) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Kitchen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(child.name, fontWeight = FontWeight.SemiBold)
                                    if (child.subtitle.isNotBlank()) Text(child.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null)
                            }
                        }
                    }
                }
            }

            // Specs Key-Value Vault
            item {
                SectionCard(
                    title = "สเปกและข้อมูลจำเพาะ (${specs.size})",
                    actions = {
                        if (specs.isNotEmpty()) {
                            IconButton(onClick = { SystemBridgeHelper.shareAssetSpecs(context, asset, specs) }) {
                                Icon(Icons.Default.Share, contentDescription = "แชร์สเปกให้ช่าง", modifier = Modifier.size(18.dp))
                            }
                        }
                        TextButton(onClick = onAddTemplateSpecs) { Text("+ แม่แบบ") }
                        TextButton(onClick = { showAddSpec = true }) { Text("+ เพิ่ม") }
                    }
                ) {
                    if (specs.isEmpty()) {
                        Text("กด '+ แม่แบบ' เพื่อเติมฟิลด์สำเร็จรูป (เช่น รหัสสีบ้าน/มิเตอร์ไฟ หรือ ขนาดยาง/VIN รถ)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        specs.forEach { spec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingSpec = spec }
                                    .padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(spec.specKey, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(spec.specValue, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { onDeleteSpec(spec.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "ลบสเปก", modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            // Maintenance & Statutory Reminders
            item {
                SectionCard(
                    title = "รอบบำรุงรักษา & แจ้งเตือน (${reminders.size})",
                    actions = {
                        TextButton(onClick = { showAddReminder = true }) { Text("+ ตั้งเตือน") }
                    }
                ) {
                    if (reminders.isEmpty()) {
                        Text("ยังไม่มีรอบแจ้งเตือน", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        reminders.forEach { rule ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rule.title, fontWeight = FontWeight.SemiBold)
                                    val desc = buildList {
                                        if (rule.nextDueDate != null) add("ครบกำหนด ${FormatUtils.formatDateThaiBe(rule.nextDueDate)}")
                                        if (rule.nextDueOdometer != null) add("ที่ ${FormatUtils.formatKm(rule.nextDueOdometer)}")
                                        if (rule.intervalMonths > 0) add("ทุก ${rule.intervalMonths} เดือน")
                                        if (rule.intervalKm > 0) add("ทุก ${FormatUtils.formatKm(rule.intervalKm)}")
                                    }.joinToString(" • ")
                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                FilledTonalButton(
                                    onClick = { completingRule = rule },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("เสร็จแล้ว", style = MaterialTheme.typography.labelMedium)
                                }
                                IconButton(onClick = {
                                    SystemBridgeHelper.addEventToCalendar(
                                        context = context,
                                        title = "${rule.title} (${asset.name})",
                                        dueMillis = rule.nextDueDate,
                                        description = "รอบบำรุงรักษาจาก AssetVault: ${asset.name} — ${rule.title}"
                                    )
                                }) {
                                    Icon(Icons.Default.Event, contentDescription = "ส่งเข้าปฏิทิน", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteReminder(rule.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "ลบ", modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            // Service History & Fuel/EV Logs
            item {
                SectionCard(
                    title = "ประวัติซ่อมบำรุง & เชื้อเพลิง (${logs.size})",
                    actions = {
                        TextButton(onClick = {
                            onScanReceiptForLog { sug ->
                                initialLogCategory = ServiceCategory.MAINTENANCE
                                prefillLogOcr = sug
                                showAddLog = true
                            }
                        }) { Text("สแกนใบเสร็จ") }
                        TextButton(onClick = {
                            initialLogCategory = ServiceCategory.MAINTENANCE
                            prefillLogOcr = null
                            showAddLog = true
                        }) { Text("+ บันทึก") }
                    }
                ) {
                    if (logs.isEmpty()) {
                        Text("ยังไม่มีประวัติการซ่อม/เติมน้ำมันหรือชาร์จ EV", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        logs.take(15).forEach { log ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.title, fontWeight = FontWeight.SemiBold)
                                    val sub = buildList {
                                        add(FormatUtils.formatDateThaiBe(log.performedDate))
                                        add(log.category.labelTh)
                                        log.odometerAtService?.let { add(FormatUtils.formatKm(it)) }
                                        if (log.category == ServiceCategory.FUEL && (log.fuelLiters ?: 0.0) > 0.0) {
                                            add(String.format(Locale.US, "%.1f %s", log.fuelLiters, log.energyUnit.unitShort))
                                        }
                                    }.joinToString(" • ")
                                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (log.notes.isNotBlank()) {
                                        Text(log.notes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(FormatUtils.formatThb(log.costAmount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                IconButton(onClick = { onDeleteLog(log.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "ลบ", modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            // Private Document & Receipt Vault
            item {
                SectionCard(
                    title = "คลังเอกสาร & ใบเสร็จ (${attachments.size})",
                    actions = {
                        TextButton(onClick = onPickImage) { Text("+ รูป") }
                        TextButton(onClick = onPickPdf) { Text("+ PDF") }
                    }
                ) {
                    if (attachments.isEmpty()) {
                        Text("แนบรูปใบเสร็จ กรมธรรม์ หรือ PDF แบบแปลนบ้าน (เก็บแยกใน Vault ไม่รกแกลเลอรี)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        attachments.forEach { att ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenAttachment(att) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (att.mimeType.contains("pdf")) Icons.Default.PictureAsPdf else Icons.Default.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(att.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${att.sizeBytes / 1024} KB • ${if (att.ocrText.isNotBlank()) "ค้นหา OCR ได้" else att.mimeType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteAttachment(att.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "ลบไฟล์", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrStickerDialog) {
        AssetQrStickerDialog(
            asset = asset,
            onDismiss = { showQrStickerDialog = false },
            onExportStickerPdf = {
                showQrStickerDialog = false
                onExportQrStickerPdf()
            }
        )
    }

    if (showEditAsset) {
        AssetEditDialog(
            initial = asset,
            homes = snapshot.assets.filter { it.type == AssetType.HOME && it.id != asset.id },
            onDismiss = { showEditAsset = false },
            onSave = {
                onSaveAsset(it)
                showEditAsset = false
            }
        )
    }

    if (showAddSpec || editingSpec != null) {
        SpecEditDialog(
            assetId = asset.id,
            initial = editingSpec,
            onDismiss = { showAddSpec = false; editingSpec = null },
            onSave = {
                onSaveSpec(it)
                showAddSpec = false
                editingSpec = null
            }
        )
    }

    if (showAddReminder) {
        ReminderEditDialog(
            asset = asset,
            onDismiss = { showAddReminder = false },
            onSave = {
                onSaveReminder(it)
                showAddReminder = false
            }
        )
    }

    completingRule?.let { rule ->
        CompleteReminderDialog(
            rule = rule,
            defaultOdo = asset.currentOdometer,
            isCar = asset.type == AssetType.CAR,
            onDismiss = { completingRule = null },
            onConfirm = { cost, odo, notes ->
                onCompleteReminder(rule, cost, odo, notes)
                completingRule = null
            }
        )
    }

    if (showAddLog) {
        ServiceLogDialog(
            asset = asset,
            initialCategory = initialLogCategory,
            prefill = prefillLogOcr,
            onDismiss = { showAddLog = false; prefillLogOcr = null },
            onSave = {
                onSaveLog(it)
                showAddLog = false
                prefillLogOcr = null
            }
        )
    }
}

@Composable
private fun FuelEvAnalyticsCard(
    analytics: FuelAnalyticsSummary?,
    onAddFuelLog: () -> Unit
) {
    val isEv = analytics?.dominantUnit == EnergyUnit.KWH
    val accent = if (isEv) EvTeal else FuelAmber
    val accentBg = if (isEv) EvTealBg else FuelAmberBg

    Card(
        shape = BentoCardShape,
        border = bentoBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.size(34.dp).background(accentBg, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isEv) Icons.Default.EvStation else Icons.Default.LocalGasStation,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isEv) "สถิติชาร์จ EV (kWh)" else "สถิติน้ำมัน / ชาร์จ EV",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (analytics != null) "${analytics.sessionCount} ครั้ง • รวม ${FormatUtils.formatThb(analytics.totalCost)}" else "บันทึกเติมน้ำมัน/ชาร์จไฟเพื่อดูกราฟอัตราสิ้นเปลือง",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onAddFuelLog,
                    shape = OneUiPillShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("+ เติม/ชาร์จ", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (analytics != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FuelKpiChip(
                        modifier = Modifier.weight(1f),
                        label = "อัตราเฉลี่ย",
                        value = analytics.avgEfficiency?.let {
                            String.format(Locale.US, "%.1f %s", it, analytics.dominantUnit.efficiencyUnit)
                        } ?: "รอ 2 รอบเต็ม",
                        accent = accent
                    )
                    FuelKpiChip(
                        modifier = Modifier.weight(1f),
                        label = "ต้นทุนต่อระยะ",
                        value = analytics.avgCostPerKm?.let {
                            String.format(Locale.US, "฿%.2f/กม.", it)
                        } ?: "-",
                        accent = MaterialTheme.colorScheme.primary
                    )
                    FuelKpiChip(
                        modifier = Modifier.weight(1f),
                        label = "ราคาเฉลี่ย",
                        value = analytics.avgPricePerUnit?.let {
                            String.format(Locale.US, "฿%.1f/%s", it, analytics.dominantUnit.unitShort)
                        } ?: "-",
                        accent = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Custom Compose Canvas Bar Chart of recent efficiency sessions
                val chartPoints = analytics.points.takeLast(7)
                if (chartPoints.isNotEmpty()) {
                    val maxEff = (chartPoints.maxOf { it.efficiencyKmPerUnit } * 1.15).coerceAtLeast(1.0)
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "กราฟอัตราสิ้นเปลืองล่าสุด (${analytics.dominantUnit.efficiencyUnit})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                        ) {
                            val n = chartPoints.size
                            val gap = 10.dp.toPx()
                            val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(12f)
                            chartPoints.forEachIndexed { idx, pt ->
                                val x = idx * (barW + gap)
                                // Background track pill
                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(x, 0f),
                                    size = Size(barW, size.height),
                                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                                )
                                val h = ((pt.efficiencyKmPerUnit / maxEff).toFloat() * size.height).coerceIn(10f, size.height)
                                drawRoundRect(
                                    color = accent,
                                    topLeft = Offset(x, size.height - h),
                                    size = Size(barW, h),
                                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            chartPoints.forEach { pt ->
                                Text(
                                    text = String.format(Locale.US, "%.1f", pt.efficiencyKmPerUnit),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FuelKpiChip(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accent: Color
) {
    Surface(
        modifier = modifier,
        shape = ExpressiveChipShape,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AssetQrStickerDialog(
    asset: Asset,
    onDismiss: () -> Unit,
    onExportStickerPdf: () -> Unit
) {
    val qrBitmap = remember(asset.id) {
        AssetQrHelper.generateQrBitmap(AssetQrHelper.encodeAssetUri(asset.id), 512)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ป้าย QR Code ติดอุปกรณ์") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Asset QR Code",
                        modifier = Modifier.size(210.dp).padding(12.dp)
                    )
                }
                Text(asset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "พิมพ์สติ๊กเกอร์แปะไว้ข้างแอร์ ปั๊มน้ำ ตู้ไฟ หรือสมุดรถ เมื่อสแกนด้วยปุ่ม 'สแกน QR' ในแอปจะเด้งเข้าหน้าสเปกและประวัติซ่อมนี้ทันที",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onExportStickerPdf) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("พิมพ์ / แชร์สติ๊กเกอร์ PDF")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ปิด") } }
    )
}

@Composable
fun SectionCard(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = OneUiCardShape,
        border = bentoBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(content = actions)
            }
            content()
        }
    }
}

@Composable
private fun AssetEditDialog(
    initial: Asset?,
    homes: List<Asset>,
    onDismiss: () -> Unit,
    onSave: (Asset) -> Unit
) {
    var type by remember { mutableStateOf(initial?.type ?: AssetType.CAR) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var odometer by remember { mutableStateOf(if ((initial?.currentOdometer ?: 0) > 0) initial!!.currentOdometer.toString() else "") }
    var warrantyStr by remember { mutableStateOf(initial?.warrantyEndDate?.let { FormatUtils.formatDate(it) } ?: "") }
    var parentId by remember { mutableStateOf(initial?.parentAssetId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "เพิ่มทรัพย์สินใหม่" else "แก้ไขข้อมูล") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssetType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.labelTh) })
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("ชื่อ (เช่น บ้านแฝด / รถ Civic / แอร์ห้องนอน)") }, singleLine = true)
                OutlinedTextField(value = subtitle, onValueChange = { subtitle = it }, label = { Text("ทะเบียนรถ / โซนห้อง / รายละเอียด") }, singleLine = true)
                if (type == AssetType.CAR) {
                    OutlinedTextField(
                        value = odometer,
                        onValueChange = { odometer = it.filter { ch -> ch.isDigit() } },
                        label = { Text("เลขไมล์ปัจจุบัน (กม.)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
                if (type == AssetType.APPLIANCE && homes.isNotEmpty()) {
                    Text("ผูกกับบ้าน:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = parentId == null, onClick = { parentId = null }, label = { Text("ไม่ผูก") })
                        homes.forEach { h ->
                            FilterChip(selected = parentId == h.id, onClick = { parentId = h.id }, label = { Text(h.name) })
                        }
                    }
                }
                OutlinedTextField(
                    value = warrantyStr,
                    onValueChange = { warrantyStr = it },
                    label = { Text("วันหมดรับประกัน (dd/MM/yyyy พ.ศ./ค.ศ.)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val base = initial ?: Asset(id = UUID.randomUUID().toString(), type = type, name = name.trim())
                    onSave(
                        base.copy(
                            type = type,
                            parentAssetId = if (type == AssetType.APPLIANCE) parentId else null,
                            name = name.trim(),
                            subtitle = subtitle.trim(),
                            currentOdometer = odometer.toIntOrNull() ?: 0,
                            warrantyEndDate = FormatUtils.parseDateInput(warrantyStr)
                        )
                    )
                }
            ) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

@Composable
private fun SpecEditDialog(
    assetId: String,
    initial: AssetSpec?,
    onDismiss: () -> Unit,
    onSave: (AssetSpec) -> Unit
) {
    var key by remember { mutableStateOf(initial?.specKey ?: "") }
    var value by remember { mutableStateOf(initial?.specValue ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "ทั่วไป") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "เพิ่มสเปก / ข้อมูลจำเพาะ" else "แก้ไขสเปก") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("หัวข้อ (เช่น รหัสสีทาบ้าน / ขนาดยาง)") }, singleLine = true)
                OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("ค่าข้อมูล") })
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("หมวดหมู่") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                enabled = key.isNotBlank(),
                onClick = {
                    val base = initial ?: AssetSpec(UUID.randomUUID().toString(), assetId, key.trim(), value.trim(), category.trim())
                    onSave(base.copy(specKey = key.trim(), specValue = value.trim(), category = category.trim().ifBlank { "ทั่วไป" }))
                }
            ) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

@Composable
private fun ReminderEditDialog(
    asset: Asset,
    onDismiss: () -> Unit,
    onSave: (ReminderRule) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var dueDateStr by remember { mutableStateOf(FormatUtils.formatDate(FormatUtils.addMonths(System.currentTimeMillis(), 6))) }
    var intervalMonths by remember { mutableStateOf("6") }
    var intervalKm by remember { mutableStateOf(if (asset.type == AssetType.CAR) "10000" else "") }
    var nextOdo by remember {
        mutableStateOf(
            if (asset.type == AssetType.CAR && asset.currentOdometer > 0) (asset.currentOdometer + 10000).toString() else ""
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ตั้งรอบบำรุงรักษา / แจ้งเตือน") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("รายการ (เช่น ล้างแอร์ / ต่อ พ.ร.บ. / น้ำมันเครื่อง)") }, singleLine = true)
                OutlinedTextField(value = dueDateStr, onValueChange = { dueDateStr = it }, label = { Text("วันครบกำหนด (dd/MM/yyyy)") }, singleLine = true)
                OutlinedTextField(
                    value = intervalMonths,
                    onValueChange = { intervalMonths = it.filter { c -> c.isDigit() } },
                    label = { Text("ทำซ้ำทุกกี่เดือน (ใส่ 0 หากครั้งเดียว)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                if (asset.type == AssetType.CAR) {
                    OutlinedTextField(
                        value = nextOdo,
                        onValueChange = { nextOdo = it.filter { c -> c.isDigit() } },
                        label = { Text("หรือครบระยะที่เลขไมล์ (กม.)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = intervalKm,
                        onValueChange = { intervalKm = it.filter { c -> c.isDigit() } },
                        label = { Text("รอบระยะทางทุกกี่ กม.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val d = FormatUtils.parseDateInput(dueDateStr)
                    val o = nextOdo.toIntOrNull()
                    val trigger = when {
                        d != null && o != null -> TriggerType.BOTH
                        o != null -> TriggerType.MILEAGE_ONLY
                        else -> TriggerType.DATE_ONLY
                    }
                    onSave(
                        ReminderRule(
                            id = UUID.randomUUID().toString(),
                            assetId = asset.id,
                            title = title.trim(),
                            triggerType = trigger,
                            intervalMonths = intervalMonths.toIntOrNull() ?: 0,
                            intervalKm = intervalKm.toIntOrNull() ?: 0,
                            nextDueDate = d,
                            nextDueOdometer = o
                        )
                    )
                }
            ) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

@Composable
private fun CompleteReminderDialog(
    rule: ReminderRule,
    defaultOdo: Int,
    isCar: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double, Int?, String) -> Unit
) {
    var cost by remember { mutableStateOf("") }
    var odo by remember { mutableStateOf(if (defaultOdo > 0) defaultOdo.toString() else "") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ทำรายการเสร็จแล้ว: ${rule.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("ระบบจะบันทึกประวัติพร้อมเลื่อนวัน/เลขไมล์รอบถัดไปให้อัตโนมัติ", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = cost,
                    onValueChange = { cost = it },
                    label = { Text("ค่าใช้จ่าย (บาท)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                if (isCar) {
                    OutlinedTextField(
                        value = odo,
                        onValueChange = { odo = it.filter { c -> c.isDigit() } },
                        label = { Text("เลขไมล์ ณ วันทำรายการ (กม.)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("หมายเหตุ / ชื่อศูนย์ / อู่") })
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(cost.toDoubleOrNull() ?: 0.0, odo.toIntOrNull(), notes.trim()) }) {
                Text("ยืนยันเสร็จสิ้น")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

@Composable
private fun ServiceLogDialog(
    asset: Asset,
    initialCategory: ServiceCategory,
    prefill: OcrReceiptSuggestion?,
    onDismiss: () -> Unit,
    onSave: (ServiceLog) -> Unit
) {
    var category by remember { mutableStateOf(initialCategory) }
    var energyUnit by remember { mutableStateOf(EnergyUnit.LITER) }
    var title by remember {
        mutableStateOf(
            prefill?.title?.takeIf { it.isNotBlank() }
                ?: if (initialCategory == ServiceCategory.FUEL) "เติมน้ำมัน" else ""
        )
    }
    var cost by remember { mutableStateOf(prefill?.costAmount?.toString() ?: "") }
    var energyAmount by remember { mutableStateOf("") }
    var isFullTank by remember { mutableStateOf(true) }
    var dateStr by remember { mutableStateOf(FormatUtils.formatDate(prefill?.dateMillis ?: System.currentTimeMillis())) }
    var odo by remember { mutableStateOf(if (asset.currentOdometer > 0) asset.currentOdometer.toString() else "") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    prefill != null -> "ตรวจสอบข้อมูลจากใบเสร็จ (OCR)"
                    category == ServiceCategory.FUEL -> "บันทึกเติมน้ำมัน / ชาร์จ EV"
                    else -> "บันทึกประวัติ / ค่าใช้จ่าย"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ServiceCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                if (cat == ServiceCategory.FUEL && title.isBlank()) {
                                    title = if (energyUnit == EnergyUnit.KWH) "ชาร์จ EV" else "เติมน้ำมัน"
                                }
                            },
                            label = { Text(cat.labelTh) }
                        )
                    }
                }

                if (category == ServiceCategory.FUEL) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        EnergyUnit.entries.forEach { u ->
                            FilterChip(
                                selected = energyUnit == u,
                                onClick = {
                                    energyUnit = u
                                    if (title == "เติมน้ำมัน" || title == "ชาร์จ EV" || title.isBlank()) {
                                        title = if (u == EnergyUnit.KWH) "ชาร์จ EV" else "เติมน้ำมัน"
                                    }
                                },
                                label = { Text(u.labelTh) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("รายการ") }, singleLine = true)
                OutlinedTextField(
                    value = cost,
                    onValueChange = { cost = it },
                    label = { Text("ยอดเงิน (บาท)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )

                if (category == ServiceCategory.FUEL) {
                    OutlinedTextField(
                        value = energyAmount,
                        onValueChange = { energyAmount = it },
                        label = { Text("ปริมาณ (${energyUnit.unitShort})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (energyUnit == EnergyUnit.KWH) "ชาร์จเต็ม 100% (ใช้คำนวณ กม./kWh)" else "เติมเต็มถัง (ใช้คำนวณ กม./ลิตร)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Switch(checked = isFullTank, onCheckedChange = { isFullTank = it })
                    }
                }

                OutlinedTextField(value = dateStr, onValueChange = { dateStr = it }, label = { Text("วันที่ (dd/MM/yyyy)") }, singleLine = true)
                if (asset.type == AssetType.CAR) {
                    OutlinedTextField(
                        value = odo,
                        onValueChange = { odo = it.filter { c -> c.isDigit() } },
                        label = { Text("เลขไมล์ (กม.)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("หมายเหตุ (เช่น ปั๊ม ปตท. / ตู้ชาร์จ PEA)") })
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    onSave(
                        ServiceLog(
                            id = UUID.randomUUID().toString(),
                            assetId = asset.id,
                            title = title.trim(),
                            category = category,
                            performedDate = FormatUtils.parseDateInput(dateStr) ?: System.currentTimeMillis(),
                            odometerAtService = odo.toIntOrNull(),
                            fuelLiters = if (category == ServiceCategory.FUEL) energyAmount.toDoubleOrNull() else null,
                            energyUnit = energyUnit,
                            isFullTank = isFullTank,
                            costAmount = cost.toDoubleOrNull() ?: 0.0,
                            notes = notes.trim()
                        )
                    )
                }
            ) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}
