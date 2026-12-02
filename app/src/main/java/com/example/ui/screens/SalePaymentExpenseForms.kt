package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AccountingEngine
import com.example.domain.FinishedProductStock
import com.example.domain.Formatters
import com.example.domain.SaleCalcResult
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.theme.HarvestGreen
import com.example.ui.theme.NumericBodyStyle
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.TerracottaRed
import com.example.viewmodel.BusinessWorkspaceData

private data class DraftSaleLine(
    val uid: Int,
    val productId: String,
    val packetsText: String,
    val rateText: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaleFormScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    finishedStock: List<FinishedProductStock>,
    initialRetailerId: String? = null,
    repeatFrom: SaleRecord? = null,
    isOwner: Boolean,
    isBusy: Boolean,
    onQuickAddRetailer: (name: String, phone: String, onCreated: (String) -> Unit) -> Unit,
    onSave: (
        retailer: PartyRecord,
        dateMillis: Long,
        items: List<SaleLineItem>,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String
    ) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val biz = workspace.business ?: return
    val activeProducts = workspace.products.filter { it.active }
    val stockByProduct = remember(finishedStock) { finishedStock.associateBy { it.product.id } }

    var selectedRetailerId by remember { mutableStateOf(repeatFrom?.retailerId ?: initialRetailerId ?: "") }
    val selectedRetailer = workspace.retailers.firstOrNull { it.id == selectedRetailerId }
    var dateMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    var nextLineUid by remember { mutableIntStateOf(10) }
    var lines by remember {
        mutableStateOf(
            if (repeatFrom != null && repeatFrom.items.isNotEmpty()) {
                repeatFrom.items.mapIndexed { idx, it ->
                    DraftSaleLine(idx + 1, it.productId, it.packets.toString(), Formatters.paiseToInputString(it.ratePerPacketPaise))
                }
            } else {
                val firstProd = activeProducts.firstOrNull()
                listOf(
                    DraftSaleLine(
                        uid = 1,
                        productId = firstProd?.id ?: "",
                        packetsText = "",
                        rateText = firstProd?.defaultSellingRatePaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: ""
                    )
                )
            }
        )
    }

    var discountText by remember { mutableStateOf("") }
    var deliveryText by remember { mutableStateOf("") }
    var applyGst by remember { mutableStateOf(biz.gstEnabled) }
    var receivedNowText by remember { mutableStateOf("") }
    var paymentMode by remember { mutableStateOf(PaymentMode.CASH) }
    var notes by remember { mutableStateOf(repeatFrom?.notes ?: "") }
    var showQuickAdd by remember { mutableStateOf(false) }
    var showNegStockDialog by remember { mutableStateOf(false) }

    val saleItems = remember(lines, activeProducts) {
        lines.mapNotNull { line ->
            val prod = activeProducts.firstOrNull { it.id == line.productId } ?: return@mapNotNull null
            val pkts = line.packetsText.toLongOrNull() ?: 0L
            val rate = Formatters.parseRupeesToPaise(line.rateText) ?: 0L
            if (pkts <= 0L) null else SaleLineItem(
                productId = prod.id,
                productName = prod.name,
                packetWeightGrams = prod.packetWeightGrams,
                packets = pkts,
                ratePerPacketPaise = rate,
                lineTotalPaise = pkts * rate
            )
        }
    }

    val insufficientProducts = remember(saleItems, stockByProduct) {
        saleItems.groupBy { it.productId }.mapNotNull { (pid, grouped) ->
            val needed = grouped.sumOf { it.packets }
            val avail = stockByProduct[pid]?.availablePackets ?: 0L
            if (needed > avail) "${grouped.first().productName}: need $needed, have $avail" else null
        }
    }

    val discountPaise = Formatters.parseRupeesToPaise(discountText) ?: 0L
    val deliveryPaise = Formatters.parseRupeesToPaise(deliveryText) ?: 0L
    val receivedPaise = Formatters.parseRupeesToPaise(receivedNowText) ?: 0L

    val calc = remember(saleItems, discountPaise, deliveryPaise, applyGst, biz.defaultGstBasisPoints, receivedPaise) {
        AccountingEngine.calculateSale(saleItems, discountPaise, deliveryPaise, applyGst, biz.defaultGstBasisPoints, receivedPaise)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.addSale, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("sale_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SearchablePartySelector(
                label = "Retailer",
                parties = workspace.retailers,
                selectedParty = selectedRetailer,
                onSelect = { selectedRetailerId = it.id },
                onQuickAddClick = { showQuickAdd = true },
                testTag = "sale_retailer_selector"
            )

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            // Multi-item Product Lines
            lines.forEachIndexed { idx, line ->
                val prod = activeProducts.firstOrNull { it.id == line.productId }
                val avail = stockByProduct[line.productId]?.availablePackets ?: 0L
                KhataCard(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Item ${idx + 1} • Stock: $avail pkts", style = MaterialTheme.typography.labelLarge)
                        if (lines.size > 1) {
                            IconButton(onClick = { lines = lines.filterNot { it.uid == line.uid } }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove item", tint = TerracottaRed)
                            }
                        }
                    }
                    FlowRowProducts(
                        products = activeProducts,
                        selectedId = line.productId,
                        onSelect = { chosen ->
                            lines = lines.map {
                                if (it.uid == line.uid) it.copy(
                                    productId = chosen.id,
                                    rateText = if (chosen.defaultSellingRatePaise > 0L) Formatters.paiseToInputString(chosen.defaultSellingRatePaise) else it.rateText
                                ) else it
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumericTextField(
                            value = line.packetsText,
                            onValueChange = { v -> lines = lines.map { if (it.uid == line.uid) it.copy(packetsText = v) else it } },
                            label = "Packets",
                            allowDecimal = false,
                            enableVoice = true,
                            testTag = "sale_packets_input_$idx",
                            modifier = Modifier.weight(1f)
                        )
                        NumericTextField(
                            value = line.rateText,
                            onValueChange = { v -> lines = lines.map { if (it.uid == line.uid) it.copy(rateText = v) else it } },
                            label = "Rate / pkt",
                            prefixText = "₹",
                            enableVoice = true,
                            testTag = "sale_rate_input_$idx",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val pkts = line.packetsText.toLongOrNull() ?: 0L
                    val rate = Formatters.parseRupeesToPaise(line.rateText) ?: 0L
                    if (pkts > 0L && prod != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Line Total: ${Formatters.formatRupees(pkts * rate)} (${Formatters.formatWeight(pkts * prod.packetWeightGrams)})",
                            style = NumericBodyStyle,
                            color = HarvestGreen
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    val nextProd = activeProducts.firstOrNull()
                    lines = lines + DraftSaleLine(
                        uid = nextLineUid++,
                        productId = nextProd?.id ?: "",
                        packetsText = "",
                        rateText = nextProd?.defaultSellingRatePaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: ""
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add Another Product")
            }

            if (insufficientProducts.isNotEmpty()) {
                KhataCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Text("Insufficient Finished Stock", fontWeight = FontWeight.Bold, color = TerracottaRed)
                    insufficientProducts.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TerracottaRed) }
                    if (!biz.allowNegativeStockOverride) {
                        Text(
                            "Enable Negative Stock Override in Settings (Owner) or pack more packets first.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TerracottaRed
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumericTextField(value = discountText, onValueChange = { discountText = it }, label = "Discount", prefixText = "₹", modifier = Modifier.weight(1f))
                NumericTextField(value = deliveryText, onValueChange = { deliveryText = it }, label = "Delivery", prefixText = "₹", modifier = Modifier.weight(1f))
            }

            if (biz.gstEnabled) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Apply GST (${biz.defaultGstBasisPoints / 100.0}%)")
                    Switch(checked = applyGst, onCheckedChange = { applyGst = it })
                }
            }

            KhataCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Packets / Weight")
                    Text("${calc.totalPackets} pkts (${Formatters.formatWeight(calc.totalWeightGrams)})", style = NumericBodyStyle)
                }
                if (calc.taxPaise > 0L) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("GST / Tax")
                        Text(Formatters.formatRupees(calc.taxPaise), style = NumericBodyStyle)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Grand Total", fontWeight = FontWeight.Bold)
                    Text(Formatters.formatRupees(calc.grandTotalPaise), style = NumericDisplayStyle, color = HarvestGreen)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.balanceDue)
                    Text(Formatters.formatRupees(calc.outstandingPaise), style = NumericBodyStyle, color = TerracottaRed)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumericTextField(
                    value = receivedNowText,
                    onValueChange = { receivedNowText = it },
                    label = "${strings.receivedNow} (optional)",
                    prefixText = "₹",
                    testTag = "sale_received_input",
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { receivedNowText = Formatters.paiseToInputString(calc.grandTotalPaise) }) {
                    Text("Full Recd")
                }
            }
            if (receivedPaise > 0L) {
                PaymentModeSelector(selected = paymentMode, onSelect = { paymentMode = it })
            }

            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(strings.notes) }, modifier = Modifier.fillMaxWidth())

            val canOverride = biz.allowNegativeStockOverride && isOwner
            val stockBlocked = insufficientProducts.isNotEmpty() && !canOverride

            Button(
                onClick = {
                    val ret = selectedRetailer ?: return@Button
                    if (insufficientProducts.isNotEmpty() && canOverride) {
                        showNegStockDialog = true
                    } else {
                        onSave(ret, dateMillis, saleItems, calc, paymentMode, false, notes.trim())
                    }
                },
                enabled = !isBusy && selectedRetailer != null && saleItems.isNotEmpty() && calc.grandTotalPaise > 0L && !stockBlocked,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("sale_save_button")
            ) {
                Text(if (isBusy) "Saving..." else "${strings.save} ${strings.sale}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showQuickAdd) {
        QuickAddPartyDialog(
            title = "New Retailer",
            onDismiss = { showQuickAdd = false },
            onSave = { name, phone ->
                showQuickAdd = false
                onQuickAddRetailer(name, phone) { newId -> selectedRetailerId = newId }
            }
        )
    }

    if (showNegStockDialog && selectedRetailer != null) {
        AlertDialog(
            onDismissRequest = { showNegStockDialog = false },
            title = { Text("Confirm Negative Stock Override") },
            text = { Text("This sale exceeds available packed stock. Owner override will be logged in Audit Log.") },
            confirmButton = {
                Button(onClick = {
                    showNegStockDialog = false
                    onSave(selectedRetailer, dateMillis, saleItems, calc, paymentMode, true, notes.trim())
                }) { Text("Override & Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNegStockDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentFormScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    initialDirection: PaymentDirection = PaymentDirection.RETAILER_RECEIPT,
    initialPartyId: String? = null,
    isBusy: Boolean,
    onSave: (
        direction: PaymentDirection,
        party: PartyRecord,
        dateMillis: Long,
        amountPaise: Long,
        mode: PaymentMode,
        referenceNumber: String,
        linkedInvoiceId: String,
        allocatedAmountPaise: Long,
        notes: String
    ) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var direction by remember { mutableStateOf(initialDirection) }
    var selectedPartyId by remember { mutableStateOf(initialPartyId ?: "") }
    val parties = if (direction == PaymentDirection.SUPPLIER_PAYMENT) workspace.suppliers else workspace.retailers
    val selectedParty = parties.firstOrNull { it.id == selectedPartyId }

    var dateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var amountText by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(PaymentMode.CASH) }
    var referenceNumber by remember { mutableStateOf("") }
    var linkedInvoiceId by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val amountPaise = Formatters.parseRupeesToPaise(amountText) ?: 0L

    val currentBalancePaise = remember(selectedParty, direction, workspace) {
        val party = selectedParty ?: return@remember 0L
        if (direction == PaymentDirection.SUPPLIER_PAYMENT) {
            AccountingEngine.computeSupplierSummary(party, workspace.purchases, workspace.payments, workspace.returns).currentPayablePaise
        } else {
            AccountingEngine.computeRetailerSummary(party, workspace.sales, workspace.payments, workspace.returns).currentReceivablePaise
        }
    }

    val linkableInvoices = remember(selectedParty, direction, workspace.sales) {
        if (direction == PaymentDirection.RETAILER_RECEIPT && selectedParty != null) {
            workspace.sales.filter { it.retailerId == selectedParty.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED }.take(8)
        } else emptyList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.addPayment, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("payment_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = direction == PaymentDirection.RETAILER_RECEIPT,
                    onClick = { direction = PaymentDirection.RETAILER_RECEIPT; selectedPartyId = ""; linkedInvoiceId = "" },
                    label = { Text(strings.receiveFromRetailer) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = direction == PaymentDirection.SUPPLIER_PAYMENT,
                    onClick = { direction = PaymentDirection.SUPPLIER_PAYMENT; selectedPartyId = ""; linkedInvoiceId = "" },
                    label = { Text(strings.paySupplier) },
                    modifier = Modifier.weight(1f)
                )
            }

            SearchablePartySelector(
                label = if (direction == PaymentDirection.SUPPLIER_PAYMENT) "Supplier" else "Retailer",
                parties = parties,
                selectedParty = selectedParty,
                onSelect = { selectedPartyId = it.id; linkedInvoiceId = "" },
                onQuickAddClick = {},
                testTag = "payment_party_selector"
            )

            if (selectedParty != null) {
                KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (direction == PaymentDirection.SUPPLIER_PAYMENT) "Current Payable" else "Current Receivable")
                        Text(Formatters.formatRupees(currentBalancePaise), style = NumericBodyStyle, color = TerracottaRed)
                    }
                    if (currentBalancePaise > 0L) {
                        TextButton(onClick = { amountText = Formatters.paiseToInputString(currentBalancePaise) }) {
                            Text("Fill Full Pending Amount")
                        }
                    }
                }
            }

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            NumericTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = strings.amount,
                prefixText = "₹",
                enableVoice = true,
                testTag = "payment_amount_input",
                modifier = Modifier.fillMaxWidth()
            )

            Text(strings.paymentMode, style = MaterialTheme.typography.labelLarge)
            PaymentModeSelector(selected = mode, onSelect = { mode = it })

            if (linkableInvoices.isNotEmpty()) {
                Text("Allocate to Invoice (optional — leave Unallocated for running account)", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = linkedInvoiceId.isEmpty(),
                        onClick = { linkedInvoiceId = "" },
                        label = { Text("Unallocated") }
                    )
                    linkableInvoices.take(3).forEach { inv ->
                        FilterChip(
                            selected = linkedInvoiceId == inv.id,
                            onClick = { linkedInvoiceId = inv.id },
                            label = { Text(inv.invoiceNumber.takeLast(9)) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = referenceNumber,
                onValueChange = { referenceNumber = it },
                label = { Text("UPI / Cheque / Ref # (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(strings.notes) },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val party = selectedParty ?: return@Button
                    val allocated = if (linkedInvoiceId.isNotBlank()) amountPaise else 0L
                    onSave(direction, party, dateMillis, amountPaise, mode, referenceNumber.trim(), linkedInvoiceId, allocated, notes.trim())
                },
                enabled = !isBusy && selectedParty != null && amountPaise > 0L,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("payment_save_button")
            ) {
                Text(if (isBusy) "Saving..." else "${strings.save} ${strings.payment}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseFormScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    isBusy: Boolean,
    onSave: (
        dateMillis: Long,
        category: String,
        costBucket: ExpenseBucket,
        amountPaise: Long,
        mode: PaymentMode,
        description: String,
        includedInBatchCost: Boolean
    ) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val categories = workspace.business?.expenseCategories?.ifEmpty { DEFAULT_EXPENSE_CATEGORIES } ?: DEFAULT_EXPENSE_CATEGORIES
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var bucket by remember { mutableStateOf(ExpenseBucket.OPERATING) }
    var dateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var amountText by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(PaymentMode.CASH) }
    var description by remember { mutableStateOf("") }
    var includedInBatchCost by remember { mutableStateOf(false) }

    val amountPaise = Formatters.parseRupeesToPaise(amountText) ?: 0L

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.addExpense, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("expense_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            Text("Category", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = {
                            selectedCategory = cat
                            bucket = when {
                                cat.contains("Pack", true) -> ExpenseBucket.PACKING
                                cat.contains("Transport", true) || cat.contains("Load", true) -> ExpenseBucket.SELLING_DISTRIBUTION
                                else -> ExpenseBucket.OPERATING
                            }
                        },
                        label = { Text(cat) }
                    )
                }
            }

            NumericTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = strings.amount,
                prefixText = "₹",
                enableVoice = true,
                testTag = "expense_amount_input",
                modifier = Modifier.fillMaxWidth()
            )

            Text(strings.paymentMode, style = MaterialTheme.typography.labelLarge)
            PaymentModeSelector(selected = mode, onSelect = { mode = it })

            Text("Cost Bucket", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpenseBucket.entries.forEach { b ->
                    FilterChip(
                        selected = bucket == b,
                        onClick = { bucket = b },
                        label = { Text(b.name.replace('_', ' ')) }
                    )
                }
            }

            KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Already included in Packing/Purchase cost?", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Turn ON if this cost was already added in a Purchase or Packing batch so profit is never double-counted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = includedInBatchCost, onCheckedChange = { includedInBatchCost = it })
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description / Notes") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSave(dateMillis, selectedCategory, bucket, amountPaise, mode, description.trim(), includedInBatchCost)
                },
                enabled = !isBusy && amountPaise > 0L,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("expense_save_button")
            ) {
                Text(if (isBusy) "Saving..." else "${strings.save} ${strings.expense}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
