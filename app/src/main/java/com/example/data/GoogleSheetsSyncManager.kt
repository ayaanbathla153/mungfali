package com.example.data

import com.example.model.SyncQueueEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class SheetSyncDispatchResult(
    val succeeded: Boolean,
    val errorMessage: String = ""
)

/**
 * Sends idempotent row-upsert payloads (keyed by Firestore document ID) to a user-configured
 * Google Apps Script Web App or Cloud Function endpoint that mirrors Firestore records to the
 * master 18-tab Google Spreadsheet. Zero Google service-account private keys are stored in the app.
 */
class GoogleSheetsSyncManager(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun jsonQuote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    suspend fun dispatchSyncEvent(
        webhookUrl: String,
        spreadsheetId: String,
        event: SyncQueueEvent
    ): SheetSyncDispatchResult = withContext(Dispatchers.IO) {
        val trimmedUrl = webhookUrl.trim()
        if (trimmedUrl.isEmpty()) {
            return@withContext SheetSyncDispatchResult(
                succeeded = false,
                errorMessage = "Google Sheets sync URL not configured in Settings."
            )
        }
        if (!trimmedUrl.startsWith("https://")) {
            return@withContext SheetSyncDispatchResult(
                succeeded = false,
                errorMessage = "Webhook URL must start with https://"
            )
        }

        val bodyJson = buildString {
            append('{')
            append("\"action\":\"upsert\",")
            append("\"spreadsheetId\":").append(jsonQuote(spreadsheetId)).append(',')
            append("\"businessId\":").append(jsonQuote(event.businessId)).append(',')
            append("\"tabName\":").append(jsonQuote(event.tabName)).append(',')
            append("\"rowId\":").append(jsonQuote(event.entityId)).append(',')
            append("\"entityType\":").append(jsonQuote(event.entityType)).append(',')
            append("\"eventId\":").append(jsonQuote(event.id)).append(',')
            append("\"deviceId\":").append(jsonQuote(event.deviceId)).append(',')
            append("\"payloadSummary\":").append(jsonQuote(event.payloadSummary)).append(',')
            append("\"sentAtMillis\":").append(System.currentTimeMillis())
            append('}')
        }

        val request = Request.Builder()
            .url(trimmedUrl)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    SheetSyncDispatchResult(succeeded = true)
                } else {
                    SheetSyncDispatchResult(
                        succeeded = false,
                        errorMessage = "HTTP ${response.code}: ${response.message}"
                    )
                }
            }
        } catch (e: Exception) {
            SheetSyncDispatchResult(
                succeeded = false,
                errorMessage = e.localizedMessage ?: "Network error while syncing to Google Sheets"
            )
        }
    }

    companion object {
        val ALL_SHEET_TABS = listOf(
            "Dashboard", "Suppliers", "Retailers", "Purchases", "Purchase Payments",
            "Packing Batches", "Products", "Sales", "Sale Items", "Retailer Payments",
            "Expenses", "Inventory Movements", "Purchase Returns", "Sales Returns",
            "Season Summary", "Supplier Ledgers", "Retailer Ledgers", "Activity Log"
        )

        /**
         * Returns a clean, ready-to-paste Google Apps Script for the business owner's master
         * Google Spreadsheet. Uses rowId (Firestore doc ID) in column A for strict idempotency
         * so retries never create duplicate rows.
         */
        fun getAppsScriptSetupTemplate(): String = """
function doPost(e) {
  var data = JSON.parse(e.postData.contents);
  var ss = data.spreadsheetId ? SpreadsheetApp.openById(data.spreadsheetId) : SpreadsheetApp.getActiveSpreadsheet();
  var sheet = ss.getSheetByName(data.tabName) || ss.insertSheet(data.tabName);
  if (sheet.getLastRow() === 0) {
    sheet.appendRow(["Record ID", "Entity Type", "Business ID", "Device ID", "Summary / JSON", "Updated At"]);
  }
  var rowId = String(data.rowId || "");
  var ids = sheet.getRange(1, 1, sheet.getLastRow(), 1).getValues().map(function(r){ return String(r[0]); });
  var rowIndex = ids.indexOf(rowId);
  var rowValues = [rowId, data.entityType, data.businessId, data.deviceId, data.payloadSummary, new Date(data.sentAtMillis)];
  if (rowIndex > 0) {
    sheet.getRange(rowIndex + 1, 1, 1, rowValues.length).setValues([rowValues]);
  } else {
    sheet.appendRow(rowValues);
  }
  return ContentService.createTextOutput(JSON.stringify({ ok: true, rowId: rowId }))
    .setMimeType(ContentService.MimeType.JSON);
}
        """.trimIndent()
    }
}
