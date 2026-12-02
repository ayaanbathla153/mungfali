package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ExportManager
import com.example.domain.Formatters
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.KhataCard
import com.example.ui.theme.TerracottaRed
import com.example.viewmodel.BusinessWorkspaceData
import com.example.viewmodel.RecentActivityItem

@Composable
fun EntriesScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    allActivity: List<RecentActivityItem>,
    isOwner: Boolean,
    initialFocusSearch: Boolean = false,
    onRepeatPurchase: (PurchaseRecord) -> Unit,
    onRepeatSale: (SaleRecord) -> Unit,
    onReverseEntry: (collectionName: String, docId: String, reason: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("ALL") }
    var selectedDateRange by remember { mutableStateOf("ALL") }
    var visibleCount by remember { mutableIntStateOf(40) }
    var selectedItem by remember { mutableStateOf<RecentActivityItem?>(null) }

    val filtered = remember(allActivity, searchQuery, selectedType, selectedDateRange) {
        val q = searchQuery.trim().lowercase()
        val now = System.currentTimeMillis()
        val minMillis = when (selectedDateRange) {
            "TODAY" -> Formatters.startOfTodayMillis(now)
            "YESTERDAY" -> Formatters.daysAgoStartMillis(1, now)
            "WEEK" -> Formatters.daysAgoStartMillis(7, now)
            "MONTH" -> Formatters.startOfMonthMillis(now)
            else -> 0L
        }
        val maxMillis = if (selectedDateRange == "YESTERDAY") {
            Formatters.startOfTodayMillis(now) - 1L
        } else Long.MAX_VALUE

        allActivity.filter { item ->
            val typeOk = selectedType == "ALL" || item.type == selectedType ||
                (selectedType == "PAYMENT" && (item.type == "PAYMENT_IN" || item.type == "PAYMENT_OUT"))
            val dateOk = item.dateMillis in minMillis..maxMillis
            val queryOk = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.subtitle.lowercase().contains(q) ||
                item.amountDisplay.lowercase().contains(q) ||
                item.operatorName.lowercase().contains(q) ||
                Formatters.formatFullDate(item.dateMillis).lowercase().contains(q)
            typeOk && dateOk && queryOk
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search party, invoice #, amount, date...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                { IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") } }
            } else null,
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("entries_search_input")
        )

        Spacer(Modifier.height(8.dp))
        val typeChips = listOf(
            "ALL" to "All",
            "PURCHASE" to strings.purchase,
            "SALE" to strings.sale,
            "PACKING" to strings.packing,
            "PAYMENT" to strings.payment,
            "EXPENSE" to strings.expense,
            "RETURN" to "Returns"
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(typeChips) { (code, label) ->
                FilterChip(selected = selectedType == code, onClick = { selectedType = code }, label = { Text(label) })
            }
        }

        val dateChips = listOf("ALL" to "All Dates", "TODAY" to "Today", "YESTERDAY" to "Yesterday", "WEEK" to "7 Days", "MONTH" to "This Month")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(dateChips) { (code, label) ->
                FilterChip(selected = selectedDateRange == code, onClick = { selectedDateRange = code }, label = { Text(label) })
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            "${filtered.size} entries",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    KhataCard(Modifier.fillMaxWidth()) {
                        Text("No matching entries found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(filtered.take(visibleCount), key = { "${it.type}_${it.id}" }) { item ->
                    ActivityRowCard(item = item, onClick = { selectedItem = item })
                }
                if (filtered.size > visibleCount) {
                    item {
                        OutlinedButton(
                            onClick = { visibleCount += 40 },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Load More (${filtered.size - visibleCount} remaining)") }
                    }
                }
            }
        }
    }

    selectedItem?.let { item ->
        EntryDetailModal(
            item = item,
            workspace = workspace,
            isOwner = isOwner,
            onShareSalePdf = { sale ->
                val biz = workspace.business ?: return@EntryDetailModal
                val retailer = workspace.retailers.firstOrNull { it.id == sale.retailerId }
                val pdf = ExportManager.generateSaleInvoicePdf(context, biz, sale, retailer)
                ExportManager.shareFile(context, pdf, "application/pdf", "Share Invoice ${sale.invoiceNumber}")
            },
            onRepeatPurchase = { selectedItem = null; onRepeatPurchase(it) },
            onRepeatSale = { selectedItem = null; onRepeatSale(it) },
            onReverse = { col, id, reason ->
                selectedItem = null
                onReverseEntry(col, id, reason)
            },
            onDismiss = { selectedItem = null }
        )
    }
}

@Composable
fun EntryDetailModal(
    item: RecentActivityItem,
    workspace: BusinessWorkspaceData,
    isOwner: Boolean,
    onShareSalePdf: (SaleRecord) -> Unit,
    onRepeatPurchase: (PurchaseRecord) -> Unit,
    onRepeatSale: (SaleRecord) -> Unit,
    onReverse: (collectionName: String, docId: String, reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var showReverseConfirm by remember { mutableStateOf(false) }
    var reverseReason by remember { mutableStateOf("") }

    val collectionName = when (item.type) {
        "PURCHASE" -> "purchases"
        "SALE" -> "sales"
        "PACKING" -> "packingBatches"
        "PAYMENT_IN", "PAYMENT_OUT" -> "payments"
        "EXPENSE" -> "expenses"
        else -> "returns"
    }

    val purchase = if (item.type == "PURCHASE") workspace.purchases.firstOrNull { it.id == item.id } else null
    val sale = if (item.type == "SALE") workspace.sales.firstOrNull { it.id == item.id } else null
    val batch = if (item.type == "PACKING") workspace.packingBatches.firstOrNull { it.id == item.id } else null
    val payment = if (item.type == "PAYMENT_IN" || item.type == "PAYMENT_OUT") workspace.payments.firstOrNull { it.id == item.id } else null
    val expense = if (item.type == "EXPENSE") workspace.expenses.firstOrNull { it.id == item.id } else null
    val syncEv = workspace.syncQueue.firstOrNull { it.entityId == item.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${item.type.replace('_', ' ')} Detail", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Text("Date: ${Formatters.formatFullDate(item.dateMillis)}")
                Text("Amount: ${item.amountDisplay}", fontWeight = FontWeight.Bold)
                Text("Entered by: ${item.operatorName}")
                syncEv?.let {
                    Text("Sheets Sync: ${it.syncStatus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                HorizontalDivider(Modifier.padding(vertical = 4.dp))

                purchase?.let { p ->
                    Text("Accepted: ${Formatters.formatWeight(p.acceptedGrams)} (Ded: ${Formatters.formatWeight(p.deductionGrams)})")
                    Text("Rate: ${Formatters.formatRupees(p.ratePerKgPaise)}/kg • Landed: ${Formatters.formatRupees(p.landedCostPaise)}")
                    if (p.billNumber.isNotBlank()) Text("Bill #: ${p.billNumber}")
                    if (p.notes.isNotBlank()) Text("Notes: ${p.notes}")
                }
                sale?.let { s ->
                    Text("Invoice: ${s.invoiceNumber}")
                    s.items.forEach { li ->
                        Text("• ${li.productName} x ${li.packets} = ${Formatters.formatRupees(li.lineTotalPaise)}")
                    }
                    Text("COGS: ${Formatters.formatRupees(s.cogsPaise)} • Margin: ${Formatters.formatRupees(s.netSaleAmountPaise - s.cogsPaise)}")
                    if (s.notes.isNotBlank()) Text("Notes: ${s.notes}")
                }
                batch?.let { b ->
                    Text("Batch: ${b.batchCode}")
                    Text("Raw: ${Formatters.formatWeight(b.rawConsumedGrams)} → ${b.packetsProduced} pkts (${Formatters.formatWeight(b.finishedNetGrams)})")
                    Text("Wastage: ${Formatters.formatWeight(b.wastageGrams)} • Cost/pkt: ${Formatters.formatRupees(b.costPerPacketPaise, true)}")
                }
                payment?.let { p ->
                    Text("Mode: ${p.mode} • Ref: ${p.referenceNumber.ifBlank { "—" }}")
                    if (p.notes.isNotBlank()) Text("Notes: ${p.notes}")
                }
                expense?.let { e ->
                    Text("Bucket: ${e.costBucket} • In Batch Cost: ${if (e.includedInBatchCost) "Yes" else "No"}")
                    if (e.description.isNotBlank()) Text("Notes: ${e.description}")
                }

                if (item.reversed) {
                    Text("STATUS: REVERSED", color = TerracottaRed, fontWeight = FontWeight.Bold)
                }

                if (showReverseConfirm) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = reverseReason,
                        onValueChange = { reverseReason = it },
                        label = { Text("Reason for reversal *") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onReverse(collectionName, item.id, reverseReason.trim()) },
                        enabled = reverseReason.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaRed),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Confirm Reversal") }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sale != null) {
                    TextButton(onClick = { onShareSalePdf(sale) }) { Text("PDF Invoice") }
                    TextButton(onClick = { onRepeatSale(sale) }) { Text("Repeat") }
                }
                if (purchase != null) {
                    TextButton(onClick = { onRepeatPurchase(purchase) }) { Text("Repeat") }
                }
                if (isOwner && !item.reversed && !showReverseConfirm) {
                    TextButton(onClick = { showReverseConfirm = true }) {
                        Text("Reverse", color = TerracottaRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}
