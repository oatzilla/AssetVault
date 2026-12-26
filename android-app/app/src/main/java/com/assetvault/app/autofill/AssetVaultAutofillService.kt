package com.assetvault.app.autofill

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.assetvault.app.AssetVaultApp
import com.assetvault.app.data.model.CardType
import com.assetvault.app.data.model.FormatUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Official Android Autofill Framework Service for AssetVault.
 * Offers secure autofill datasets for Thai ID, Passport, Driver's License, Credit/Debit cards,
 * Holder Name, Expiry Dates, and Vehicle Plate numbers inside browsers & third-party apps.
 */
class AssetVaultAutofillService : AutofillService() {

    private enum class FieldRole {
        CARD_OR_ID_NUMBER,
        HOLDER_NAME,
        EXPIRY_DATE,
        VEHICLE_PLATE,
        PHONE
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val fields = mutableMapOf<FieldRole, AutofillId>()
        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode
            traverseNode(root, fields)
        }

        if (fields.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val app = application as? AssetVaultApp
        val snap = app?.repository?.snapshot?.value
        if (snap == null) {
            callback.onSuccess(null)
            return
        }

        val responseBuilder = FillResponse.Builder()
        var datasetCount = 0
        val mmYyFmt = SimpleDateFormat("MM/yy", Locale.US)

        // 1. Datasets from Card & ID Vault
        snap.cards.filter { !it.deleted && (it.cardNumber.isNotBlank() || it.holderName.isNotBlank()) }
            .take(10)
            .forEach { card ->
                val dsBuilder = Dataset.Builder()
                var addedField = false
                val label = "AssetVault: ${card.title}" +
                    if (card.last4.isNotBlank()) " (••${card.last4})" else ""
                val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                    setTextViewText(android.R.id.text1, label)
                }

                fields[FieldRole.CARD_OR_ID_NUMBER]?.let { id ->
                    if (card.cardNumber.isNotBlank()) {
                        dsBuilder.setValue(id, AutofillValue.forText(card.cardNumber), presentation)
                        addedField = true
                    }
                }
                fields[FieldRole.HOLDER_NAME]?.let { id ->
                    if (card.holderName.isNotBlank()) {
                        dsBuilder.setValue(id, AutofillValue.forText(card.holderName), presentation)
                        addedField = true
                    }
                }
                fields[FieldRole.EXPIRY_DATE]?.let { id ->
                    card.expiryDate?.let { expMs ->
                        val formatted = if (card.cardType == CardType.CREDIT_CARD) {
                            mmYyFmt.format(Date(expMs))
                        } else {
                            FormatUtils.formatDate(expMs)
                        }
                        dsBuilder.setValue(id, AutofillValue.forText(formatted), presentation)
                        addedField = true
                    }
                }

                if (addedField) {
                    responseBuilder.addDataset(dsBuilder.build())
                    datasetCount++
                }
            }

        // 2. Vehicle Plate specs for parking / insurance / toll forms
        fields[FieldRole.VEHICLE_PLATE]?.let { plateFieldId ->
            val plateSpecs = snap.specs.filter {
                !it.deleted && (it.specKey.contains("ทะเบียน") || it.specKey.contains("plate", ignoreCase = true)) &&
                    it.specValue.isNotBlank() && it.specValue != "-"
            }
            plateSpecs.take(5).forEach { sp ->
                val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                    setTextViewText(android.R.id.text1, "AssetVault ทะเบียน: ${sp.specValue}")
                }
                val ds = Dataset.Builder()
                    .setValue(plateFieldId, AutofillValue.forText(sp.specValue), presentation)
                    .build()
                responseBuilder.addDataset(ds)
                datasetCount++
            }
        }

        // 3. Phone from Technicians / Contacts if requested
        fields[FieldRole.PHONE]?.let { phoneFieldId ->
            snap.techs.filter { !it.deleted && it.phone.isNotBlank() }.take(3).forEach { tech ->
                val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                    setTextViewText(android.R.id.text1, "AssetVault โทร: ${tech.name} (${tech.phone})")
                }
                val ds = Dataset.Builder()
                    .setValue(phoneFieldId, AutofillValue.forText(tech.phone), presentation)
                    .build()
                responseBuilder.addDataset(ds)
                datasetCount++
            }
        }

        if (datasetCount > 0) {
            callback.onSuccess(responseBuilder.build())
        } else {
            callback.onSuccess(null)
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // AssetVault intentionally manages card creation via OCR/in-app review for higher security.
        callback.onSuccess()
    }

    private fun traverseNode(node: AssistStructure.ViewNode, out: MutableMap<FieldRole, AutofillId>) {
        val afId = node.autofillId
        if (afId != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
            val hints = buildString {
                node.autofillHints?.forEach { append(it.lowercase()).append(' ') }
                node.hint?.let { append(it.lowercase()).append(' ') }
                node.idEntry?.let { append(it.lowercase()).append(' ') }
                node.contentDescription?.let { append(it.toString().lowercase()).append(' ') }
            }
            if (hints.isNotBlank()) {
                when {
                    listOf("creditcardnumber", "cardnumber", "card_number", "passport", "national", "citizen", "id_number", "idcard", "บัตรประชาชน", "พาสปอร์ต", "เลขบัตร", "ใบขับขี่").any { hints.contains(it) } ->
                        out.putIfAbsent(FieldRole.CARD_OR_ID_NUMBER, afId)

                    listOf("expiration", "expiry", "valid", "exp_date", "หมดอายุ").any { hints.contains(it) } ->
                        out.putIfAbsent(FieldRole.EXPIRY_DATE, afId)

                    listOf("personname", "fullname", "holder", "cardholder", "ชื่อ-นามสกุล", "ชื่อผู้ถือบัตร").any { hints.contains(it) } ->
                        out.putIfAbsent(FieldRole.HOLDER_NAME, afId)

                    listOf("plate", "license_plate", "ทะเบียนรถ", "เลขทะเบียน").any { hints.contains(it) } ->
                        out.putIfAbsent(FieldRole.VEHICLE_PLATE, afId)

                    listOf("phonenumber", "phone", "mobile", "เบอร์โทร").any { hints.contains(it) } ->
                        out.putIfAbsent(FieldRole.PHONE, afId)
                }
            }
        }
        for (i in 0 until node.childCount) {
            traverseNode(node.getChildAt(i), out)
        }
    }
}
