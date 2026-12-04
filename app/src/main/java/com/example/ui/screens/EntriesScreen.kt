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
    onEditPurchase: (PurchaseRecord) -> Unit = {},
    onRepeatSale: (SaleRecord) -> Unit,
    onEditSale: (SaleRecord) -> Unit = {},
    onEditExpense: (ExpenseRecord) -> Unit = {},
    onEditPayment: (PaymentRecord) -> Unit = {},
    onEditExpensePayment: (
        original: ExpensePaymentRecord,
        parentExpense: ExpenseRecord,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        reason: String
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onEditReturn: (
        original: ReturnRecord,
        party: PartyRecord,
        linkedRecordId: String,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGrams: Long,
        packets: Long,
        amountPaise: Long,
        returnReason: String,
        editReason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onEditStockAdjustment: (
        original: InventoryMovementRecord,
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        adjustmentReason: String,
        editReason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onEditCashFlow: (
        original: CashFlowRecord,
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        editReason: String
    ) -> Unit = { _, _, _, _, _, _, _ -> },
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
    onRestoreEntry: (collectionName: String, docId: String, reason: String) -> Unit = { _, _, _ -> },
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
            "EXPENSE_PAYMENT" to "Expense Payments",
            "RETURN" to "Returns",
            "STOCK_ADJUSTMENT" to "Stock Adj",
            "CASH_FLOW" to "Cash / Bank"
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
            onEditPurchase = { selectedItem = null; onEditPurchase(it) },
            onRepeatSale = { selectedItem = null; onRepeatSale(it) },
            onEditSale = { selectedItem = null; onEditSale(it) },
            onEditExpense = { selectedItem = null; onEditExpense(it) },
            onEditPayment = { selectedItem = null; onEditPayment(it) },
            onEditExpensePayment = { orig, exp, amt, dt, mode, refNo, desc, reason ->
                selectedItem = null
                onEditExpensePayment(orig, exp, amt, dt, mode, refNo, desc, reason)
            },
            onEditReturn = { orig, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason ->
                selectedItem = null
                onEditReturn(orig, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason)
            },
            onEditStockAdjustment = { orig, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason ->
                selectedItem = null
                onEditStockAdjustment(orig, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason)
            },
            onEditCashFlow = { orig, ft, acc, dt, amt, notes, editReason ->
                selectedItem = null
                onEditCashFlow(orig, ft, acc, dt, amt, notes, editReason)
            },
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
            onRestore = { col, id, reason ->
                selectedItem = null
                onRestoreEntry(col, id, reason)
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
    onEditPurchase: (PurchaseRecord) -> Unit = {},
    onRepeatSale: (SaleRecord) -> Unit,
    onEditSale: (SaleRecord) -> Unit = {},
    onEditExpense: (ExpenseRecord) -> Unit = {},
    onEditPayment: (PaymentRecord) -> Unit = {},
    onEditExpensePayment: (
        original: ExpensePaymentRecord,
        parentExpense: ExpenseRecord,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        reason: String
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onEditReturn: (
        original: ReturnRecord,
        party: PartyRecord,
        linkedRecordId: String,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGrams: Long,
        packets: Long,
        amountPaise: Long,
        returnReason: String,
        editReason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onEditStockAdjustment: (
        original: InventoryMovementRecord,
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        adjustmentReason: String,
        editReason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onEditCashFlow: (
        original: CashFlowRecord,
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        editReason: String
    ) -> Unit = { _, _, _, _, _, _, _ -> },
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
    onRestore: (collectionName: String, docId: String, reason: String) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit
) {
    var showReverseConfirm by remember { mutableStateOf(false) }
    var reverseReason by remember { mutableStateOf("") }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var restoreReason by remember { mutableStateOf("") }
    var showPayExpenseDialog by remember { mutableStateOf(false) }
    var showLegacyConfirmPaidDialog by remember { mutableStateOf(false) }
    var editingExpensePaymentTarget by remember { mutableStateOf<Pair<ExpensePaymentRecord, ExpenseRecord>?>(null) }
    var showEditReturnDialog by remember { mutableStateOf(false) }
    var showEditStockAdjDialog by remember { mutableStateOf(false) }
    var showEditCashFlowDialog by remember { mutableStateOf(false) }

    val collectionName = when (item.type) {
        "PURCHASE" -> "purchases"
        "SALE" -> "sales"
        "PACKING" -> "packingBatches"
        "PAYMENT_IN", "PAYMENT_OUT" -> "payments"
        "EXPENSE" -> "expenses"
        "EXPENSE_PAYMENT" -> "expensePayments"
        "STOCK_ADJUSTMENT" -> "inventoryMovements"
        "CASH_FLOW" -> "cashFlows"
        else -> "returns"
    }

    val purchase = if (item.type == "PURCHASE") workspace.purchases.firstOrNull { it.id == item.id } else null
    val sale = if (item.type == "SALE") workspace.sales.firstOrNull { it.id == item.id } else null
    val batch = if (item.type == "PACKING") workspace.packingBatches.firstOrNull { it.id == item.id } else null
    val payment = if (item.type == "PAYMENT_IN" || item.type == "PAYMENT_OUT") workspace.payments.firstOrNull { it.id == item.id } else null
    val expense = if (item.type == "EXPENSE") workspace.expenses.firstOrNull { it.id == item.id } else null
    val expensePayment = if (item.type == "EXPENSE_PAYMENT") workspace.expensePayments.firstOrNull { it.id == item.id } else null
    val parentExpenseForPayment = expensePayment?.let { ep -> workspace.expenses.firstOrNull { it.id == ep.expenseId } }
    val returnRecord = if (item.type == "RETURN") workspace.returns.firstOrNull { it.id == item.id } else null
    val stockAdjustment = if (item.type == "STOCK_ADJUSTMENT") workspace.movements.firstOrNull { it.id == item.id } else null
    val cashFlow = if (item.type == "CASH_FLOW") workspace.cashFlows.firstOrNull { it.id == item.id } else null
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "• ${Formatters.formatShortDate(pay.dateMillis)}: ${Formatters.formatRupees(pay.amountPaise)} via ${pay.mode.replace('_', ' ')} (${acct.name})$ref",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isOwner && !item.reversed) {
                                            TextButton(onClick = { editingExpensePaymentTarget = pay to e }) {
                                                Text("Edit")
                                            }
                                        }
                                    }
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

                expensePayment?.let { ep ->
                    val acct = PaymentAccount.fromRaw(ep.account) ?: PaymentAccount.fromMode(PaymentMode.fromRaw(ep.mode))
                    Text("Category: ${ep.expenseCategory}")
                    Text("Mode: ${ep.mode.replace('_', ' ')} (${acct.name}) • Ref: ${ep.referenceNumber.ifBlank { "—" }}")
                    if (ep.partyName.isNotBlank()) Text("Payee: ${ep.partyName}")
                    if (ep.description.isNotBlank()) Text("Notes: ${ep.description}")
                }

                returnRecord?.let { r ->
                    Text("Type: ${r.returnType.replace('_', ' ')}")
                    Text("Party: ${r.partyName}")
                    if (r.productName.isNotBlank()) Text("Product: ${r.productName}")
                    if (r.packets > 0L) Text("Packets: ${r.packets}")
                    if (r.quantityGrams > 0L) Text("Weight: ${Formatters.formatWeight(r.quantityGrams)}")
                    Text("Reason: ${r.reason}")
                }

                stockAdjustment?.let { adj ->
                    Text("Stock: ${adj.stockType} • ${adj.productName.ifBlank { "Raw Mungfali" }}")
                    Text("Delta: ${if (StockType.fromRaw(adj.stockType) == StockType.RAW) Formatters.formatWeight(adj.quantityGramsDelta) else "${adj.packetsDelta} pkts"}")
                    Text("Valuation Impact: ${Formatters.formatRupees(adj.costPaise)}")
                    Text("Reason: ${adj.reason}")
                }

                cashFlow?.let { cf ->
                    Text("Flow Type: ${cf.flowType.replace('_', ' ')}")
                    Text("Account: ${cf.account}")
                    if (cf.notes.isNotBlank()) Text("Notes: ${cf.notes}")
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
                        enabled = reverseReason.trim().length >= 3,
                        colors = ButtonDefaults.buttonColors(containerColor = TerracottaRed),
                        modifier = Modifier.fillMaxWidth().testTag("entry_detail_confirm_delete_button")
                    ) { Text("Confirm Delete") }
                }

                if (showRestoreConfirm) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Restore ${item.title}? Its stock, party balance, cash/bank and reports will be recalculated and a new correction version will be recorded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = restoreReason,
                        onValueChange = { restoreReason = it },
                        label = { Text("Reason for restore *") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onRestore(collectionName, item.id, restoreReason.trim()) },
                        enabled = restoreReason.trim().length >= 3,
                        colors = ButtonDefaults.buttonColors(containerColor = HarvestGreen),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Confirm Restore") }
                }
            }
        },
        confirmButton = {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (sale != null) {
                    TextButton(onClick = { onShareSalePdf(sale) }) { Text("PDF") }
                    TextButton(onClick = { onRepeatSale(sale) }) { Text("Repeat") }
                    if (isOwner && !item.reversed) {
                        TextButton(onClick = { onEditSale(sale) }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                    }
                }
                if (purchase != null) {
                    TextButton(onClick = { onRepeatPurchase(purchase) }) { Text("Repeat") }
                    if (isOwner && !item.reversed) {
                        TextButton(onClick = { onEditPurchase(purchase) }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                    }
                }
                if (expense != null && isOwner && !item.reversed) {
                    TextButton(onClick = { onEditExpense(expense) }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                }
                if (payment != null && isOwner && !item.reversed) {
                    TextButton(onClick = { onEditPayment(payment) }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                }
                if (expensePayment != null && parentExpenseForPayment != null && isOwner && !item.reversed) {
                    TextButton(onClick = { editingExpensePaymentTarget = expensePayment to parentExpenseForPayment }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                }
                if (returnRecord != null && isOwner && !item.reversed) {
                    TextButton(onClick = { showEditReturnDialog = true }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                }
                if (stockAdjustment != null && isOwner && !item.reversed) {
                    TextButton(onClick = { showEditStockAdjDialog = true }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                }
                if (cashFlow != null && isOwner && !item.reversed) {
                    TextButton(onClick = { showEditCashFlowDialog = true }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit") }
                }
                if (batch != null && isOwner && !item.reversed) {
                    TextButton(onClick = { onEditPackingBatch(batch) }, modifier = Modifier.testTag("entry_detail_edit_button")) { Text("Edit Batch") }
                }
                if (isOwner && !item.reversed && !showReverseConfirm) {
                    TextButton(onClick = { showReverseConfirm = true }, modifier = Modifier.testTag("entry_detail_delete_button")) {
                        Text("Delete", color = TerracottaRed)
                    }
                }
                if (isOwner && item.reversed && !showRestoreConfirm) {
                    TextButton(onClick = { showRestoreConfirm = true }, modifier = Modifier.testTag("entry_detail_restore_button")) {
                        Text("Restore", color = HarvestGreen)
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

    editingExpensePaymentTarget?.let { (epay, parentExp) ->
        EditExpensePaymentDialog(
            expensePayment = epay,
            parentExpense = parentExp,
            allExpensePayments = workspace.expensePayments,
            onDismiss = { editingExpensePaymentTarget = null },
            onSave = { amt, dt, mode, refNo, desc, reason ->
                editingExpensePaymentTarget = null
                onEditExpensePayment(epay, parentExp, amt, dt, mode, refNo, desc, reason)
            }
        )
    }

    if (showEditReturnDialog && returnRecord != null) {
        EditReturnDialog(
            returnRecord = returnRecord,
            workspace = workspace,
            onDismiss = { showEditReturnDialog = false },
            onSave = { party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason ->
                showEditReturnDialog = false
                onEditReturn(returnRecord, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason)
            }
        )
    }

    if (showEditStockAdjDialog && stockAdjustment != null) {
        EditStockAdjustmentDialog(
            movement = stockAdjustment,
            workspace = workspace,
            onDismiss = { showEditStockAdjDialog = false },
            onSave = { st, prod, dt, gDelta, pDelta, cost, adjReason, editReason ->
                showEditStockAdjDialog = false
                onEditStockAdjustment(stockAdjustment, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason)
            }
        )
    }

    if (showEditCashFlowDialog && cashFlow != null) {
        EditCashFlowDialog(
            cashFlow = cashFlow,
            onDismiss = { showEditCashFlowDialog = false },
            onSave = { ft, acc, dt, amt, notes, editReason ->
                showEditCashFlowDialog = false
                onEditCashFlow(cashFlow, ft, acc, dt, amt, notes, editReason)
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
