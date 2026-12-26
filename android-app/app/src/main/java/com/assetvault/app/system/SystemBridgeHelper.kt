package com.assetvault.app.system

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import com.assetvault.app.data.model.Asset
import com.assetvault.app.data.model.AssetSpec
import com.assetvault.app.data.model.ContactTech
import com.assetvault.app.data.model.FormatUtils

/**
 * Clean Android System Integration Bridge:
 * - CalendarContract event export (Samsung Calendar / Google Calendar)
 * - ContactsContract insert (Samsung Contacts)
 * - Formatted Thai Spec Share Sheet (LINE / SMS / Email)
 * - Sensitive Clipboard copy with Android 13+ masking & 60s auto-clear
 * - System Autofill provider chooser
 */
object SystemBridgeHelper {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingClearRunnable: Runnable? = null

    fun addEventToCalendar(
        context: Context,
        title: String,
        dueMillis: Long?,
        description: String
    ) {
        val startMs = dueMillis ?: (System.currentTimeMillis() + 86_400_000L)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "AssetVault: $title")
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 3_600_000L)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        }
        runCatching { context.startActivity(intent) }
    }

    fun addTechToContacts(context: Context, tech: ContactTech) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.NAME, tech.name)
            if (tech.phone.isNotBlank()) {
                putExtra(ContactsContract.Intents.Insert.PHONE, tech.phone)
            }
            if (tech.specialty.isNotBlank()) {
                putExtra(ContactsContract.Intents.Insert.COMPANY, tech.specialty)
            }
            val notes = buildString {
                if (tech.lineId.isNotBlank()) append("LINE ID: ${tech.lineId}\n")
                if (tech.notes.isNotBlank()) append(tech.notes)
            }.trim()
            if (notes.isNotBlank()) {
                putExtra(ContactsContract.Intents.Insert.NOTES, notes)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    fun shareAssetSpecs(context: Context, asset: Asset, specs: List<AssetSpec>) {
        val text = buildString {
            appendLine("📋 ข้อมูลทรัพย์สิน (AssetVault)")
            appendLine("• ชื่อ: ${asset.name} (${asset.type.labelTh})")
            if (asset.subtitle.isNotBlank()) appendLine("• รายละเอียด: ${asset.subtitle}")
            if (asset.currentOdometer > 0) appendLine("• เลขไมล์ล่าสุด: ${FormatUtils.formatKm(asset.currentOdometer)}")
            if (asset.warrantyEndDate != null) appendLine("• รับประกันถึง: ${FormatUtils.formatDateThaiBe(asset.warrantyEndDate)}")
            if (specs.isNotEmpty()) {
                appendLine()
                appendLine("🔧 สเปกและข้อมูลจำเพาะ:")
                specs.forEach { s ->
                    appendLine("- ${s.specKey}: ${s.specValue}")
                }
            }
        }.trim()

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "ข้อมูลสเปก ${asset.name}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "แชร์สเปกให้ช่าง / แอปอื่น"))
    }

    fun copyToClipboardSecure(
        context: Context,
        label: String,
        value: String,
        sensitive: Boolean = true,
        autoClearSeconds: Int = 60
    ) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, value)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)

        if (sensitive && autoClearSeconds > 0) {
            pendingClearRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                runCatching {
                    val current = cm.primaryClip?.getItemAt(0)?.text?.toString()
                    if (current == value) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            cm.clearPrimaryClip()
                        } else {
                            cm.setPrimaryClip(ClipData.newPlainText("", ""))
                        }
                    }
                }
            }
            pendingClearRunnable = r
            mainHandler.postDelayed(r, autoClearSeconds * 1000L)
        }
    }

    fun openSystemAutofillSettings(context: Context) {
        val reqIntent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(reqIntent) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }
}
