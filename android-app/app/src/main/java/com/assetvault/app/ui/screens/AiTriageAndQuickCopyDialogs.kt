package com.assetvault.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.assetvault.app.ai.AiPhotoCategory
import com.assetvault.app.ai.AiPhotoTriageResult
import com.assetvault.app.data.model.*
import com.assetvault.app.system.SystemBridgeHelper
import com.assetvault.app.ui.theme.*
import java.io.File
import java.util.UUID

/**
 * Interactive AI Photo Triage & Auto-Organization Dialog:
 * Shows what the AI detected from a photographed or shared image/text, lets the user
 * review/edit fields (or switch category in 1 tap), and saves cleanly into the right Vault module.
 */
@Composable
fun AiPhotoTriageDialog(
    result: AiPhotoTriageResult,
    snapshot: VaultSnapshot,
    onDismiss: () -> Unit,
    onSaveCard: (CardItem) -> Unit,
    onSaveLogWithPhoto: (assetId: String, log: ServiceLog, imagePath: String?, rawOcr: String) -> Unit,
    onSaveApplianceWithSpecs: (parentHomeId: String?, name: String, subtitle: String, specs: List<Pair<String, String>>, imagePath: String?, rawOcr: String) -> Unit,
    onSaveTech: (ContactTech) -> Unit,
    onSaveDocument: (assetId: String, imagePath: String, label: String, rawOcr: String) -> Unit
) {
    var category by remember(result) { mutableStateOf(result.category) }

    val homes = remember(snapshot.assets) { snapshot.assets.filter { it.type == AssetType.HOME } }
    val cars = remember(snapshot.assets) { snapshot.assets.filter { it.type == AssetType.CAR } }
    val defaultAssetForCategory = remember(snapshot.assets, category) {
        when (category) {
            AiPhotoCategory.FUEL_EV_RECEIPT -> cars.firstOrNull()?.id ?: snapshot.assets.firstOrNull()?.id
            AiPhotoCategory.APPLIANCE_NAMEPLATE -> homes.firstOrNull()?.id
            else -> snapshot.assets.firstOrNull()?.id
        }
    }
    var selectedAssetId by remember(defaultAssetForCategory) { mutableStateOf(defaultAssetForCategory) }

    // Card fields
    var cardType by remember { mutableStateOf(result.cardSuggestion?.detectedType ?: CardType.ID_CARD) }
    var cardTitle by remember { mutableStateOf(result.cardSuggestion?.title ?: CardType.ID_CARD.labelTh) }
    var cardIssuer by remember { mutableStateOf(result.cardSuggestion?.issuer ?: "") }
    var cardHolder by remember { mutableStateOf(result.cardSuggestion?.holderName ?: "") }
    var cardNumber by remember { mutableStateOf(result.cardSuggestion?.cardNumber ?: "") }
    var cardExpiry by remember { mutableStateOf(result.cardSuggestion?.expiryDate?.let { FormatUtils.formatDate(it) } ?: "") }

    // Receipt / Fuel / Document fields
    var logTitle by remember { mutableStateOf(result.logTitle.ifBlank { if (result.category == AiPhotoCategory.FUEL_EV_RECEIPT) "เติมน้ำมัน / ชาร์จ EV" else "รายการจากภาพสแกน" }) }
    var logCategory by remember { mutableStateOf(if (result.category == AiPhotoCategory.FUEL_EV_RECEIPT) ServiceCategory.FUEL else result.logCategory) }
    var costStr by remember { mutableStateOf(result.costAmount?.toString() ?: "") }
    var energyStr by remember { mutableStateOf(result.energyAmount?.toString() ?: "") }
    var energyUnit by remember { mutableStateOf(result.energyUnit) }
    var dateStr by remember { mutableStateOf(FormatUtils.formatDate(result.dateMillis ?: System.currentTimeMillis())) }

    // Appliance fields
    var appName by remember { mutableStateOf(result.applianceName.ifBlank { "อุปกรณ์ในบ้าน" }) }
    var appModel by remember { mutableStateOf(result.applianceBrandModel) }
    var appSerial by remember { mutableStateOf(result.applianceSerial) }

    // Tech fields
    var techName by remember { mutableStateOf(result.techName.ifBlank { "ช่าง / ศูนย์บริการ" }) }
    var techSpec by remember { mutableStateOf(result.techSpecialty.ifBlank { "ช่างทั่วไป" }) }
    var techPhone by remember { mutableStateOf(result.techPhone) }
    var techLine by remember { mutableStateOf(result.techLineId) }

    val hasImage = result.imagePath.isNotBlank() && File(result.imagePath).exists()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("AI คัดแยกข้อมูลอัตโนมัติ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${result.engineLabel} • ความมั่นใจ ${result.confidencePercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasImage) {
                    Image(
                        painter = rememberAsyncImagePainter(File(result.imagePath)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(135.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                }

                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = "✨ ${result.summaryTh}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxWidth().padding(10.dp)
                    )
                }

                Text("หมวดหมู่ปลายทาง (เปลี่ยนได้):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiPhotoCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                if (cat == AiPhotoCategory.FUEL_EV_RECEIPT) {
                                    logCategory = ServiceCategory.FUEL
                                    selectedAssetId = cars.firstOrNull()?.id ?: selectedAssetId
                                }
                            },
                            label = { Text(cat.labelTh.substringBefore(" /")) }
                        )
                    }
                }

                when (category) {
                    AiPhotoCategory.CARD -> {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CardType.entries.forEach { ct ->
                                FilterChip(selected = cardType == ct, onClick = { cardType = ct }, label = { Text(ct.labelTh) })
                            }
                        }
                        OutlinedTextField(value = cardTitle, onValueChange = { cardTitle = it }, label = { Text("ชื่อบัตร *") }, singleLine = true)
                        OutlinedTextField(value = cardIssuer, onValueChange = { cardIssuer = it }, label = { Text("ผู้ออกบัตร") }, singleLine = true)
                        OutlinedTextField(value = cardHolder, onValueChange = { cardHolder = it }, label = { Text("ชื่อผู้ถือบัตร") }, singleLine = true)
                        OutlinedTextField(value = cardNumber, onValueChange = { cardNumber = it }, label = { Text("เลขที่บัตร / เอกสาร") }, singleLine = true)
                        OutlinedTextField(value = cardExpiry, onValueChange = { cardExpiry = it }, label = { Text("วันหมดอายุ (dd/MM/yyyy)") }, singleLine = true)
                    }

                    AiPhotoCategory.FUEL_EV_RECEIPT, AiPhotoCategory.SERVICE_RECEIPT -> {
                        if (snapshot.assets.isNotEmpty()) {
                            Text("ผูกกับบ้าน / รถ:", style = MaterialTheme.typography.labelMedium)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                snapshot.assets.forEach { a ->
                                    FilterChip(selected = selectedAssetId == a.id, onClick = { selectedAssetId = a.id }, label = { Text(a.name) })
                                }
                            }
                        }
                        if (category == AiPhotoCategory.FUEL_EV_RECEIPT) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EnergyUnit.entries.forEach { u ->
                                    FilterChip(selected = energyUnit == u, onClick = { energyUnit = u }, label = { Text(u.labelTh) })
                                }
                            }
                        }
                        OutlinedTextField(value = logTitle, onValueChange = { logTitle = it }, label = { Text("รายการ *") }, singleLine = true)
                        OutlinedTextField(
                            value = costStr,
                            onValueChange = { costStr = it },
                            label = { Text("ยอดเงิน (บาท)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                        if (category == AiPhotoCategory.FUEL_EV_RECEIPT) {
                            OutlinedTextField(
                                value = energyStr,
                                onValueChange = { energyStr = it },
                                label = { Text("ปริมาณ (${energyUnit.unitShort})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true
                            )
                        }
                        OutlinedTextField(value = dateStr, onValueChange = { dateStr = it }, label = { Text("วันที่ (dd/MM/yyyy)") }, singleLine = true)
                    }

                    AiPhotoCategory.APPLIANCE_NAMEPLATE -> {
                        if (homes.isNotEmpty()) {
                            Text("ผูกเข้าบ้าน:", style = MaterialTheme.typography.labelMedium)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = selectedAssetId == null, onClick = { selectedAssetId = null }, label = { Text("ไม่ผูก") })
                                homes.forEach { h ->
                                    FilterChip(selected = selectedAssetId == h.id, onClick = { selectedAssetId = h.id }, label = { Text(h.name) })
                                }
                            }
                        }
                        OutlinedTextField(value = appName, onValueChange = { appName = it }, label = { Text("ชื่ออุปกรณ์ *") }, singleLine = true)
                        OutlinedTextField(value = appModel, onValueChange = { appModel = it }, label = { Text("ยี่ห้อ / รุ่น (Model)") }, singleLine = true)
                        OutlinedTextField(value = appSerial, onValueChange = { appSerial = it }, label = { Text("หมายเลขเครื่อง (Serial No.)") }, singleLine = true)
                    }

                    AiPhotoCategory.TECH_CONTACT -> {
                        OutlinedTextField(value = techName, onValueChange = { techName = it }, label = { Text("ชื่อช่าง / ศูนย์บริการ *") }, singleLine = true)
                        OutlinedTextField(value = techSpec, onValueChange = { techSpec = it }, label = { Text("ความเชี่ยวชาญ") }, singleLine = true)
                        OutlinedTextField(value = techPhone, onValueChange = { techPhone = it }, label = { Text("เบอร์โทรศัพท์") }, singleLine = true)
                        OutlinedTextField(value = techLine, onValueChange = { techLine = it }, label = { Text("LINE ID") }, singleLine = true)
                    }

                    AiPhotoCategory.DOCUMENT -> {
                        if (snapshot.assets.isNotEmpty()) {
                            Text("เก็บในคลังเอกสารของ:", style = MaterialTheme.typography.labelMedium)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                snapshot.assets.forEach { a ->
                                    FilterChip(selected = selectedAssetId == a.id, onClick = { selectedAssetId = a.id }, label = { Text(a.name) })
                                }
                            }
                        }
                        OutlinedTextField(value = logTitle, onValueChange = { logTitle = it }, label = { Text("ชื่อเอกสาร *") }, singleLine = true)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (category) {
                        AiPhotoCategory.CARD -> {
                            val digits = cardNumber.filter { it.isDigit() }
                            onSaveCard(
                                CardItem(
                                    id = UUID.randomUUID().toString(),
                                    cardType = cardType,
                                    title = cardTitle.trim().ifBlank { cardType.labelTh },
                                    issuer = cardIssuer.trim(),
                                    holderName = cardHolder.trim(),
                                    cardNumber = cardNumber.trim(),
                                    last4 = digits.takeLast(4),
                                    issueDate = result.cardSuggestion?.issueDate,
                                    expiryDate = FormatUtils.parseDateInput(cardExpiry),
                                    frontImagePath = result.imagePath.takeIf { it.isNotBlank() },
                                    ocrRawText = result.rawText
                                )
                            )
                        }

                        AiPhotoCategory.FUEL_EV_RECEIPT, AiPhotoCategory.SERVICE_RECEIPT -> {
                            val targetId = selectedAssetId ?: snapshot.assets.firstOrNull()?.id ?: return@Button
                            val log = ServiceLog(
                                id = UUID.randomUUID().toString(),
                                assetId = targetId,
                                title = logTitle.trim().ifBlank { "ใบเสร็จจาก AI" },
                                category = if (category == AiPhotoCategory.FUEL_EV_RECEIPT) ServiceCategory.FUEL else logCategory,
                                performedDate = FormatUtils.parseDateInput(dateStr) ?: System.currentTimeMillis(),
                                fuelLiters = if (category == AiPhotoCategory.FUEL_EV_RECEIPT) energyStr.toDoubleOrNull() else null,
                                energyUnit = energyUnit,
                                isFullTank = true,
                                costAmount = costStr.toDoubleOrNull() ?: 0.0,
                                notes = "สแกนโดย ${result.engineLabel}"
                            )
                            onSaveLogWithPhoto(targetId, log, result.imagePath.takeIf { it.isNotBlank() }, result.rawText)
                        }

                        AiPhotoCategory.APPLIANCE_NAMEPLATE -> {
                            val specs = mutableListOf<Pair<String, String>>()
                            if (appModel.isNotBlank()) specs.add("ยี่ห้อ / รุ่น (Model)" to appModel.trim())
                            if (appSerial.isNotBlank()) specs.add("หมายเลขเครื่อง (Serial No.)" to appSerial.trim())
                            result.extractedSpecs.forEach { pair ->
                                if (specs.none { it.first == pair.first }) specs.add(pair)
                            }
                            onSaveApplianceWithSpecs(
                                selectedAssetId,
                                appName.trim().ifBlank { "อุปกรณ์ในบ้าน" },
                                appModel.trim(),
                                specs,
                                result.imagePath.takeIf { it.isNotBlank() },
                                result.rawText
                            )
                        }

                        AiPhotoCategory.TECH_CONTACT -> {
                            onSaveTech(
                                ContactTech(
                                    id = UUID.randomUUID().toString(),
                                    name = techName.trim().ifBlank { "ช่าง / ศูนย์บริการ" },
                                    specialty = techSpec.trim().ifBlank { "ช่างทั่วไป" },
                                    phone = techPhone.trim(),
                                    lineId = techLine.trim(),
                                    notes = "สแกนโดย ${result.engineLabel}"
                                )
                            )
                        }

                        AiPhotoCategory.DOCUMENT -> {
                            val targetId = selectedAssetId ?: snapshot.assets.firstOrNull()?.id ?: return@Button
                            if (result.imagePath.isNotBlank()) {
                                onSaveDocument(targetId, result.imagePath, logTitle.trim().ifBlank { "เอกสารสแกน" }, result.rawText)
                            }
                        }
                    }
                }
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("จัดเก็บเข้า Vault")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

/**
 * Dialog when user shares a PDF file from Gmail / LINE / Files into AssetVault.
 */
@Composable
fun SharedPdfImportDialog(
    assets: List<Asset>,
    onDismiss: () -> Unit,
    onConfirm: (assetId: String?, label: String) -> Unit
) {
    var selectedAssetId by remember { mutableStateOf(assets.firstOrNull()?.id) }
    var label by remember { mutableStateOf("เอกสาร PDF ที่แชร์เข้ามา") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("เก็บไฟล์ PDF เข้า AssetVault") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("เลือกบ้านหรือรถที่ต้องการเก็บเอกสาร PDF นี้:", style = MaterialTheme.typography.bodySmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    assets.forEach { a ->
                        FilterChip(selected = selectedAssetId == a.id, onClick = { selectedAssetId = a.id }, label = { Text(a.name) })
                    }
                }
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("ชื่อเอกสาร") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedAssetId, label.trim().ifBlank { "เอกสาร PDF" }) }) {
                Text("บันทึกเข้า Vault")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

/**
 * Quick Copy Overlay (launched from Samsung Quick Settings Tile, App Shortcut, or Dashboard).
 * Lets user copy sensitive Card/ID numbers (Biometric-protected!), Car Plates, Utility Meters,
 * or Tech contacts in 1 tap with 60s automatic clipboard clear — works alongside Samsung Pass!
 */
@Composable
fun QuickCopyOverlayDialog(
    snapshot: VaultSnapshot,
    onDismiss: () -> Unit,
    onRequestBiometric: (onUnlocked: () -> Unit) -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var bioUnlocked by remember { mutableStateOf(false) }

    val q = query.trim().lowercase()
    val cards = remember(snapshot.cards, q) {
        snapshot.cards.filter {
            it.cardNumber.isNotBlank() &&
                (q.isBlank() || it.title.lowercase().contains(q) || it.cardType.labelTh.lowercase().contains(q) || it.issuer.lowercase().contains(q))
        }
    }
    val specs = remember(snapshot.specs, snapshot.assets, q) {
        snapshot.specs.filter {
            it.specValue.isNotBlank() && it.specValue != "-" &&
                (q.isBlank() || it.specKey.lowercase().contains(q) || it.specValue.lowercase().contains(q))
        }
    }
    val techs = remember(snapshot.techs, q) {
        snapshot.techs.filter {
            (it.phone.isNotBlank() || it.lineId.isNotBlank()) &&
                (q.isBlank() || it.name.lowercase().contains(q) || it.specialty.lowercase().contains(q))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ContentPasteGo, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("คัดลอกด่วนเพื่อกรอกฟอร์ม", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("ล้างคลิปบอร์ดอัตโนมัติใน 60 วินาที • ใช้คู่กับ Samsung Pass ได้", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("ค้นหาบัตร ทะเบียน มิเตอร์ ช่าง...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = OneUiPillShape
                )

                if (cards.isNotEmpty()) {
                    Text("บัตร & เอกสารประจำตัว", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    cards.forEach { c ->
                        Surface(
                            shape = ExpressiveChipShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                val doCopy = {
                                    SystemBridgeHelper.copyToClipboardSecure(context, c.title, c.cardNumber, sensitive = true, autoClearSeconds = 60)
                                    onCopied("คัดลอกเลข ${c.title} แล้ว (จะล้างอัตโนมัติใน 60 วิ)")
                                    onDismiss()
                                }
                                if (bioUnlocked) doCopy() else onRequestBiometric { bioUnlocked = true; doCopy() }
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CreditCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(FormatUtils.maskCardNumber(c.cardNumber, c.last4), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (specs.isNotEmpty()) {
                    Text("ทะเบียนรถ / มิเตอร์ / สเปกบ้าน", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    specs.take(10).forEach { sp ->
                        val assetName = snapshot.assets.find { it.id == sp.assetId }?.name ?: ""
                        Surface(
                            shape = ExpressiveChipShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                SystemBridgeHelper.copyToClipboardSecure(context, sp.specKey, sp.specValue, sensitive = false, autoClearSeconds = 0)
                                onCopied("คัดลอก ${sp.specKey}: ${sp.specValue} แล้ว")
                                onDismiss()
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${sp.specKey} ($assetName)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(sp.specValue, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (techs.isNotEmpty()) {
                    Text("เบอร์ช่างคู่ใจ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    techs.take(6).forEach { t ->
                        val copyVal = t.phone.ifBlank { t.lineId }
                        Surface(
                            shape = ExpressiveChipShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                SystemBridgeHelper.copyToClipboardSecure(context, t.name, copyVal, sensitive = false, autoClearSeconds = 0)
                                onCopied("คัดลอก ${t.name}: $copyVal แล้ว")
                                onDismiss()
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("${t.name} (${t.specialty})", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(copyVal, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("ปิด") } }
    )
}
