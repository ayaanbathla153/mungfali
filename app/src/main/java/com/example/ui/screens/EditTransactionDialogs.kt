package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.domain.Formatters
import com.example.model.*
import com.example.ui.components.DateSelectorField
import com.example.ui.components.NumericTextField
import com.example.ui.components.PaymentModeSelector
import com.example.ui.components.SearchablePartySelector
import com.example.ui.theme.TerracottaRed
import com.example.viewmodel.BusinessWorkspaceData

@Composable
fun EditExpensePaymentDialog(
    expensePayment: ExpensePaymentRecord,
    parentExpense: ExpenseRecord,
    allExpensePayments: List<ExpensePaymentRecord>,
    onDismiss: () -> Unit,
    onSave: (
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        reason: String
    ) -> Unit
) {
    val otherPaid = remember(expensePayment, parentExpense, allExpensePayments) {
        allExpensePayments
            .filter { it.expenseId == parentExpense.id && it.id != expensePayment.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED }
            .sumOf { it.amountPaise }
    }
    val maxAllowed = maxOf(0L, parentExpense.amountPaise - otherPaid)

    var amtText by remember { mutableStateOf(Formatters.paiseToInputString(expensePayment.amountPaise)) }
    var payDateMillis by remember { mutableStateOf(expensePayment.dateMillis) }
    var mode by remember { mutableStateOf(PaymentMode.fromRaw(expensePayment.mode)) }
    var refNo by remember { mutableStateOf(expensePayment.referenceNumber) }
    var desc by remember { mutableStateOf(expensePayment.description) }
    var editReason by remember { mutableStateOf("") }

    val amtPaise = Formatters.parseRupeesToPaise(amtText) ?: 0L
    val account = PaymentAccount.fromMode(mode)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Expense Payment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${parentExpense.category} • Total Bill: ${Formatters.formatRupees(parentExpense.amountPaise)} • Max Allowed: ${Formatters.formatRupees(maxAllowed)}",
                    style = MaterialTheme.typography.bodySmall
                )
                NumericTextField(
                    value = amtText,
                    onValueChange = { amtText = it },
                    label = "Payment Amount",
                    prefixText = "₹",
                    modifier = Modifier.fillMaxWidth()
                )
                if (amtPaise > maxAllowed) {
                    Text(
                        "Cannot exceed remaining bill balance (${Formatters.formatRupees(maxAllowed)})",
                        color = TerracottaRed,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                DateSelectorField(label = "Payment Date", dateMillis = payDateMillis, onDateSelected = { payDateMillis = it })
                PaymentModeSelector(selected = mode, onSelect = { mode = it })
                Text("Account: ${account.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    label = { Text("Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(amtPaise, payDateMillis, mode, refNo.trim(), desc.trim(), editReason.trim()) },
                enabled = amtPaise in 1L..maxAllowed && editReason.trim().length >= 3
            ) { Text("Update Payment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditReturnDialog(
    returnRecord: ReturnRecord,
    workspace: BusinessWorkspaceData,
    onDismiss: () -> Unit,
    onSave: (
        party: PartyRecord,
        linkedRecordId: String,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGrams: Long,
        packets: Long,
        amountPaise: Long,
        returnReason: String,
        editReason: String
    ) -> Unit
) {
    val returnType = ReturnType.fromRaw(returnRecord.returnType)
    val parties = if (returnType == ReturnType.PURCHASE_RETURN) workspace.suppliers else workspace.retailers
    var selectedPartyId by remember { mutableStateOf(returnRecord.partyId) }
    val selectedParty = parties.firstOrNull { it.id == selectedPartyId }
    var selectedProductId by remember { mutableStateOf(returnRecord.productId) }
    val selectedProduct = workspace.products.firstOrNull { it.id == selectedProductId }

    var dateMillis by remember { mutableStateOf(returnRecord.dateMillis) }
    var qtyKgText by remember {
        mutableStateOf(if (returnRecord.quantityGrams > 0L) (returnRecord.quantityGrams / 1000.0).toString() else "")
    }
    var packetsText by remember {
        mutableStateOf(if (returnRecord.packets > 0L) returnRecord.packets.toString() else "")
    }
    var amountText by remember { mutableStateOf(Formatters.paiseToInputString(returnRecord.amountPaise)) }
    var returnReason by remember { mutableStateOf(returnRecord.reason) }
    var editReason by remember { mutableStateOf("") }

    val amountPaise = Formatters.parseRupeesToPaise(amountText) ?: 0L
    val qtyGrams = if (returnType == ReturnType.SALE_RETURN) {
        (packetsText.toLongOrNull() ?: 0L) * (selectedProduct?.packetWeightGrams ?: 0L)
    } else {
        Formatters.parseWeightToGrams(qtyKgText, WeightUnit.KG) ?: 0L
    }
    val packets = if (returnType == ReturnType.SALE_RETURN) (packetsText.toLongOrNull() ?: 0L) else 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${returnType.name.replace('_', ' ')}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchablePartySelector(
                    label = if (returnType == ReturnType.PURCHASE_RETURN) "Supplier" else "Retailer",
                    parties = parties,
                    selectedParty = selectedParty,
                    onSelect = { selectedPartyId = it.id },
                    onQuickAddClick = {}
                )
                DateSelectorField(label = "Return Date", dateMillis = dateMillis, onDateSelected = { dateMillis = it })
                if (returnType == ReturnType.SALE_RETURN) {
                    Text("Product", style = MaterialTheme.typography.labelMedium)
                    workspace.products.filter { it.active || it.id == selectedProductId }.forEach { prod ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedProductId == prod.id, onClick = { selectedProductId = prod.id })
                            Text(prod.name)
                        }
                    }
                    NumericTextField(
                        value = packetsText,
                        onValueChange = { packetsText = it },
                        label = "Packets Returned",
                        allowDecimal = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    NumericTextField(
                        value = qtyKgText,
                        onValueChange = { qtyKgText = it },
                        label = "Weight Returned (kg)",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                NumericTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Return Value",
                    prefixText = "₹",
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = returnReason,
                    onValueChange = { returnReason = it },
                    label = { Text("Return Reason *") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val party = selectedParty ?: return@Button
                    onSave(
                        party,
                        returnRecord.linkedRecordId,
                        if (returnType == ReturnType.SALE_RETURN) selectedProduct else null,
                        dateMillis,
                        qtyGrams,
                        packets,
                        amountPaise,
                        returnReason.trim(),
                        editReason.trim()
                    )
                },
                enabled = selectedParty != null &&
                    amountPaise > 0L &&
                    returnReason.trim().isNotEmpty() &&
                    editReason.trim().length >= 3 &&
                    (returnType != ReturnType.SALE_RETURN || (selectedProduct != null && packets > 0L)) &&
                    (returnType == ReturnType.SALE_RETURN || qtyGrams > 0L)
            ) { Text("Update Return") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditStockAdjustmentDialog(
    movement: InventoryMovementRecord,
    workspace: BusinessWorkspaceData,
    onDismiss: () -> Unit,
    onSave: (
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        adjustmentReason: String,
        editReason: String
    ) -> Unit
) {
    val stockType = StockType.fromRaw(movement.stockType)
    val product = workspace.products.firstOrNull { it.id == movement.productId }
    var dateMillis by remember { mutableStateOf(movement.dateMillis) }
    var isIncrease by remember {
        mutableStateOf(
            if (stockType == StockType.RAW) movement.quantityGramsDelta >= 0L else movement.packetsDelta >= 0L
        )
    }
    var qtyText by remember {
        mutableStateOf(
            if (stockType == StockType.RAW) {
                (kotlin.math.abs(movement.quantityGramsDelta) / 1000.0).toString()
            } else {
                kotlin.math.abs(movement.packetsDelta).toString()
            }
        )
    }
    var costText by remember { mutableStateOf(Formatters.paiseToInputString(kotlin.math.abs(movement.costPaise))) }
    var adjReason by remember { mutableStateOf(movement.reason) }
    var editReason by remember { mutableStateOf("") }

    val absGrams = if (stockType == StockType.RAW) (Formatters.parseWeightToGrams(qtyText, WeightUnit.KG) ?: 0L) else 0L
    val absPackets = if (stockType != StockType.RAW) (qtyText.toLongOrNull() ?: 0L) else 0L
    val absCost = Formatters.parseRupeesToPaise(costText) ?: 0L
    val sign = if (isIncrease) 1L else -1L
    val gramsDelta = if (stockType == StockType.RAW) sign * absGrams else sign * absPackets * (product?.packetWeightGrams ?: 0L)
    val packetsDelta = if (stockType != StockType.RAW) sign * absPackets else 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Stock Adjustment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${stockType.name} • ${product?.name ?: "Raw Mungfali"}", style = MaterialTheme.typography.titleSmall)
                DateSelectorField(label = "Date", dateMillis = dateMillis, onDateSelected = { dateMillis = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = isIncrease, onClick = { isIncrease = true }, label = { Text("+ Increase") })
                    FilterChip(selected = !isIncrease, onClick = { isIncrease = false }, label = { Text("- Decrease") })
                }
                NumericTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = if (stockType == StockType.RAW) "Quantity (kg)" else "Packets",
                    allowDecimal = stockType == StockType.RAW,
                    modifier = Modifier.fillMaxWidth()
                )
                NumericTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    label = "Valuation Impact (₹)",
                    prefixText = "₹",
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = adjReason,
                    onValueChange = { adjReason = it },
                    label = { Text("Adjustment Reason *") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(stockType, product, dateMillis, gramsDelta, packetsDelta, sign * absCost, adjReason.trim(), editReason.trim())
                },
                enabled = (gramsDelta != 0L || packetsDelta != 0L) && adjReason.trim().length >= 3 && editReason.trim().length >= 3
            ) { Text("Update Adjustment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditCashFlowDialog(
    cashFlow: CashFlowRecord,
    onDismiss: () -> Unit,
    onSave: (
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        editReason: String
    ) -> Unit
) {
    var flowType by remember { mutableStateOf(CashFlowType.fromRaw(cashFlow.flowType)) }
    var account by remember { mutableStateOf(if (cashFlow.account == "BANK") "BANK" else "CASH") }
    var dateMillis by remember { mutableStateOf(cashFlow.dateMillis) }
    var amountText by remember { mutableStateOf(Formatters.paiseToInputString(cashFlow.amountPaise)) }
    var notes by remember { mutableStateOf(cashFlow.notes) }
    var editReason by remember { mutableStateOf("") }

    val amountPaise = Formatters.parseRupeesToPaise(amountText) ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Cash / Bank Entry") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Type", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = flowType == CashFlowType.CAPITAL_IN,
                        onClick = { flowType = CashFlowType.CAPITAL_IN },
                        label = { Text("Capital In") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = flowType == CashFlowType.OWNER_WITHDRAWAL,
                        onClick = { flowType = CashFlowType.OWNER_WITHDRAWAL },
                        label = { Text("Withdrawal") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = flowType == CashFlowType.CASH_TO_BANK,
                        onClick = { flowType = CashFlowType.CASH_TO_BANK; account = "CASH" },
                        label = { Text("Cash → Bank") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = flowType == CashFlowType.BANK_TO_CASH,
                        onClick = { flowType = CashFlowType.BANK_TO_CASH; account = "BANK" },
                        label = { Text("Bank → Cash") },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (flowType == CashFlowType.CAPITAL_IN || flowType == CashFlowType.OWNER_WITHDRAWAL) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = account == "CASH", onClick = { account = "CASH" }, label = { Text("Cash Drawer") })
                        FilterChip(selected = account == "BANK", onClick = { account = "BANK" }, label = { Text("Bank") })
                    }
                }
                DateSelectorField(label = "Date", dateMillis = dateMillis, onDateSelected = { dateMillis = it })
                NumericTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Amount",
                    prefixText = "₹",
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(flowType, account, dateMillis, amountPaise, notes.trim(), editReason.trim()) },
                enabled = amountPaise > 0L && editReason.trim().length >= 3
            ) { Text("Update Entry") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
