package com.assetvault.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.assetvault.app.data.model.*
import com.assetvault.app.data.repo.SearchHit
import com.assetvault.app.ui.AppUpdateUiState
import com.assetvault.app.ui.theme.*
import java.util.Calendar

@Composable
fun DashboardScreen(
    snapshot: VaultSnapshot,
    upcoming: List<UpcomingItem>,
    syncStatus: SyncStatusState,
    updateState: AppUpdateUiState,
    searchQuery: String,
    searchHits: List<SearchHit>,
    onSearchChange: (String) -> Unit,
    onSyncClick: () -> Unit,
    onOpenAsset: (String) -> Unit,
    onGoCards: () -> Unit,
    onGoSyncSettings: () -> Unit,
    onLaunchQrScanner: () -> Unit,
    onLaunchAiScan: () -> Unit,
    onOpenQuickCopy: () -> Unit,
    onQuickLogFuel: () -> Unit,
    onDownloadUpdate: () -> Unit
) {
    val overdueCount = upcoming.count { it.urgency == UrgencyLevel.OVERDUE || it.urgency == UrgencyLevel.URGENT_7D }
    val soonCount = upcoming.count { it.urgency == UrgencyLevel.SOON_30D }
    val isDark = MaterialTheme.colorScheme.background == OneUiBgDark

    val thisYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val yearlyLogs = remember(snapshot.logs) {
        snapshot.logs.filter {
            val c = Calendar.getInstance().apply { timeInMillis = it.performedDate }
            c.get(Calendar.YEAR) == thisYear
        }
    }
    val yearlyTotal = remember(yearlyLogs) { yearlyLogs.sumOf { it.costAmount } }
    val byCategory = remember(yearlyLogs) {
        ServiceCategory.entries.map { cat ->
            CategoryExpense(cat, yearlyLogs.filter { it.category == cat }.sumOf { it.costAmount })
        }.filter { it.totalAmount > 0.0 }.sortedByDescending { it.totalAmount }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Expressive Bento Hero Card (Brand + Live Health + E2EE Sync Badge + 4 Quick Actions)
        item {
            val heroBrush = Brush.linearGradient(
                colors = if (isDark) listOf(HeroDarkStart, HeroDarkEnd) else listOf(HeroBlueStart, HeroBlueEnd)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(BentoCardShape)
                    .background(heroBrush)
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "AssetVault",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = when {
                                    overdueCount > 0 -> "มี $overdueCount รายการเร่งด่วนต้องดูแล"
                                    soonCount > 0 -> "มี $soonCount รายการครบกำหนดใน 30 วัน"
                                    else -> "บ้าน รถ และบัตรทุกใบพร้อมใช้งาน"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.86f)
                            )
                        }

                        // Sync Status Glass Pill
                        val isSynced = syncStatus.isUnlocked && syncStatus.lastSyncTime > 0L
                        val pillBg = when {
                            syncStatus.isSyncing -> Color.White.copy(alpha = 0.22f)
                            isSynced -> Color(0xFF16A34A)
                            syncStatus.isUnlocked -> Color.White.copy(alpha = 0.22f)
                            else -> Color.Black.copy(alpha = 0.28f)
                        }
                        val pillLabel = when {
                            syncStatus.isSyncing -> "กำลังซิงค์..."
                            isSynced -> "ซิงค์แล้ว"
                            syncStatus.isUnlocked -> "ซิงค์ E2EE"
                            else -> "ตั้งค่า E2EE"
                        }
                        Surface(
                            shape = OneUiPillShape,
                            color = pillBg,
                            modifier = Modifier.clickable {
                                if (syncStatus.isUnlocked) onSyncClick() else onGoSyncSettings()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (syncStatus.isSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = Color.White)
                                } else {
                                    Icon(
                                        imageVector = when {
                                            isSynced -> Icons.Default.CheckCircle
                                            syncStatus.isUnlocked -> Icons.Default.CloudSync
                                            else -> Icons.Default.Lock
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = Color.White
                                    )
                                }
                                Text(
                                    text = pillLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Connected Quick-Action Bento Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HeroQuickAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.AutoAwesome,
                            label = "AI สแกนรูป",
                            onClick = onLaunchAiScan
                        )
                        HeroQuickAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.QrCodeScanner,
                            label = "สแกน QR",
                            onClick = onLaunchQrScanner
                        )
                        HeroQuickAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.LocalGasStation,
                            label = "น้ำมัน/EV",
                            onClick = onQuickLogFuel
                        )
                        HeroQuickAction(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.ContentPasteGo,
                            label = "คัดลอกด่วน",
                            onClick = onOpenQuickCopy
                        )
                    }
                }
            }
        }

        // 1b. GitHub OTA Update Banner (appears automatically when a new release is detected!)
        if (updateState.availableUpdate != null) {
            item {
                val upd = updateState.availableUpdate
                Card(
                    shape = OneUiCardShape,
                    border = bentoBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text("มีอัปเดตใหม่ ${upd.tagName} บน GitHub!", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(
                                    upd.releaseNotes.lines().firstOrNull { it.isNotBlank() } ?: "แตะเพื่อดาวน์โหลดและติดตั้งทับทันที",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = onDownloadUpdate,
                                enabled = !updateState.isDownloading,
                                shape = OneUiPillShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    when {
                                        updateState.isDownloading -> "${(updateState.downloadProgress * 100).toInt()}%"
                                        updateState.downloadedApk != null -> "ติดตั้ง"
                                        else -> "อัปเดต"
                                    }
                                )
                            }
                        }
                        if (updateState.isDownloading) {
                            LinearProgressIndicator(
                                progress = { updateState.downloadProgress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(OneUiPillShape)
                            )
                        }
                    }
                }
            }
        }

        // 2. Global Pill Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("ค้นหาบ้าน รถ สเปก เลขบัตร ช่าง หรือข้อความ OCR...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "ล้าง")
                        }
                    }
                },
                singleLine = true,
                shape = OneUiPillShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                )
            )
        }

        // Live Search Results
        if (searchQuery.isNotBlank()) {
            item {
                Card(
                    shape = OneUiCardShape,
                    border = bentoBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ผลการค้นหา (${searchHits.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (searchHits.isEmpty()) {
                            Text("ไม่พบข้อมูลที่ตรงกัน", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            searchHits.take(10).forEach { hit ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            when (hit.entityType) {
                                                "ASSET" -> onOpenAsset(hit.entityId)
                                                "CARD" -> onGoCards()
                                            }
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = OneUiPillShape,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = hit.entityType,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(hit.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (hit.snippet.isNotBlank()) {
                                            Text(
                                                hit.snippet,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Asymmetric 2x2 Bento Summary Matrix
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BentoMetricTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.WarningAmber,
                        label = "เร่งด่วน (≤7 วัน)",
                        value = "$overdueCount",
                        sub = if (overdueCount > 0) "ควรจัดการทันที" else "ไม่มีรายการค้าง",
                        accent = if (overdueCount > 0) UrgencyRed else UrgencyGreen,
                        bg = if (overdueCount > 0) UrgencyRedBg else UrgencyGreenBg
                    )
                    BentoMetricTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.EventNote,
                        label = "ภายใน 30 วัน",
                        value = "$soonCount",
                        sub = "แจ้งเตือนล่วงหน้า",
                        accent = UrgencyOrange,
                        bg = UrgencyOrangeBg
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BentoMetricTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.HomeWork,
                        label = "บ้าน & รถ",
                        value = "${snapshot.assets.size}",
                        sub = "${snapshot.logs.size} ประวัติซ่อม/เติม",
                        accent = OneUiBlue,
                        bg = OneUiBlueTint,
                        onClick = { snapshot.assets.firstOrNull()?.let { onOpenAsset(it.id) } }
                    )
                    BentoMetricTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Default.CreditCard,
                        label = "บัตรใน Vault",
                        value = "${snapshot.cards.size}",
                        sub = "สำเนา A4 + ลายน้ำ",
                        accent = VaultIndigo,
                        bg = VaultIndigoBg,
                        onClick = onGoCards
                    )
                }
            }
        }

        // 4. Upcoming Reminders & Expiring Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ใกล้ครบกำหนด & บัตรหมดอายุ",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (upcoming.isNotEmpty()) {
                    Text(
                        text = "${upcoming.size} รายการ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (upcoming.isEmpty()) {
            item {
                Card(
                    shape = OneUiCardShape,
                    border = bentoBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp).background(UrgencyGreenBg, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = UrgencyGreen)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("ไม่มีรายการค้างหรือใกล้หมดอายุในขณะนี้", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(upcoming.take(8), key = { it.id }) { item ->
                UpcomingCard(
                    item = item,
                    onClick = {
                        if (item.sourceType == "CARD") onGoCards()
                        else item.assetId?.let { onOpenAsset(it) }
                    }
                )
            }
        }

        // 5. Annual Expense Analytics Bento Card
        item {
            val yearDisplay = if (FormatUtils.preferBuddhistEra) "ปี ${thisYear + 543}" else "ปี $thisYear"
            Card(
                shape = BentoCardShape,
                border = bentoBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "สรุปค่าใช้จ่าย $yearDisplay",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${yearlyLogs.size} รายการ (บ้าน + รถ)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = ExpressiveChipShape
                        ) {
                            Text(
                                text = FormatUtils.formatThb(yearlyTotal),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (byCategory.isEmpty()) {
                        Text(
                            "ยังไม่มีบันทึกค่าใช้จ่ายในปีนี้ — กด 'น้ำมัน/EV' ด้านบน หรือเพิ่มประวัติในแท็บ บ้าน & รถ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        byCategory.forEach { ce ->
                            val frac = if (yearlyTotal > 0) (ce.totalAmount / yearlyTotal).toFloat().coerceIn(0.05f, 1f) else 0f
                            val barColor = when (ce.category) {
                                ServiceCategory.FUEL -> EvTeal
                                ServiceCategory.INSURANCE -> VaultIndigo
                                ServiceCategory.REPAIR -> UrgencyOrange
                                ServiceCategory.TAX -> UrgencyRed
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(modifier = Modifier.size(8.dp).background(barColor, CircleShape))
                                        Text(ce.category.labelTh, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    }
                                    Text(
                                        FormatUtils.formatThb(ce.totalAmount),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(OneUiPillShape),
                                    color = barColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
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
private fun HeroQuickAction(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clip(ExpressiveChipShape).clickable(onClick = onClick),
        shape = ExpressiveChipShape,
        color = Color.White.copy(alpha = 0.16f),
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BentoMetricTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    sub: String,
    accent: Color,
    bg: Color,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = OneUiCardShape,
        border = bentoBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(bg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun UpcomingCard(item: UpcomingItem, onClick: () -> Unit) {
    val (badgeColor, badgeBg, badgeText) = when (item.urgency) {
        UrgencyLevel.OVERDUE -> Triple(UrgencyRed, UrgencyRedBg, "เกินกำหนด")
        UrgencyLevel.URGENT_7D -> Triple(UrgencyRed, UrgencyRedBg, item.daysRemaining?.let { "อีก $it วัน" } ?: "เร่งด่วน")
        UrgencyLevel.SOON_30D -> Triple(UrgencyOrange, UrgencyOrangeBg, item.daysRemaining?.let { "อีก $it วัน" } ?: "เร็วๆ นี้")
        UrgencyLevel.OK -> Triple(UrgencyGreen, UrgencyGreenBg, item.daysRemaining?.let { "อีก $it วัน" } ?: "ปกติ")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = OneUiCardShape,
        border = bentoBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(badgeBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (item.sourceType) {
                        "CARD" -> Icons.Default.CreditCard
                        "WARRANTY" -> Icons.Default.VerifiedUser
                        else -> Icons.Default.NotificationsActive
                    },
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(color = badgeBg, shape = OneUiPillShape) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
