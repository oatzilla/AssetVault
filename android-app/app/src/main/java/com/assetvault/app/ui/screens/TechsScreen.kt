package com.assetvault.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assetvault.app.data.model.ContactTech
import com.assetvault.app.system.SystemBridgeHelper
import com.assetvault.app.ui.theme.OneUiCardShape
import java.util.UUID

@Composable
fun TechsScreen(
    techs: List<ContactTech>,
    onSaveTech: (ContactTech) -> Unit,
    onDeleteTech: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ContactTech?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text("สมุดช่างคู่ใจ & ศูนย์บริการ", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("ช่างแอร์ ช่างไฟ ช่างประปา ศูนย์รถ นิติบุคคล และตัวแทนประกัน", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (techs.isEmpty()) {
                item {
                    Card(shape = OneUiCardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Engineering, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("ยังไม่มีรายชื่อช่างหรือศูนย์บริการ", fontWeight = FontWeight.Bold)
                            Text("กดปุ่ม + ด้านล่างเพื่อบันทึกเบอร์โทรและ LINE ID ช่างประจำบ้าน/รถไว้เรียกใช้งานได้ทันที", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(techs, key = { it.id }) { tech ->
                    Card(shape = OneUiCardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(tech.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(tech.specialty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { editing = tech }) {
                                    Icon(Icons.Default.Edit, contentDescription = "แก้ไข", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteTech(tech.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "ลบ", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (tech.notes.isNotBlank()) {
                                Text(tech.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (tech.phone.isNotBlank()) {
                                    FilledTonalButton(onClick = {
                                        val i = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${tech.phone}"))
                                        context.startActivity(i)
                                    }) {
                                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(tech.phone)
                                    }
                                }
                                if (tech.lineId.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("LINE ID", tech.lineId))
                                        onShowMessage("คัดลอก LINE ID: ${tech.lineId} แล้ว")
                                    }) {
                                        Text("LINE: ${tech.lineId}")
                                    }
                                }
                                IconButton(onClick = {
                                    SystemBridgeHelper.addTechToContacts(context, tech)
                                }) {
                                    Icon(Icons.Default.PersonAddAlt1, contentDescription = "บันทึกลงสมุดรายชื่อ", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 96.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape
        ) {
            Icon(Icons.Default.Add, contentDescription = "เพิ่มช่าง")
        }
    }

    if (showAdd || editing != null) {
        TechEditDialog(
            initial = editing,
            onDismiss = { showAdd = false; editing = null },
            onSave = {
                onSaveTech(it)
                showAdd = false
                editing = null
            }
        )
    }
}

@Composable
private fun TechEditDialog(
    initial: ContactTech?,
    onDismiss: () -> Unit,
    onSave: (ContactTech) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var specialty by remember { mutableStateOf(initial?.specialty ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var lineId by remember { mutableStateOf(initial?.lineId ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "เพิ่มช่าง / ศูนย์บริการ" else "แก้ไขข้อมูลช่าง") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("ชื่อช่าง / ศูนย์บริการ *") }, singleLine = true)
                OutlinedTextField(value = specialty, onValueChange = { specialty = it }, label = { Text("ความเชี่ยวชาญ (เช่น ช่างแอร์ / ศูนย์ Honda / ตัวแทน AIA)") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("เบอร์โทรศัพท์") }, singleLine = true)
                OutlinedTextField(value = lineId, onValueChange = { lineId = it }, label = { Text("LINE ID") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("หมายเหตุ / เรตราคา") })
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val base = initial ?: ContactTech(UUID.randomUUID().toString(), name.trim(), specialty.trim())
                    onSave(
                        base.copy(
                            name = name.trim(),
                            specialty = specialty.trim().ifBlank { "ช่างทั่วไป" },
                            phone = phone.trim(),
                            lineId = lineId.trim(),
                            notes = notes.trim()
                        )
                    )
                }
            ) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    )
}
