package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.example.domain.ExpensePaymentSummary
import com.example.domain.Formatters
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.DateSelectorField
import com.example.ui.components.KhataCard
import com.example.ui.components.NumericTextField
import com.example.ui.components.PaymentModeSelector
import com.example.ui.theme.HarvestGreen
import com.example.ui.theme.RoastedAmber
import com.example.ui.theme.TerracottaRed
import com.example.viewmodel.BusinessWorkspaceData
import com.example.viewmodel.RecentActivityItem

@Composable
fun EntriesScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    allActivity: List<RecentActivityItem>,
    expenseSummaries: List<ExpensePaymentSummary>,
    isOwner: Boolean,
    canWrite: Boolean,
    initialTypeFilter: String = "ALL",
    onRepeatPurchase: (PurchaseRecord) -> Unit,
    onRepeatSale: (SaleRecord) -> Unit,
    onEditPackingBatch: (PackingBatchRecord) -> Unit,
    onPayExpense: (
        expense: ExpenseRecord,
        existingPaidPaise: Long,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String
    ) -> Unit,
    onResolveLegacyExpense: (
        expense: ExpenseRecord,
        markAsPaid: Boolean,
        mode: PaymentMode,
        paymentDateMillis: Long
    ) -> Unit,
    onReverseEntry: (collectionName: String, docId: String, reason: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember(initialTypeFilter) { mutableStateOf(initialTypeFilter) }
    var selectedDateRange by remember { mutableStateOf("ALL") }
    var visibleCount by remember { mutableIntStateOf(40) }
    var selectedItem by remember { mutableStateOf<RecentActivityItem?>(null) }

    val expSummaryById = remember(expenseSummaries) {
        expenseSummaries.associateBy { it.expense.id }
    }

    val filtered = remember(allActivity, searchQuery, selectedType, selectedDateRange, expSummaryById) {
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
            val typeOk = when (selectedType) {
                "ALL" -> true
                "PAYMENT" -> item.type == "PAYMENT_IN" || item.type == "PAYMENT_OUT"
                "EXPENSE_DUE" -> {
                    if (item.type != "EXPENSE" || item.reversed) false
                    else {
                        val s = expSummaryById[item.id]
                        s != null && (s.resolvedStatus == ExpensePaymentStatus.UNPAID ||
                            s.resolvedStatus == ExpensePaymentStatus.PARTIALLY_PAID ||
                            s.resolvedStatus == ExpensePaymentStatus.LEGACY_REVIEW)
                    }
                }
                else -> item.type == selectedType
            }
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
            "EXPENSE_DUE" to "Unpaid / Review",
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
            expenseSummary = if (item.type == "EXPENSE") expSummaryById[item.id] else null,
            isOwner = isOwner,
            canWrite = canWrite,
            onShareSalePdf = { sale ->
                val biz = workspace.business ?: return@EntryDetailModal
                val retailer = workspace.retailers.firstOrNull { it.id == sale.retailerId }
                val pdf = ExportManager.generateSaleInvoicePdf(context, biz, sale, retailer)
                ExportManager.shareFile(context, pdf, "application/pdf", "Share Invoice ${sale.invoiceNumber}")
            },
            onRepeatPurchase = { selectedItem = null; onRepeatPurchase(it) },
            onRepeatSale = { selectedItem = null; onRepeatSale(it) },
            onEditPackingBatch = { selectedItem = null; onEditPackingBatch(it) },
            onPayExpense = { exp, existingPaid, amt, dt, mode, refNo, desc ->
                selectedItem = null
                onPayExpense(exp, existingPaid, amt, dt, mode, refNo, desc)
            },
            onResolveLegacyExpense = { exp, markAsPaid, mode, dt ->
                selectedItem = null
                onResolveLegacyExpense(exp, markAsPaid, mode, dt)
            },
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
    expenseSummary: ExpensePaymentSummary?,
    isOwner: Boolean,
    canWrite: Boolean,
    onShareSalePdf: (SaleRecord) -> Unit,
    onRepeatPurchase: (PurchaseRecord) -> Unit,
    onRepeatSale: (SaleRecord) -> Unit,
    onEditPackingBatch: (PackingBatchRecord) -> Unit,
    onPayExpense: (
        expense: ExpenseRecord,
        existingPaidPaise: Long,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String
    ) -> Unit,
    onResolveLegacyExpense: (
        expense: ExpenseRecord,
        markAsPaid: Boolean,
        mode: PaymentMode,
        paymentDateMillis: Long
    ) -> Unit,
    onReverse: (collectionName: String, docId: String, reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var showReverseConfirm by remember { mutableStateOf(false) }
    var reverseReason by remember { mutableStateOf("") }
    var showPayExpenseDialog by remember { mutableStateOf(false) }
    var showLegacyConfirmPaidDialog by remember { mutableStateOf(false) }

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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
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
                    Text("Supplier Bill Payable: ${Formatters.formatRupees(p.finalAmountPaise)}")
                    if (p.additionalCostPaise > 0L) {
                        val sepNote = if (p.additionalCostPaidSeparately) "paid separately (not in supplier payable)" else "included in supplier bill"
                        Text("Extra Cost: ${Formatters.formatRupees(p.additionalCostPaise)} ($sepNote)", style = MaterialTheme.typography.bodySmall)
                    }
                    if (p.billNumber.isNotBlank()) Text("Bill #: ${p.billNumber}")
                    if (p.notes.isNotBlank()) Text("Notes: ${p.notes}")
                }

                sale?.let { s ->
                    val isRaw = SaleType.fromRaw(s.saleType) == SaleType.RAW
                    Text("Invoice: ${s.invoiceNumber} (${if (isRaw) "Raw Mungfali Sale" else "Packed Products"})")
                    if (isRaw) {
                        Text("• Raw Weight: ${Formatters.formatWeight(s.rawQuantityGrams)} @ ${Formatters.formatRupees(s.rawRatePerKgPaise)}/kg")
                    } else {
                        s.items.forEach { li ->
                            Text("• ${li.productName} x ${li.packets} = ${Formatters.formatRupees(li.lineTotalPaise)}")
                        }
                    }
                    Text("COGS: ${Formatters.formatRupees(s.cogsPaise)} • Margin: ${Formatters.formatRupees(s.netSaleAmountPaise - s.cogsPaise)}")
                    if (s.notes.isNotBlank()) Text("Notes: ${s.notes}")
                }

                batch?.let { b ->
                    Text("Batch: ${b.batchCode}")
                    if (b.editedFromBatchId.isNotBlank()) {
                        Text("Edited replacement of previous batch", style = MaterialTheme.typography.labelSmall, color = RoastedAmber)
                    }
                    Text("Net Raw Consumed: ${Formatters.formatWeight(b.rawConsumedGrams)} → ${b.packetsProduced} pkts (${Formatters.formatWeight(b.finishedNetGrams)})")
                    if (b.recoverableUnusedRawGrams > 0L) {
                        Text("Recoverable Raw Returned: ${Formatters.formatWeight(b.recoverableUnusedRawGrams)}", color = HarvestGreen)
                    }
                    if (b.spillageLossGrams > 0L || b.otherLossGrams > 0L) {
                        Text("Losses: Spillage ${Formatters.formatWeight(b.spillageLossGrams)} • Other ${Formatters.formatWeight(b.otherLossGrams)}")
                    }
                    if (b.defectivePacketsTotal > 0L) {
                        Text("Defective Packets: ${b.defectivePacketsTotal}", color = RoastedAmber)
                    }
                    Text("Wastage: ${Formatters.formatWeight(b.wastageGrams)} • Variance: ${Formatters.formatWeight(b.varianceGrams)}")
                    if (b.varianceReason.isNotBlank()) {
                        Text("Variance Reason: ${b.varianceReason}", style = MaterialTheme.typography.bodySmall)
                    }
                    val variants = b.effectiveVariants()
                    if (variants.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 2.dp))
                        Text("Output Variants:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                        variants.forEach { v ->
                            Text(
                                "• ${v.productName}: ${v.packetsProduced} pkts (${Formatters.formatWeight(v.expectedRawGrams)}) @ ${Formatters.formatRupees(v.costPerPacketPaise, true)}/pkt",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text("Total Batch Cost: ${Formatters.formatRupees(b.totalBatchCostPaise)} (Avg ${Formatters.formatRupees(b.costPerPacketPaise, true)}/pkt)")
                    if (b.notes.isNotBlank()) Text("Notes: ${b.notes}")
                }

                payment?.let { p ->
                    val acct = PaymentAccount.fromRaw(p.account) ?: PaymentAccount.fromMode(PaymentMode.fromRaw(p.mode))
                    Text("Mode: ${p.mode.replace('_', ' ')} (${acct.name}) • Ref: ${p.referenceNumber.ifBlank { "—" }}")
                    if (p.notes.isNotBlank()) Text("Notes: ${p.notes}")
                }

                expense?.let { e ->
                    Text("Bucket: ${e.costBucket.replace('_', ' ')}")
                    Text(
                        if (e.includedInBatchCost) {
                            "P&L Treatment: Already in purchase/packing cost (excluded from P&L). Actual payments still reduce Cash/Bank."
                        } else {
                            "P&L Treatment: Deducted as operating/direct expense."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (e.partyName.isNotBlank()) Text("Payee / Vendor: ${e.partyName}")
                    if (e.description.isNotBlank()) Text("Notes: ${e.description}")

                    val summary = expenseSummary
                    if (summary != null) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        val statusColor = when (summary.resolvedStatus) {
                            ExpensePaymentStatus.PAID -> HarvestGreen
                            ExpensePaymentStatus.PARTIALLY_PAID -> RoastedAmber
                            ExpensePaymentStatus.UNPAID -> TerracottaRed
                            ExpensePaymentStatus.LEGACY_REVIEW -> RoastedAmber
                        }
                        Text(
                            "Payment Status: ${summary.resolvedStatus.name.replace('_', ' ')}",
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                        Text("Paid: ${Formatters.formatRupees(summary.paidAmountPaise)} • Outstanding: ${Formatters.formatRupees(summary.outstandingAmountPaise)}")

                        if (summary.resolvedStatus == ExpensePaymentStatus.LEGACY_REVIEW) {
                            Text(
                                "This expense was recorded before separate payment tracking. Please confirm whether it was already paid or is still unpaid.",
                                style = MaterialTheme.typography.bodySmall,
                                color = RoastedAmber
                            )
                            if (canWrite && !item.reversed) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { showLegacyConfirmPaidDialog = true },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Confirm Paid") }
                                    OutlinedButton(
                                        onClick = {
                                            onResolveLegacyExpense(e, false, PaymentMode.fromRaw(e.mode), e.dateMillis)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Mark Unpaid") }
                                }
                            }
                        } else {
                            if (summary.payments.isNotEmpty()) {
                                Text("Payment History:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                                summary.payments.forEach { pay ->
                                    val acct = PaymentAccount.fromRaw(pay.account) ?: PaymentAccount.fromMode(PaymentMode.fromRaw(pay.mode))
                                    val ref = if (pay.referenceNumber.isNotBlank()) " • Ref ${pay.referenceNumber}" else ""
                                    Text(
                                        "• ${Formatters.formatShortDate(pay.dateMillis)}: ${Formatters.formatRupees(pay.amountPaise)} via ${pay.mode.replace('_', ' ')} (${acct.name})$ref",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            if (summary.outstandingAmountPaise > 0L && canWrite && !item.reversed) {
                                Button(
                                    onClick = { showPayExpenseDialog = true },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("record_expense_payment_button")
                                ) {
                                    Text("Record Payment (Due ${Formatters.formatRupees(summary.outstandingAmountPaise)})")
                                }
                            }
                        }
                    }
                }

                if (item.reversed) {
                    Text("STATUS: REVERSED", color = TerracottaRed, fontWeight = FontWeight.Bold)
                }

                if (showReverseConfirm) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Delete ${item.title}? Its stock, party balance, cash/bank and reports will be recalculated. The original entry stays in the audit history.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = reverseReason,
                        onValueChange = { reverseReason = it },
                        label = { Text("Reason for deletion *") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onReverse(collectionName, item.id, reverseReason.trim()) },
                        enabled = reverseReason.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaRed),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Confirm Delete") }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (sale != null) {
                    TextButton(onClick = { onShareSalePdf(sale) }) { Text("PDF") }
                    TextButton(onClick = { onRepeatSale(sale) }) { Text("Repeat") }
                }
                if (purchase != null) {
                    TextButton(onClick = { onRepeatPurchase(purchase) }) { Text("Repeat") }
                }
                if (batch != null && isOwner && !item.reversed) {
                    TextButton(onClick = { onEditPackingBatch(batch) }) { Text("Edit Batch") }
                }
                if (isOwner && !item.reversed && !showReverseConfirm) {
                    TextButton(onClick = { showReverseConfirm = true }) {
                        Text("Delete", color = TerracottaRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )

    if (showPayExpenseDialog && expense != null && expenseSummary != null) {
        RecordExpensePaymentDialog(
            expense = expense,
            summary = expenseSummary,
            onDismiss = { showPayExpenseDialog = false },
            onSave = { amt, dt, mode, refNo, desc ->
                showPayExpenseDialog = false
                onPayExpense(expense, expenseSummary.paidAmountPaise, amt, dt, mode, refNo, desc)
            }
        )
    }

    if (showLegacyConfirmPaidDialog && expense != null) {
        var confirmMode by remember { mutableStateOf(PaymentMode.fromRaw(expense.mode)) }
        var confirmDate by remember { mutableStateOf(expense.dateMillis) }
        AlertDialog(
            onDismissRequest = { showLegacyConfirmPaidDialog = false },
            title = { Text("Confirm Legacy Expense Paid") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Amount: ${Formatters.formatRupees(expense.amountPaise)} (${expense.category})")
                    DateSelectorField(label = "Payment Date", dateMillis = confirmDate, onDateSelected = { confirmDate = it })
                    PaymentModeSelector(selected = confirmMode, onSelect = { confirmMode = it })
                }
            },
            confirmButton = {
                Button(onClick = {
                    showLegacyConfirmPaidDialog = false
                    onResolveLegacyExpense(expense, true, confirmMode, confirmDate)
                }) { Text("Confirm Paid") }
            },
            dismissButton = {
                TextButton(onClick = { showLegacyConfirmPaidDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RecordExpensePaymentDialog(
    expense: ExpenseRecord,
    summary: ExpensePaymentSummary,
    onDismiss: () -> Unit,
    onSave: (amountPaise: Long, dateMillis: Long, mode: PaymentMode, refNo: String, desc: String) -> Unit
) {
    var amtText by remember { mutableStateOf(Formatters.paiseToInputString(summary.outstandingAmountPaise)) }
    var payDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var mode by remember { mutableStateOf(PaymentMode.fromRaw(expense.mode)) }
    var refNo by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    val amtPaise = Formatters.parseRupeesToPaise(amtText) ?: 0L
    val account = PaymentAccount.fromMode(mode)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pay Expense — ${expense.category}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Total: ${Formatters.formatRupees(expense.amountPaise)} • Already Paid: ${Formatters.formatRupees(summary.paidAmountPaise)} • Due: ${Formatters.formatRupees(summary.outstandingAmountPaise)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumericTextField(
                        value = amtText,
                        onValueChange = { amtText = it },
                        label = "Payment Amount",
                        prefixText = "₹",
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { amtText = Formatters.paiseToInputString(summary.outstandingAmountPaise) }) {
                        Text("Full")
                    }
                }
                if (amtPaise > summary.outstandingAmountPaise) {
                    Text(
                        "Cannot exceed remaining due (${Formatters.formatRupees(summary.outstandingAmountPaise)})",
                        color = TerracottaRed,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                DateSelectorField(label = "Payment Date", dateMillis = payDateMillis, onDateSelected = { payDateMillis = it })
                PaymentModeSelector(selected = mode, onSelect = { mode = it })
                Text(
                    "Deducts from: ${account.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = refNo,
                    onValueChange = { refNo = it },
                    label = { Text("Ref / UPI / Cheque # (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(amtPaise, payDateMillis, mode, refNo.trim(), desc.trim()) },
                enabled = amtPaise in 1L..summary.outstandingAmountPaise
            ) { Text("Save Payment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
