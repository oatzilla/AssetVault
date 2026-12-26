package com.assetvault.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.assetvault.app.data.model.*
import com.assetvault.app.system.SystemBridgeHelper
import com.assetvault.app.ui.theme.*
import java.io.File
import java.util.UUID

@Composable
fun CardsScreen(
    cards: List<CardItem>,
    pendingOcrImagePath: String?,
    pendingOcrSuggestion: OcrCardSuggestion?,
    onClearPendingOcr: () -> Unit,
    onLaunchCameraScan: () -> Unit,
    onLaunchGalleryScan: () -> Unit,
    onCaptureCardSide: (sideLabel: String, onSavedPath: (String) -> Unit) -> Unit,
    onPickCardSideFromGallery: (sideLabel: String, onSavedPath: (String) -> Unit) -> Unit,
    onExportWatermarkedCopy: (
        card: CardItem,
        purposeText: String,
        includeStrikeLines: Boolean,
        includeDateStamp: Boolean,
        color: WatermarkColor
    ) -> Unit,
    onSaveCard: (CardItem) -> Unit,
    onDeleteCard: (String) -> Unit,
    onRequestBiometricReveal: (onUnlocked: () -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var editingCard by remember { mutableStateOf<CardItem?>(null) }
    var showManualAdd by remember { mutableStateOf(false) }
    var viewingCard by remember { mutableStateOf<CardItem?>(null) }
    var watermarkingCard by remember { mutableStateOf<CardItem?>(null) }
    var filterType by remember { mutableStateOf<CardType?>(null) }

    val filtered = remember(cards, filterType) {
        cards.filter { filterType == null || it.cardType == filterType }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "คลังบัตร & สำเนาลายน้ำ",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "ถ่ายหน้า-หลัง + สแกน OCR • ออกสำเนา A4 ขีดคร่อมลายน้ำ • เข้ารหัส E2EE",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Expressive OCR Scan Actions Bento Card
        item {
            Card(
                shape = BentoCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onLaunchCameraScan,
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveChipShape
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ถ่ายสแกน OCR")
                        }
                        FilledTonalButton(
                            onClick = onLaunchGalleryScan,
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveChipShape
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("เลือกรูปบัตร")
                        }
                    }
                    OutlinedButton(
                        onClick = { showManualAdd = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveChipShape
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("เพิ่มข้อมูลบัตรด้วยตนเอง")
                    }
                }
            }
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = filterType == null, onClick = { filterType = null }, label = { Text("ทั้งหมด (${cards.size})") })
                CardType.entries.forEach { t ->
                    val cnt = cards.count { it.cardType == t }
                    if (cnt > 0 || filterType == t) {
                        FilterChip(
                            selected = filterType == t,
                            onClick = { filterType = if (filterType == t) null else t },
                            label = { Text("${t.labelTh} ($cnt)") }
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    shape = OneUiCardShape,
                    border = bentoBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("ยังไม่มีบัตรใน Vault", fontWeight = FontWeight.Bold)
                        Text(
                            "กด 'ถ่ายสแกน OCR' เพื่อถ่ายบัตรประชาชน ใบขับขี่ พาสปอร์ต บัตรประกัน หรือบัตรเครดิต สามารถถ่ายหน้า-หลังและสร้างสำเนา A4 พร้อมลายน้ำได้ทันที",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { card ->
                VisualCardTile(
                    card = card,
                    onClick = { viewingCard = card },
                    onQuickWatermark = { watermarkingCard = card }
                )
            }
        }
    }

    // OCR Review & Edit Dialog (after Camera/Gallery OCR)
    if (pendingOcrSuggestion != null) {
        CardEditorDialog(
            initial = null,
            ocrSuggestion = pendingOcrSuggestion,
            initialFrontPath = pendingOcrImagePath,
            initialBackPath = null,
            onCaptureSide = onCaptureCardSide,
            onPickSide = onPickCardSideFromGallery,
            onDismiss = onClearPendingOcr,
            onSave = {
                onSaveCard(it)
                onClearPendingOcr()
            }
        )
    }

    // Manual Add or Edit Dialog
    if (showManualAdd || editingCard != null) {
        CardEditorDialog(
            initial = editingCard,
            ocrSuggestion = null,
            initialFrontPath = editingCard?.frontImagePath,
            initialBackPath = editingCard?.backImagePath,
            onCaptureSide = onCaptureCardSide,
            onPickSide = onPickCardSideFromGallery,
            onDismiss = { showManualAdd = false; editingCard = null },
            onSave = {
                onSaveCard(it)
                showManualAdd = false
                editingCard = null
            }
        )
    }

    // Card Detail Dialog with Front/Back Images, Biometric Reveal & Watermark PDF
    viewingCard?.let { card ->
        // Always reflect latest updated version of this card
        val liveCard = cards.find { it.id == card.id } ?: card
        CardDetailDialog(
            card = liveCard,
            onDismiss = { viewingCard = null },
            onEdit = {
                viewingCard = null
                editingCard = liveCard
            },
            onDelete = {
                onDeleteCard(liveCard.id)
                viewingCard = null
            },
            onCaptureBackSide = {
                onCaptureCardSide("card_back") { savedPath ->
                    onSaveCard(liveCard.copy(backImagePath = savedPath))
                }
            },
            onOpenWatermark = {
                viewingCard = null
                watermarkingCard = liveCard
            },
            onRequestBiometricReveal = onRequestBiometricReveal,
            onShowMessage = onShowMessage
        )
    }

    // Watermarked A4 Copy Generator Dialog
    watermarkingCard?.let { card ->
        CardWatermarkDialog(
            card = card,
            onDismiss = { watermarkingCard = null },
            onGenerate = { purpose, strike, includeDate, color ->
                watermarkingCard = null
                onExportWatermarkedCopy(card, purpose, strike, includeDate, color)
            }
        )
    }
}

@Composable
private fun VisualCardTile(
    card: CardItem,
    onClick: () -> Unit,
    onQuickWatermark: () -> Unit
) {
    val gradient = when (card.cardType) {
        CardType.PASSPORT -> listOf(Color(0xFF5B1B2E), Color(0xFF8C2D47))
        CardType.ID_CARD -> listOf(Color(0xFF0E4DA4), Color(0xFF2276E3))
        CardType.DRIVER_LICENSE -> listOf(Color(0xFF0F766E), Color(0xFF14B8A6))
        CardType.CREDIT_CARD -> listOf(Color(0xFF1F2937), Color(0xFF4B5563))
        CardType.INSURANCE -> listOf(Color(0xFF166534), Color(0xFF22C55E))
        CardType.MEMBER -> listOf(Color(0xFF4338CA), Color(0xFF6366F1))
    }
    val daysLeft = FormatUtils.daysUntil(card.expiryDate)
    val expiryLabel = when {
        daysLeft == null -> "ไม่ระบุวันหมดอายุ"
        daysLeft < 0 -> "หมดอายุแล้ว ${-daysLeft} วัน!"
        daysLeft == 0L -> "หมดอายุวันนี้!"
        card.cardType == CardType.PASSPORT && daysLeft <= 180 -> "เหลือ $daysLeft วัน (< 6 เดือน!)"
        else -> "เหลือ $daysLeft วัน"
    }
    val isWarn = daysLeft != null && (daysLeft <= 30 || (card.cardType == CardType.PASSPORT && daysLeft <= 180))
    val hasFront = card.frontImagePath?.let { File(it).exists() } == true
    val hasBack = card.backImagePath?.let { File(it).exists() } == true

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BentoCardShape)
            .background(Brush.linearGradient(gradient))
            .clickable(onClick = onClick)
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(card.cardType.labelTh, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                    Text(card.title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Surface(
                    color = if (isWarn) Color(0xFFEF4444) else Color.White.copy(alpha = 0.22f),
                    shape = OneUiPillShape
                ) {
                    Text(
                        text = expiryLabel,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = FormatUtils.maskCardNumber(card.cardNumber, card.last4),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = card.holderName.ifBlank { card.issuer.ifBlank { "แตะเพื่อดูรายละเอียด" } },
                        color = Color.White.copy(alpha = 0.86f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (card.expiryDate != null) {
                        Text(
                            text = "หมดอายุ ${FormatUtils.formatDateThaiBe(card.expiryDate)}" +
                                if (hasFront || hasBack) " • รูป ${if (hasFront && hasBack) "หน้า+หลัง" else if (hasFront) "ด้านหน้า" else "ด้านหลัง"}" else "",
                            color = Color.White.copy(alpha = 0.82f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                Surface(
                    color = Color.White.copy(alpha = 0.22f),
                    shape = OneUiPillShape,
                    modifier = Modifier.clickable(onClick = onQuickWatermark)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text("สำเนา A4", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CardEditorDialog(
    initial: CardItem?,
    ocrSuggestion: OcrCardSuggestion?,
    initialFrontPath: String?,
    initialBackPath: String?,
    onCaptureSide: (String, (String) -> Unit) -> Unit,
    onPickSide: (String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (CardItem) -> Unit
) {
    var cardType by remember { mutableStateOf(initial?.cardType ?: ocrSuggestion?.detectedType ?: CardType.ID_CARD) }
    var title by remember { mutableStateOf(initial?.title ?: ocrSuggestion?.title ?: "") }
    var issuer by remember { mutableStateOf(initial?.issuer ?: ocrSuggestion?.issuer ?: "") }
    var holderName by remember { mutableStateOf(initial?.holderName ?: ocrSuggestion?.holderName ?: "") }
    var cardNumber by remember { mutableStateOf(initial?.cardNumber ?: ocrSuggestion?.cardNumber ?: "") }
    var issueDateStr by remember {
        mutableStateOf((initial?.issueDate ?: ocrSuggestion?.issueDate)?.let { FormatUtils.formatDate(it) } ?: "")
    }
    var expiryDateStr by remember {
        mutableStateOf((initial?.expiryDate ?: ocrSuggestion?.expiryDate)?.let { FormatUtils.formatDate(it) } ?: "")
    }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var frontPath by remember { mutableStateOf(initialFrontPath) }
    var backPath by remember { mutableStateOf(initialBackPath) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    ocrSuggestion != null -> "ตรวจสอบและแก้ไขข้อมูลจาก OCR"
                    initial != null -> "แก้ไขข้อมูลบัตร"
                    else -> "เพิ่มบัตรใหม่"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Front & Back Card Image Slots
                Text("รูปบัตรหน้า-หลัง (ใช้สำหรับออกสำเนา A4 + ลายน้ำ)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CardPhotoSlot(
                        modifier = Modifier.weight(1f),
                        label = "ด้านหน้า",
                        path = frontPath,
                        onCamera = { onCaptureSide("card_front") { frontPath = it } },
                        onGallery = { onPickSide("card_front") { frontPath = it } }
                    )
                    CardPhotoSlot(
                        modifier = Modifier.weight(1f),
                        label = "ด้านหลัง",
                        path = backPath,
                        onCamera = { onCaptureSide("card_back") { backPath = it } },
                        onGallery = { onPickSide("card_back") { backPath = it } }
                    )
                }

                Surface(color = UrgencyOrangeBg, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        text = "🔒 ไม่เก็บเลข CVV • เข้ารหัส AES-256-GCM ก่อนซิงค์ขึ้น Cloudflare",
                        style = MaterialTheme.typography.labelSmall,
                        color = UrgencyOrange,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CardType.entries.forEach { t ->
                        FilterChip(selected = cardType == t, onClick = { cardType = t }, label = { Text(t.labelTh) })
                    }
                }

                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("ชื่อบัตร *") }, singleLine = true)
                OutlinedTextField(value = issuer, onValueChange = { issuer = it }, label = { Text("ผู้ออกบัตร / ธนาคาร") }, singleLine = true)
                OutlinedTextField(value = holderName, onValueChange = { holderName = it }, label = { Text("ชื่อผู้ถือบัตร") }, singleLine = true)
                OutlinedTextField(value = cardNumber, onValueChange = { cardNumber = it }, label = { Text("หมายเลขบัตร / เลขที่เอกสาร") }, singleLine = true)
                OutlinedTextField(value = issueDateStr, onValueChange = { issueDateStr = it }, label = { Text("วันออกบัตร (dd/MM/yyyy พ.ศ./ค.ศ.)") }, singleLine = true)
                OutlinedTextField(value = expiryDateStr, onValueChange = { expiryDateStr = it }, label = { Text("วันหมดอายุ (dd/MM/yyyy พ.ศ./ค.ศ.)") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("หมายเหตุ / เบอร์อายัดบัตร / สิทธิประโยชน์") })
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val base = initial ?: CardItem(
                        id = UUID.randomUUID().toString(),
                        cardType = cardType,
                        title = title.trim()
                    )
                    val digits = cardNumber.filter { it.isDigit() }
                    onSave(
                        base.copy(
                            cardType = cardType,
                            title = title.trim(),
                            issuer = issuer.trim(),
                            holderName = holderName.trim(),
                            cardNumber = cardNumber.trim(),
                            last4 = digits.takeLast(4),
                            issueDate = FormatUtils.parseDateInput(issueDateStr),
                            expiryDate = FormatUtils.parseDateInput(expiryDateStr),
                            alertDaysBefore = cardType.defaultAlertDays,
                            frontImagePath = frontPath ?: base.frontImagePath,
                            backImagePath = backPath ?: base.backImagePath,
                            ocrRawText = ocrSuggestion?.rawText ?: base.ocrRawText,
                            notes = notes.trim()
                        )
                    )
                }
            ) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}

@Composable
private fun CardPhotoSlot(
    modifier: Modifier = Modifier,
    label: String,
    path: String?,
    onCamera: () -> Unit,
    onGallery: () -> Unit
) {
    val hasImg = path != null && File(path).exists()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (hasImg) {
                Image(
                    painter = rememberAsyncImagePainter(File(path!!)),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onCamera, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("ถ่าย", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onGallery, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("คลัง", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun CardDetailDialog(
    card: CardItem,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCaptureBackSide: () -> Unit,
    onOpenWatermark: () -> Unit,
    onRequestBiometricReveal: (onUnlocked: () -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var revealed by remember { mutableStateOf(false) }
    val hasFront = card.frontImagePath != null && File(card.frontImagePath).exists()
    val hasBack = card.backImagePath != null && File(card.backImagePath).exists()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(card.title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hasFront || hasBack) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (hasFront) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    painter = rememberAsyncImagePainter(File(card.frontImagePath!!)),
                                    contentDescription = "ด้านหน้า",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(115.dp).clip(RoundedCornerShape(12.dp))
                                )
                                Text("ด้านหน้า", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (hasBack) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    painter = rememberAsyncImagePainter(File(card.backImagePath!!)),
                                    contentDescription = "ด้านหลัง",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(115.dp).clip(RoundedCornerShape(12.dp))
                                )
                                Text("ด้านหลัง", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (!hasBack) {
                    OutlinedButton(onClick = onCaptureBackSide, modifier = Modifier.fillMaxWidth(), shape = ExpressiveChipShape) {
                        Icon(Icons.Default.FlipCameraAndroid, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ถ่ายรูปด้านหลังบัตรเพิ่ม")
                    }
                }

                // Prominent Watermarked A4 Copy + Calendar Export CTAs
                Button(
                    onClick = onOpenWatermark,
                    modifier = Modifier.fillMaxWidth(),
                    shape = ExpressiveChipShape
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("สร้างสำเนา A4 + ขีดคร่อมลายน้ำ")
                }

                if (card.expiryDate != null) {
                    OutlinedButton(
                        onClick = {
                            SystemBridgeHelper.addEventToCalendar(
                                context = context,
                                title = "บัตรหมดอายุ: ${card.title}",
                                dueMillis = card.expiryDate,
                                description = "เตือนต่ออายุ ${card.cardType.labelTh} (${card.title}) จาก AssetVault"
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ExpressiveChipShape
                    ) {
                        Icon(Icons.Default.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ส่งวันหมดอายุเข้าปฏิทิน (Calendar)")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Text("ประเภท: ${card.cardType.labelTh}", style = MaterialTheme.typography.bodySmall)
                if (card.issuer.isNotBlank()) Text("ผู้ออกบัตร: ${card.issuer}")
                if (card.holderName.isNotBlank()) Text("ชื่อผู้ถือบัตร: ${card.holderName}")
                Text(
                    text = "เลขบัตร: ${if (revealed) card.cardNumber.ifBlank { "-" } else FormatUtils.maskCardNumber(card.cardNumber, card.last4)}",
                    fontWeight = FontWeight.Bold
                )
                if (card.issueDate != null) Text("วันออกบัตร: ${FormatUtils.formatDateThaiBe(card.issueDate)}")
                if (card.expiryDate != null) Text("วันหมดอายุ: ${FormatUtils.formatDateThaiBe(card.expiryDate)}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (card.notes.isNotBlank()) Text("หมายเหตุ: ${card.notes}")

                if (card.cardNumber.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                if (revealed) revealed = false
                                else onRequestBiometricReveal { revealed = true }
                            }
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (revealed) "ซ่อนเลข" else "สแกนดูเลขเต็ม")
                        }
                        if (revealed) {
                            OutlinedButton(onClick = {
                                SystemBridgeHelper.copyToClipboardSecure(context, card.title, card.cardNumber, sensitive = true, autoClearSeconds = 60)
                                onShowMessage("คัดลอกหมายเลขบัตรแล้ว (จะล้างคลิปบอร์ดอัตโนมัติใน 60 วิ)")
                            }) {
                                Text("คัดลอก")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDelete) { Text("ลบ", color = UrgencyRed) }
                Button(onClick = onEdit) { Text("แก้ไข") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ปิด") } }
    )
}

@Composable
private fun CardWatermarkDialog(
    card: CardItem,
    onDismiss: () -> Unit,
    onGenerate: (purpose: String, includeStrike: Boolean, includeDate: Boolean, color: WatermarkColor) -> Unit
) {
    val presets = listOf(
        "ใช้สำหรับทำธุรกรรมธนาคารเท่านั้น",
        "ใช้สำหรับยื่นขอวีซ่าเท่านั้น",
        "ใช้สำหรับติดต่อราชการเท่านั้น",
        "ใช้สำหรับสมัครงานเท่านั้น"
    )
    var purpose by remember { mutableStateOf(presets.first()) }
    var includeStrike by remember { mutableStateOf(true) }
    var includeDate by remember { mutableStateOf(true) }
    var selectedColor by remember { mutableStateOf(WatermarkColor.BLUE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("สร้างสำเนา A4 + ลายน้ำ") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "บัตร: ${card.title} • จัดวางขนาดมาตรฐานลง A4 พร้อมคำรับรองสำเนาถูกต้องและลายน้ำป้องกันการนำไปใช้ผิดวัตถุประสงค์",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("เลือกข้อความด่วน:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        FilterChip(
                            selected = purpose == p,
                            onClick = { purpose = p },
                            label = { Text(p.removePrefix("ใช้สำหรับ").removeSuffix("เท่านั้น")) }
                        )
                    }
                }

                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it },
                    label = { Text("ข้อความลายน้ำ (แก้ไขได้อิสระ)") },
                    singleLine = true
                )

                Text("สีลายน้ำ:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WatermarkColor.entries.forEach { wc ->
                        FilterChip(
                            selected = selectedColor == wc,
                            onClick = { selectedColor = wc },
                            label = { Text(wc.labelTh) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ขีดเส้นคร่อมคู่เฉียงบนบัตร", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = includeStrike, onCheckedChange = { includeStrike = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ประทับวันที่ (${FormatUtils.formatDateThaiBe(System.currentTimeMillis())})", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = includeDate, onCheckedChange = { includeDate = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = purpose.isNotBlank(),
                onClick = { onGenerate(purpose.trim(), includeStrike, includeDate, selectedColor) }
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("สร้าง PDF & แชร์")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}
