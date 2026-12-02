package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AccountingEngine
import com.example.domain.Formatters
import com.example.domain.PurchaseCalcResult
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.theme.HarvestGreen
import com.example.ui.theme.NumericBodyStyle
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.RoastedAmber
import com.example.ui.theme.TerracottaRed
import com.example.viewmodel.BusinessWorkspaceData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseFormScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    initialSupplierId: String? = null,
    repeatFrom: PurchaseRecord? = null,
    isBusy: Boolean,
    onQuickAddSupplier: (name: String, phone: String, onCreated: (String) -> Unit) -> Unit,
    onSave: (
        supplier: PartyRecord,
        dateMillis: Long,
        billNumber: String,
        inputUnit: WeightUnit,
        rateBasis: RateBasis,
        rateInputPaise: Long,
        bagCount: Long,
        calc: PurchaseCalcResult,
        paidNowPaise: Long,
        paymentMode: PaymentMode,
        notes: String
    ) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val defaultUnit = WeightUnit.fromRaw(workspace.business?.defaultWeightUnit)
    var selectedSupplierId by remember { mutableStateOf(repeatFrom?.supplierId ?: initialSupplierId ?: "") }
    val selectedSupplier = workspace.suppliers.firstOrNull { it.id == selectedSupplierId }

    var dateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var inputUnit by remember { mutableStateOf(repeatFrom?.let { WeightUnit.fromRaw(it.inputUnit) } ?: defaultUnit) }
    var rateBasis by remember { mutableStateOf(repeatFrom?.let { RateBasis.fromRaw(it.rateBasis) } ?: RateBasis.PER_KG) }

    var qtyText by remember {
        mutableStateOf(
            repeatFrom?.let {
                if (WeightUnit.fromRaw(it.inputUnit) == WeightUnit.QUINTAL) (it.grossGrams / 100_000.0).toString()
                else (it.grossGrams / 1_000.0).toString()
            } ?: ""
        )
    }
    var rateText by remember { mutableStateOf(repeatFrom?.let { Formatters.paiseToInputString(it.rateInputPaise) } ?: "") }
    var paidNowText by remember { mutableStateOf("") }
    var paymentMode by remember { mutableStateOf(PaymentMode.CASH) }
    var showOptional by remember { mutableStateOf(repeatFrom != null) }
    var billNumber by remember { mutableStateOf("") }
    var bagCountText by remember { mutableStateOf(repeatFrom?.bagCount?.takeIf { it > 0 }?.toString() ?: "") }
    var deductionText by remember { mutableStateOf("") }
    var additionalCostText by remember { mutableStateOf(repeatFrom?.additionalCostPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var discountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(repeatFrom?.notes ?: "") }
    var showQuickAdd by remember { mutableStateOf(false) }

    val grossGrams = Formatters.parseWeightToGrams(qtyText, inputUnit) ?: 0L
    val deductionGrams = Formatters.parseWeightToGrams(deductionText, WeightUnit.KG) ?: 0L
    val ratePaise = Formatters.parseRupeesToPaise(rateText) ?: 0L
    val addCostPaise = Formatters.parseRupeesToPaise(additionalCostText) ?: 0L
    val discountPaise = Formatters.parseRupeesToPaise(discountText) ?: 0L
    val paidNowPaise = Formatters.parseRupeesToPaise(paidNowText) ?: 0L

    val calc = remember(grossGrams, deductionGrams, ratePaise, rateBasis, addCostPaise, discountPaise, paidNowPaise) {
        AccountingEngine.calculatePurchase(grossGrams, deductionGrams, ratePaise, rateBasis, addCostPaise, discountPaise, paidNowPaise)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.addPurchase, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("purchase_back_button")) {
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
                label = "Supplier",
                parties = workspace.suppliers,
                selectedParty = selectedSupplier,
                onSelect = { selectedSupplierId = it.id },
                onQuickAddClick = { showQuickAdd = true },
                testTag = "purchase_supplier_selector"
            )

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            // Quantity + Unit Toggle
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumericTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = "${strings.quantity} (${if (inputUnit == WeightUnit.KG) "kg" else "qtl"})",
                    enableVoice = true,
                    testTag = "purchase_qty_input",
                    modifier = Modifier.weight(1f)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = inputUnit == WeightUnit.KG,
                        onClick = { inputUnit = WeightUnit.KG },
                        label = { Text("kg") }
                    )
                    FilterChip(
                        selected = inputUnit == WeightUnit.QUINTAL,
                        onClick = { inputUnit = WeightUnit.QUINTAL },
                        label = { Text("qtl") }
                    )
                }
            }

            // Rate + Basis Toggle
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumericTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = "${strings.rate} (${if (rateBasis == RateBasis.PER_KG) "/kg" else "/qtl"})",
                    prefixText = "₹",
                    enableVoice = true,
                    testTag = "purchase_rate_input",
                    modifier = Modifier.weight(1f)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = rateBasis == RateBasis.PER_KG,
                        onClick = { rateBasis = RateBasis.PER_KG },
                        label = { Text("/kg") }
                    )
                    FilterChip(
                        selected = rateBasis == RateBasis.PER_QUINTAL,
                        onClick = { rateBasis = RateBasis.PER_QUINTAL },
                        label = { Text("/qtl") }
                    )
                }
            }

            // Live Calculation Summary Card
            KhataCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Accepted Qty", style = MaterialTheme.typography.bodyMedium)
                    Text(Formatters.formatWeight(calc.acceptedGrams), style = NumericBodyStyle)
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Basic Amount", style = MaterialTheme.typography.bodyMedium)
                    Text(Formatters.formatRupees(calc.basicAmountPaise), style = NumericBodyStyle)
                }
                if (calc.additionalCostPaise > 0L || calc.discountPaise > 0L) {
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Landed Rate/kg", style = MaterialTheme.typography.bodySmall)
                        Text("${Formatters.formatRupees(calc.landedCostPerKgPaise)}/kg", style = NumericBodyStyle)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Final Purchase Total", fontWeight = FontWeight.Bold)
                    Text(Formatters.formatRupees(calc.finalAmountPaise), style = NumericDisplayStyle, color = HarvestGreen)
                }
                if (paidNowPaise > 0L) {
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.balanceDue, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Formatters.formatRupees(calc.outstandingPaise), style = NumericBodyStyle, color = TerracottaRed)
                    }
                }
            }

            // Paid Now & Payment Mode
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumericTextField(
                    value = paidNowText,
                    onValueChange = { paidNowText = it },
                    label = "${strings.paidNow} (optional)",
                    prefixText = "₹",
                    testTag = "purchase_paid_now_input",
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { paidNowText = Formatters.paiseToInputString(calc.finalAmountPaise) }) {
                    Text("Full Paid")
                }
            }
            if (paidNowPaise > 0L) {
                PaymentModeSelector(selected = paymentMode, onSelect = { paymentMode = it })
            }

            // Optional Details Expandable
            TextButton(onClick = { showOptional = !showOptional }) {
                Text(if (showOptional) "Hide Extra Details" else "+ Extra Details (Bags, Deduction, Transport, Bill #)")
            }

            if (showOptional) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = billNumber,
                        onValueChange = { billNumber = it },
                        label = { Text("Bill / Lot #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    NumericTextField(
                        value = bagCountText,
                        onValueChange = { bagCountText = it },
                        label = "Bags",
                        allowDecimal = false,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(
                        value = deductionText,
                        onValueChange = { deductionText = it },
                        label = "Deduction (kg)",
                        modifier = Modifier.weight(1f)
                    )
                    NumericTextField(
                        value = additionalCostText,
                        onValueChange = { additionalCostText = it },
                        label = "Transport/Mandi",
                        prefixText = "₹",
                        modifier = Modifier.weight(1f)
                    )
                }
                NumericTextField(
                    value = discountText,
                    onValueChange = { discountText = it },
                    label = "Discount",
                    prefixText = "₹",
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(strings.notes) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    val sup = selectedSupplier ?: return@Button
                    onSave(
                        sup, dateMillis, billNumber.trim(), inputUnit, rateBasis, ratePaise,
                        bagCountText.toLongOrNull() ?: 0L, calc, paidNowPaise, paymentMode, notes.trim()
                    )
                },
                enabled = !isBusy && selectedSupplier != null && calc.acceptedGrams > 0L && calc.finalAmountPaise > 0L,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("purchase_save_button")
            ) {
                Text(if (isBusy) "Saving..." else "${strings.save} ${strings.purchase}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showQuickAdd) {
        QuickAddPartyDialog(
            title = "New Supplier",
            onDismiss = { showQuickAdd = false },
            onSave = { name, phone ->
                showQuickAdd = false
                onQuickAddSupplier(name, phone) { newId -> selectedSupplierId = newId }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackingFormScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    availableRawGrams: Long,
    isBusy: Boolean,
    onSave: (
        product: ProductRecord,
        dateMillis: Long,
        rawLotPurchaseId: String,
        packetsProduced: Long,
        calc: com.example.domain.PackingCalcResult,
        notes: String
    ) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val biz = workspace.business ?: return
    val activeProducts = workspace.products.filter { it.active }
    var selectedProductId by remember { mutableStateOf(activeProducts.firstOrNull()?.id ?: "") }
    val selectedProduct = activeProducts.firstOrNull { it.id == selectedProductId }

    var dateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var rawConsumedKgText by remember { mutableStateOf("") }
    var packetsText by remember { mutableStateOf("") }
    var actualFinishedKgText by remember { mutableStateOf("") }
    var packagingCostText by remember { mutableStateOf("") }
    var labourCostText by remember { mutableStateOf("") }
    var otherCostText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var showWarningConfirm by remember { mutableStateOf(false) }

    val rawConsumedGrams = Formatters.parseWeightToGrams(rawConsumedKgText, WeightUnit.KG) ?: 0L
    val packetsProduced = packetsText.toLongOrNull() ?: 0L
    val actualFinishedGrams = actualFinishedKgText.takeIf { it.isNotBlank() }?.let { Formatters.parseWeightToGrams(it, WeightUnit.KG) }

    // Auto-default packaging cost when packets or product change if user hasn't typed custom value
    val defaultPkgPaise = (selectedProduct?.packagingCostPerPacketPaise ?: 0L) * packetsProduced
    val packagingCostPaise = if (packagingCostText.isBlank()) defaultPkgPaise else (Formatters.parseRupeesToPaise(packagingCostText) ?: 0L)
    val labourCostPaise = Formatters.parseRupeesToPaise(labourCostText) ?: 0L
    val otherCostPaise = Formatters.parseRupeesToPaise(otherCostText) ?: 0L

    val calc = remember(
        biz, workspace.purchases, workspace.packingBatches, workspace.returns, workspace.movements,
        rawConsumedGrams, selectedProduct, packetsProduced, actualFinishedGrams, packagingCostPaise, labourCostPaise, otherCostPaise
    ) {
        selectedProduct?.let { prod ->
            AccountingEngine.estimatePackingBatch(
                business = biz,
                purchases = workspace.purchases,
                packingBatches = workspace.packingBatches,
                returns = workspace.returns,
                movements = workspace.movements,
                rawConsumedGrams = rawConsumedGrams,
                product = prod,
                packetsProduced = packetsProduced,
                actualFinishedGrams = actualFinishedGrams,
                packagingCostPaise = packagingCostPaise,
                labourCostPaise = labourCostPaise,
                otherPackingCostPaise = otherCostPaise
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.addPacking, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("packing_back_button")) {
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
            KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Available Raw Stock", style = MaterialTheme.typography.bodyMedium)
                    Text(Formatters.formatWeight(availableRawGrams), style = NumericBodyStyle, color = HarvestGreen)
                }
            }

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            Text("Select Product / Packet Size", style = MaterialTheme.typography.labelLarge)
            if (activeProducts.isEmpty()) {
                Text("No products found. Add packet sizes in Stock tab first.", color = TerracottaRed)
            } else {
                FlowRowProducts(
                    products = activeProducts,
                    selectedId = selectedProductId,
                    onSelect = { selectedProductId = it.id }
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumericTextField(
                    value = rawConsumedKgText,
                    onValueChange = { rawConsumedKgText = it },
                    label = "Raw Used (kg)",
                    enableVoice = true,
                    testTag = "packing_raw_kg_input",
                    modifier = Modifier.weight(1f)
                )
                NumericTextField(
                    value = packetsText,
                    onValueChange = { packetsText = it },
                    label = "Packets Made",
                    allowDecimal = false,
                    enableVoice = true,
                    testTag = "packing_packets_input",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumericTextField(
                    value = packagingCostText,
                    onValueChange = { packagingCostText = it },
                    label = "Packaging (₹)",
                    prefixText = "₹",
                    modifier = Modifier.weight(1f)
                )
                NumericTextField(
                    value = labourCostText,
                    onValueChange = { labourCostText = it },
                    label = "Labour (₹)",
                    prefixText = "₹",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumericTextField(
                    value = otherCostText,
                    onValueChange = { otherCostText = it },
                    label = "Other Cost (₹)",
                    prefixText = "₹",
                    modifier = Modifier.weight(1f)
                )
                NumericTextField(
                    value = actualFinishedKgText,
                    onValueChange = { actualFinishedKgText = it },
                    label = "Actual Wt (kg opt)",
                    modifier = Modifier.weight(1f)
                )
            }

            if (calc != null && packetsProduced > 0L && rawConsumedGrams > 0L) {
                KhataCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Finished Net Weight")
                        Text(Formatters.formatWeight(calc.finishedNetGrams), style = NumericBodyStyle)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Process Loss / Wastage")
                        Text(
                            "${Formatters.formatWeight(calc.wastageGrams)} (Yield ${Formatters.formatPercent(calc.yieldPercent)})",
                            style = NumericBodyStyle,
                            color = if (calc.wastageWarning != null) TerracottaRed else HarvestGreen
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Raw Material Cost (${biz.costingMethod})")
                        Text(Formatters.formatRupees(calc.rawMaterialCostPaise), style = NumericBodyStyle)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Batch Cost", fontWeight = FontWeight.Bold)
                        Text(Formatters.formatRupees(calc.totalBatchCostPaise), style = NumericBodyStyle)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Cost per Packet", fontWeight = FontWeight.Bold)
                        Text(Formatters.formatRupees(calc.costPerPacketPaise, true), style = NumericDisplayStyle, color = HarvestGreen)
                    }
                    if (calc.wastageWarning != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = RoastedAmber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(calc.wastageWarning, style = MaterialTheme.typography.bodySmall, color = TerracottaRed)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(strings.notes) },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val prod = selectedProduct ?: return@Button
                    val c = calc ?: return@Button
                    if (c.wastageWarning != null) {
                        showWarningConfirm = true
                    } else {
                        onSave(prod, dateMillis, "", packetsProduced, c, notes.trim())
                    }
                },
                enabled = !isBusy && selectedProduct != null && calc != null && rawConsumedGrams > 0L && packetsProduced > 0L,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("packing_save_button")
            ) {
                Text(if (isBusy) "Saving..." else "${strings.save} ${strings.packing}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showWarningConfirm && calc != null && selectedProduct != null) {
        AlertDialog(
            onDismissRequest = { showWarningConfirm = false },
            title = { Text("Confirm Packing Wastage") },
            text = { Text(calc.wastageWarning ?: "Please confirm batch weights.") },
            confirmButton = {
                Button(onClick = {
                    showWarningConfirm = false
                    onSave(selectedProduct, dateMillis, "", packetsProduced, calc, notes.trim())
                }) { Text("Confirm & Save") }
            },
            dismissButton = {
                TextButton(onClick = { showWarningConfirm = false }) { Text("Edit Weights") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowRowProducts(
    products: List<ProductRecord>,
    selectedId: String,
    onSelect: (ProductRecord) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        products.forEach { product ->
            FilterChip(
                selected = product.id == selectedId,
                onClick = { onSelect(product) },
                label = { Text("${product.name} (${Formatters.formatPacketWeight(product.packetWeightGrams)})") }
            )
        }
    }
}

@Composable
fun QuickAddPartyDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone / WhatsApp (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), phone.trim()) },
                enabled = name.isNotBlank()
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
