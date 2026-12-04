package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import com.example.domain.PackingCalcResult
import com.example.domain.PackingVariantInput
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
    editingPurchase: PurchaseRecord? = null,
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
        notes: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit,
    onUpdate: (
        original: PurchaseRecord,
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
        notes: String,
        reason: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val isEditing = editingPurchase != null
    val prefill = editingPurchase ?: repeatFrom
    val defaultUnit = WeightUnit.fromRaw(workspace.business?.defaultWeightUnit)
    val rawVariants = remember(workspace.business, workspace.rawVariants, prefill) {
        val biz = workspace.business ?: return@remember emptyList()
        AccountingEngine.resolveRawVariants(biz, workspace.rawVariants)
            .filter { it.active || it.id == prefill?.rawVariantId }
    }
    var selectedRawVariantId by remember {
        mutableStateOf(
            prefill?.rawVariantId?.takeIf { it.isNotBlank() }
                ?: rawVariants.firstOrNull()?.id
                ?: RawMaterialVariantRecord.DEFAULT_VARIANT_ID
        )
    }
    val selectedRawVariant = rawVariants.firstOrNull { it.id == selectedRawVariantId }
    var selectedSupplierId by remember { mutableStateOf(prefill?.supplierId ?: initialSupplierId ?: "") }
    val selectedSupplier = workspace.suppliers.firstOrNull { it.id == selectedSupplierId }

    var dateMillis by remember { mutableStateOf(editingPurchase?.dateMillis ?: System.currentTimeMillis()) }
    var inputUnit by remember { mutableStateOf(prefill?.let { WeightUnit.fromRaw(it.inputUnit) } ?: defaultUnit) }
    var rateBasis by remember { mutableStateOf(prefill?.let { RateBasis.fromRaw(it.rateBasis) } ?: RateBasis.PER_KG) }

    var qtyText by remember {
        mutableStateOf(
            prefill?.let {
                if (WeightUnit.fromRaw(it.inputUnit) == WeightUnit.QUINTAL) (it.grossGrams / 100_000.0).toString()
                else (it.grossGrams / 1_000.0).toString()
            } ?: ""
        )
    }
    var rateText by remember {
        mutableStateOf(
            prefill?.let {
                val effectiveRate = when {
                    it.rateInputPaise > 0L -> it.rateInputPaise
                    RateBasis.fromRaw(it.rateBasis) == RateBasis.PER_QUINTAL -> it.ratePerKgPaise * 100L
                    else -> it.ratePerKgPaise
                }
                Formatters.paiseToInputString(effectiveRate)
            } ?: ""
        )
    }
    var paidNowText by remember {
        mutableStateOf(editingPurchase?.paidNowPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }
    var paymentMode by remember {
        mutableStateOf(editingPurchase?.let { PaymentMode.fromRaw(it.paymentMode) } ?: PaymentMode.CASH)
    }
    var showOptional by remember { mutableStateOf(prefill != null) }
    var billNumber by remember { mutableStateOf(editingPurchase?.billNumber ?: "") }
    var bagCountText by remember { mutableStateOf(prefill?.bagCount?.takeIf { it > 0 }?.toString() ?: "") }
    var deductionText by remember {
        mutableStateOf(editingPurchase?.deductionGrams?.takeIf { it > 0 }?.let { (it / 1_000.0).toString() } ?: "")
    }
    var additionalCostText by remember { mutableStateOf(prefill?.additionalCostPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var additionalCostPaidSeparately by remember { mutableStateOf(prefill?.additionalCostPaidSeparately ?: false) }
    var discountText by remember {
        mutableStateOf(editingPurchase?.discountPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }
    var notes by remember { mutableStateOf(prefill?.notes ?: "") }
    var editReason by remember { mutableStateOf("") }
    var showQuickAdd by remember { mutableStateOf(false) }

    val grossGrams = Formatters.parseWeightToGrams(qtyText, inputUnit) ?: 0L
    val deductionGrams = Formatters.parseWeightToGrams(deductionText, WeightUnit.KG) ?: 0L
    val ratePaise = Formatters.parseRupeesToPaise(rateText) ?: 0L
    val addCostPaise = Formatters.parseRupeesToPaise(additionalCostText) ?: 0L
    val discountPaise = Formatters.parseRupeesToPaise(discountText) ?: 0L
    val paidNowPaise = Formatters.parseRupeesToPaise(paidNowText) ?: 0L

    val calc = remember(
        grossGrams, deductionGrams, ratePaise, rateBasis, addCostPaise, discountPaise, paidNowPaise, additionalCostPaidSeparately
    ) {
        AccountingEngine.calculatePurchase(
            grossGrams, deductionGrams, ratePaise, rateBasis, addCostPaise, discountPaise, paidNowPaise, additionalCostPaidSeparately
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "Edit ${strings.purchase}" else strings.addPurchase, fontWeight = FontWeight.Bold) },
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

            if (rawVariants.size > 1) {
                Text("Raw Material Variant", style = MaterialTheme.typography.labelLarge)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rawVariants.forEach { rv ->
                        FilterChip(
                            selected = selectedRawVariantId == rv.id,
                            onClick = {
                                selectedRawVariantId = rv.id
                                if (!isEditing) inputUnit = WeightUnit.fromRaw(rv.defaultUnit)
                            },
                            label = { Text(rv.name) }
                        )
                    }
                }
            }

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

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
                        Text("Landed Stock Cost (${Formatters.formatRupees(calc.landedCostPerKgPaise)}/kg)", style = MaterialTheme.typography.bodySmall)
                        Text(Formatters.formatRupees(calc.landedCostPaise), style = NumericBodyStyle)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (additionalCostPaidSeparately && calc.additionalCostPaise > 0L) "Supplier Bill Payable" else "Final Purchase Total",
                        fontWeight = FontWeight.Bold
                    )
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
                if (addCostPaise > 0L) {
                    KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Transport/Cost paid separately?", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "ON if paid to transporter/labour (excluded from Supplier Payable, included in Raw Stock Landed Cost). Record its cash payment in Expense with 'Included in Batch/Purchase Cost' ON.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = additionalCostPaidSeparately, onCheckedChange = { additionalCostPaidSeparately = it })
                        }
                    }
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

            if (isEditing) {
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    placeholder = { Text("e.g. Corrected weight or rate") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("purchase_edit_reason_input")
                )
            }

            Button(
                onClick = {
                    val sup = selectedSupplier ?: return@Button
                    val bagCount = bagCountText.toLongOrNull() ?: 0L
                    val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                    val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                    if (editingPurchase != null) {
                        onUpdate(
                            editingPurchase, sup, dateMillis, billNumber.trim(), inputUnit, rateBasis, ratePaise,
                            bagCount, calc, paidNowPaise, paymentMode, notes.trim(), editReason.trim(),
                            rvId, rvName
                        )
                    } else {
                        onSave(
                            sup, dateMillis, billNumber.trim(), inputUnit, rateBasis, ratePaise,
                            bagCount, calc, paidNowPaise, paymentMode, notes.trim(),
                            rvId, rvName
                        )
                    }
                },
                enabled = !isBusy && selectedSupplier != null && calc.acceptedGrams > 0L && calc.finalAmountPaise > 0L && (!isEditing || editReason.trim().length >= 3),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("purchase_save_button")
            ) {
                Text(
                    when {
                        isBusy -> "Saving..."
                        isEditing -> "Update ${strings.purchase}"
                        else -> "${strings.save} ${strings.purchase}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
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

private data class DraftPackingVariant(
    val uid: Int,
    val productId: String,
    val packetsText: String,
    val rawPerPacketText: String,
    val pkgPerPacketText: String,
    val labourPerPacketText: String,
    val rawOverridden: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackingFormScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    availableRawGrams: Long,
    editingBatch: PackingBatchRecord? = null,
    isBusy: Boolean,
    onSaveSmart: (
        dateMillis: Long,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        editedFromBatchId: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit,
    onUpdateBatch: (
        original: PackingBatchRecord,
        dateMillis: Long,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        reason: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val isEditing = editingBatch != null
    val biz = workspace.business ?: return
    val rawVariants = remember(biz, workspace.rawVariants, editingBatch) {
        AccountingEngine.resolveRawVariants(biz, workspace.rawVariants)
            .filter { it.active || it.id == editingBatch?.rawVariantId }
    }
    var selectedRawVariantId by remember(editingBatch?.id) {
        mutableStateOf(
            editingBatch?.rawVariantId?.takeIf { it.isNotBlank() }
                ?: rawVariants.firstOrNull()?.id
                ?: RawMaterialVariantRecord.DEFAULT_VARIANT_ID
        )
    }
    val selectedRawVariant = rawVariants.firstOrNull { it.id == selectedRawVariantId }
    val activeProducts = workspace.products.filter { it.active }
    val initialVariants = remember(editingBatch, activeProducts) {
        val existing = editingBatch?.effectiveVariants().orEmpty()
        if (existing.isNotEmpty()) {
            existing.mapIndexed { idx, v ->
                val prod = activeProducts.firstOrNull { it.id == v.productId }
                val rawPerPkt = when {
                    v.rawMaterialCostPerPacketPaise > 0L -> v.rawMaterialCostPerPacketPaise
                    v.packetsProduced > 0L && v.allocatedRawCostPaise > 0L -> v.allocatedRawCostPaise / v.packetsProduced
                    else -> prod?.defaultRawMaterialCostPerPacketPaise ?: 0L
                }
                val pkgPerPkt = when {
                    v.packagingCostPerPacketPaise > 0L -> v.packagingCostPerPacketPaise
                    v.packetsProduced > 0L && v.packagingCostPaise > 0L -> v.packagingCostPaise / v.packetsProduced
                    else -> prod?.packagingCostPerPacketPaise ?: 0L
                }
                val labPerPkt = when {
                    v.labourCostPerPacketPaise > 0L -> v.labourCostPerPacketPaise
                    v.packetsProduced > 0L && v.labourCostPaise > 0L -> v.labourCostPaise / v.packetsProduced
                    else -> prod?.defaultLabourCostPerPacketPaise ?: 0L
                }
                DraftPackingVariant(
                    uid = idx + 1,
                    productId = v.productId,
                    packetsText = v.packetsProduced.toString(),
                    rawPerPacketText = if (rawPerPkt > 0L) Formatters.paiseToInputString(rawPerPkt) else "",
                    pkgPerPacketText = if (pkgPerPkt > 0L) Formatters.paiseToInputString(pkgPerPkt) else "",
                    labourPerPacketText = if (labPerPkt > 0L) Formatters.paiseToInputString(labPerPkt) else "",
                    rawOverridden = editingBatch?.rawCostOverridden == true
                )
            }
        } else {
            val firstProd = activeProducts.firstOrNull()
            val defRaw = firstProd?.defaultRawMaterialCostPerPacketPaise?.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
            val defPkg = firstProd?.packagingCostPerPacketPaise?.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
            val defLab = firstProd?.defaultLabourCostPerPacketPaise?.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
            listOf(DraftPackingVariant(1, firstProd?.id ?: "", "", defRaw, defPkg, defLab, rawOverridden = false))
        }
    }

    var nextUid by remember { mutableIntStateOf(initialVariants.size + 5) }
    var variantRows by remember(editingBatch?.id) { mutableStateOf(initialVariants) }
    var dateMillis by remember(editingBatch?.id) { mutableStateOf(editingBatch?.dateMillis ?: System.currentTimeMillis()) }

    val initialGrossKg = editingBatch?.let { (it.rawConsumedGrams + it.recoverableUnusedRawGrams) / 1000.0 }
    var grossRawKgText by remember(editingBatch?.id) { mutableStateOf(initialGrossKg?.let { if (it > 0) "%.3f".format(it).trimEnd('0').trimEnd('.') else "" } ?: "") }
    var manualRawEdited by remember(editingBatch?.id) { mutableStateOf(editingBatch != null) }
    var recoverableKgText by remember(editingBatch?.id) { mutableStateOf(editingBatch?.recoverableUnusedRawGrams?.takeIf { it > 0L }?.let { (it / 1000.0).toString() } ?: "") }
    var spillageKgText by remember(editingBatch?.id) { mutableStateOf(editingBatch?.spillageLossGrams?.takeIf { it > 0L }?.let { (it / 1000.0).toString() } ?: "") }
    var otherLossKgText by remember(editingBatch?.id) { mutableStateOf(editingBatch?.otherLossGrams?.takeIf { it > 0L }?.let { (it / 1000.0).toString() } ?: "") }
    var otherCostText by remember(editingBatch?.id) { mutableStateOf(editingBatch?.otherPackingCostPaise?.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var varianceReason by remember(editingBatch?.id) { mutableStateOf(editingBatch?.varianceReason ?: "") }
    var notes by remember(editingBatch?.id) { mutableStateOf(editingBatch?.notes ?: "") }
    var editReason by remember(editingBatch?.id) { mutableStateOf("") }
    var showLossDetails by remember(editingBatch?.id) {
        mutableStateOf(editingBatch != null && (editingBatch.recoverableUnusedRawGrams > 0L || editingBatch.spillageLossGrams > 0L || editingBatch.otherLossGrams > 0L))
    }
    var showWarningConfirm by remember { mutableStateOf(false) }

    val variantInputs = remember(variantRows, activeProducts) {
        variantRows.mapNotNull { row ->
            val prod = activeProducts.firstOrNull { it.id == row.productId } ?: return@mapNotNull null
            val pkts = row.packetsText.toLongOrNull() ?: 0L
            val rawPerPkt = Formatters.parseRupeesToPaise(row.rawPerPacketText) ?: prod.defaultRawMaterialCostPerPacketPaise
            val pkgPerPkt = Formatters.parseRupeesToPaise(row.pkgPerPacketText) ?: prod.packagingCostPerPacketPaise
            val labPerPkt = Formatters.parseRupeesToPaise(row.labourPerPacketText) ?: prod.defaultLabourCostPerPacketPaise
            if (pkts <= 0L) null else PackingVariantInput(
                product = prod,
                packetsProduced = pkts,
                defectivePackets = 0L,
                rawMaterialCostPerPacketPaise = rawPerPkt,
                packagingCostOverridePaise = null,
                packagingCostPerPacketPaise = pkgPerPkt,
                labourCostPerPacketPaise = labPerPkt
            )
        }
    }

    val expectedRawGrams = remember(variantInputs) {
        variantInputs.sumOf { it.packetsProduced * it.product.packetWeightGrams }
    }
    LaunchedEffect(expectedRawGrams, manualRawEdited) {
        if (!manualRawEdited && expectedRawGrams > 0L) {
            grossRawKgText = "%.3f".format(expectedRawGrams / 1000.0).trimEnd('0').trimEnd('.')
        }
    }
    val grossIssuedGrams = Formatters.parseWeightToGrams(grossRawKgText, WeightUnit.KG) ?: 0L
    val recoverableGrams = Formatters.parseWeightToGrams(recoverableKgText, WeightUnit.KG) ?: 0L
    val spillageGrams = Formatters.parseWeightToGrams(spillageKgText, WeightUnit.KG) ?: 0L
    val otherLossGrams = Formatters.parseWeightToGrams(otherLossKgText, WeightUnit.KG) ?: 0L
    val otherCostPaise = Formatters.parseRupeesToPaise(otherCostText) ?: 0L

    // Exclude the batch being edited from existing batches so raw stock & costing preview are exact!
    val effectiveBatches = remember(workspace.packingBatches, editingBatch) {
        if (editingBatch == null) workspace.packingBatches
        else workspace.packingBatches.filterNot { it.id == editingBatch.id }
    }
    val selectedVariantAvailRawGrams = remember(
        biz, selectedRawVariantId, selectedRawVariant, workspace.purchases, effectiveBatches, workspace.sales, workspace.returns, workspace.movements
    ) {
        if (rawVariants.size <= 1) {
            availableRawGrams + (editingBatch?.rawConsumedGrams ?: 0L)
        } else {
            AccountingEngine.computeRawStockSummary(
                business = biz,
                purchases = workspace.purchases,
                packingBatches = effectiveBatches,
                returns = workspace.returns,
                movements = workspace.movements,
                sales = workspace.sales,
                rawVariantId = selectedRawVariantId,
                rawVariant = selectedRawVariant
            ).availableGrams
        }
    }

    val calc = remember(
        biz, workspace.purchases, effectiveBatches, workspace.sales, workspace.returns, workspace.movements,
        grossIssuedGrams, recoverableGrams, spillageGrams, otherLossGrams, variantInputs, otherCostPaise,
        variantRows, selectedRawVariantId, selectedRawVariant
    ) {
        if (variantInputs.isNotEmpty() && grossIssuedGrams > 0L) {
            AccountingEngine.estimateSmartPackingBatch(
                business = biz,
                purchases = workspace.purchases,
                packingBatches = effectiveBatches,
                sales = workspace.sales,
                returns = workspace.returns,
                movements = workspace.movements,
                grossIssuedRawGrams = grossIssuedGrams,
                recoverableUnusedRawGrams = recoverableGrams,
                spillageLossGrams = spillageGrams,
                otherLossGrams = otherLossGrams,
                variantInputs = variantInputs,
                labourCostPaise = 0L,
                otherPackingCostPaise = otherCostPaise,
                useBatchRawCostOverride = variantRows.any { it.rawOverridden },
                rawVariantId = if (rawVariants.size <= 1) null else selectedRawVariantId,
                rawVariant = selectedRawVariant
            )
        } else null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (editingBatch != null) "Edit Packing ${editingBatch.batchCode}" else strings.addPacking,
                        fontWeight = FontWeight.Bold
                    )
                },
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
                    Text(
                        if (rawVariants.size > 1) "Available (${selectedRawVariant?.name ?: "Raw"})" else "Available Raw Stock",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(Formatters.formatWeight(selectedVariantAvailRawGrams), style = NumericBodyStyle, color = HarvestGreen)
                }
                if (editingBatch != null) {
                    Text(
                        "Editing updates ${editingBatch.batchCode} atomically and recalculates raw & finished stock with full audit trail.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (rawVariants.size > 1) {
                Text("Raw Material Variant", style = MaterialTheme.typography.labelLarge)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rawVariants.forEach { rv ->
                        FilterChip(
                            selected = selectedRawVariantId == rv.id,
                            onClick = { selectedRawVariantId = rv.id },
                            label = { Text(rv.name) }
                        )
                    }
                }
            }

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            // Output Variants Section (Single or Multi-Variant)
            Text("Output Packets Produced (1 or multiple sizes)", style = MaterialTheme.typography.labelLarge)
            if (activeProducts.isEmpty()) {
                Text("No products found. Add packet sizes in Stock tab first.", color = TerracottaRed)
            } else {
                variantRows.forEachIndexed { idx, row ->
                    val prod = activeProducts.firstOrNull { it.id == row.productId }
                    val pkts = row.packetsText.toLongOrNull() ?: 0L
                    val expectedWt = pkts * (prod?.packetWeightGrams ?: 0L)
                    KhataCard(modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Output Size ${idx + 1}", style = MaterialTheme.typography.labelLarge)
                            if (variantRows.size > 1) {
                                IconButton(onClick = { variantRows = variantRows.filterNot { it.uid == row.uid } }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove size", tint = TerracottaRed)
                                }
                            }
                        }
                        FlowRowProducts(
                            products = activeProducts,
                            selectedId = row.productId,
                            onSelect = { chosen ->
                                val defRaw = chosen.defaultRawMaterialCostPerPacketPaise.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
                                val defPkg = chosen.packagingCostPerPacketPaise.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
                                val defLab = chosen.defaultLabourCostPerPacketPaise.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
                                variantRows = variantRows.map {
                                    if (it.uid == row.uid) it.copy(
                                        productId = chosen.id,
                                        rawPerPacketText = defRaw,
                                        pkgPerPacketText = defPkg,
                                        labourPerPacketText = defLab,
                                        rawOverridden = false
                                    ) else it
                                }
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        NumericTextField(
                            value = row.packetsText,
                            onValueChange = { v -> variantRows = variantRows.map { if (it.uid == row.uid) it.copy(packetsText = v) else it } },
                            label = "Packets Produced",
                            allowDecimal = false,
                            enableVoice = true,
                            testTag = if (idx == 0) "packing_packets_input" else "packing_packets_input_$idx",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumericTextField(
                                value = row.rawPerPacketText,
                                onValueChange = { v -> variantRows = variantRows.map { if (it.uid == row.uid) it.copy(rawPerPacketText = v, rawOverridden = true) else it } },
                                label = "Raw Mat / pkt (₹)",
                                prefixText = "₹",
                                modifier = Modifier.weight(1f)
                            )
                            NumericTextField(
                                value = row.pkgPerPacketText,
                                onValueChange = { v -> variantRows = variantRows.map { if (it.uid == row.uid) it.copy(pkgPerPacketText = v) else it } },
                                label = "Pkg / pkt (₹)",
                                prefixText = "₹",
                                modifier = Modifier.weight(1f)
                            )
                            NumericTextField(
                                value = row.labourPerPacketText,
                                onValueChange = { v -> variantRows = variantRows.map { if (it.uid == row.uid) it.copy(labourPerPacketText = v) else it } },
                                label = "Labour / pkt (₹)",
                                prefixText = "₹",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        val hasOverride = row.rawOverridden ||
                            ((Formatters.parseRupeesToPaise(row.pkgPerPacketText) ?: 0L) != (prod?.packagingCostPerPacketPaise ?: 0L)) ||
                            ((Formatters.parseRupeesToPaise(row.labourPerPacketText) ?: 0L) != (prod?.defaultLabourCostPerPacketPaise ?: 0L))
                        Text(
                            if (hasOverride) "Batch override active (saved product defaults unchanged)"
                            else if (row.rawOverridden) "Using batch raw cost override"
                            else "Prefilled from product defaults • Raw cost uses FIFO when stock exists",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasOverride) RoastedAmber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Expected Raw: ${Formatters.formatWeight(expectedWt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = HarvestGreen
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val nextProd = activeProducts.firstOrNull { p -> variantRows.none { it.productId == p.id } } ?: activeProducts.first()
                        val defRaw = nextProd.defaultRawMaterialCostPerPacketPaise.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
                        val defPkg = nextProd.packagingCostPerPacketPaise.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
                        val defLab = nextProd.defaultLabourCostPerPacketPaise.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
                        variantRows = variantRows + DraftPackingVariant(nextUid++, nextProd.id, "", defRaw, defPkg, defLab, rawOverridden = false)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("packing_add_variant_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Another Packet Size in Same Batch")
                }
            }

            // Gross Raw Issued + Auto-Expected Raw sync
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumericTextField(
                    value = grossRawKgText,
                    onValueChange = {
                        manualRawEdited = true
                        grossRawKgText = it
                    },
                    label = "Actual Raw Used (kg)",
                    enableVoice = true,
                    testTag = "packing_raw_kg_input",
                    modifier = Modifier.weight(1f)
                )
                if (expectedRawGrams > 0L) {
                    TextButton(onClick = {
                        manualRawEdited = false
                        grossRawKgText = "%.3f".format(expectedRawGrams / 1000.0).trimEnd('0').trimEnd('.')
                    }) {
                        Text("Use ${Formatters.formatWeight(expectedRawGrams)}")
                    }
                }
            }

            NumericTextField(
                value = otherCostText,
                onValueChange = { otherCostText = it },
                label = "Other Packing Cost (₹, optional)",
                prefixText = "₹",
                modifier = Modifier.fillMaxWidth()
            )

            TextButton(onClick = { showLossDetails = !showLossDetails }) {
                Text(if (showLossDetails) "Hide Recoverable Raw & Loss Breakdown" else "+ Recoverable Raw Returned, Spillage & Other Loss")
            }

            if (showLossDetails) {
                NumericTextField(
                    value = recoverableKgText,
                    onValueChange = { recoverableKgText = it },
                    label = "Recoverable Unused Raw Returned to Stock (kg)",
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(
                        value = spillageKgText,
                        onValueChange = { spillageKgText = it },
                        label = "Spillage / Dust Loss (kg)",
                        modifier = Modifier.weight(1f)
                    )
                    NumericTextField(
                        value = otherLossKgText,
                        onValueChange = { otherLossKgText = it },
                        label = "Other Loss (kg)",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (calc != null) {
                KhataCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)) {
                    Text("Batch Reconciliation & Cost Allocation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Net Raw Consumed (Issued - Recov)")
                        Text(Formatters.formatWeight(calc.rawConsumedGrams), style = NumericBodyStyle)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Finished Good Weight")
                        Text(Formatters.formatWeight(calc.finishedNetGrams), style = NumericBodyStyle)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Process Loss / Yield")
                        Text(
                            "${Formatters.formatWeight(calc.wastageGrams)} (${Formatters.formatPercent(calc.yieldPercent)})",
                            style = NumericBodyStyle,
                            color = if (calc.wastageWarning != null) TerracottaRed else HarvestGreen
                        )
                    }
                    if (calc.varianceGrams != 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Unexplained Variance")
                            Text(
                                Formatters.formatWeight(calc.varianceGrams),
                                style = NumericBodyStyle,
                                color = if (calc.requiresVarianceReason) TerracottaRed else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Raw Cost (${CostingMethod.fromRaw(biz.costingMethod).name}) + Pack + Labour")
                        Text(Formatters.formatRupees(calc.totalBatchCostPaise), style = NumericBodyStyle, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    calc.variants.forEach { v ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${v.productName} (${v.packetsProduced} pkts)", style = MaterialTheme.typography.bodySmall)
                            Text("${Formatters.formatRupees(v.costPerPacketPaise, true)}/pkt", style = NumericBodyStyle, color = HarvestGreen)
                        }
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

            if (calc?.requiresVarianceReason == true || varianceReason.isNotBlank()) {
                OutlinedTextField(
                    value = varianceReason,
                    onValueChange = { varianceReason = it },
                    label = { Text("Variance Reason ${if (calc?.requiresVarianceReason == true) "*" else "(optional)"}") },
                    placeholder = { Text("e.g., High moisture evaporation / roasting shrinkage / over-filling") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(strings.notes) },
                modifier = Modifier.fillMaxWidth()
            )

            if (isEditing) {
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    placeholder = { Text("e.g. Corrected packets or raw weight") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("packing_edit_reason_input")
                )
            }

            val goodPacketsTotal = calc?.variants?.sumOf { it.packetsProduced } ?: 0L
            val varianceReasonOk = calc?.requiresVarianceReason != true || varianceReason.trim().length >= 3

            Button(
                onClick = {
                    val c = calc ?: return@Button
                    val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                    val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                    if (c.wastageWarning != null) {
                        showWarningConfirm = true
                    } else if (editingBatch != null) {
                        onUpdateBatch(editingBatch, dateMillis, "", c, varianceReason.trim(), notes.trim(), editReason.trim(), rvId, rvName)
                    } else {
                        onSaveSmart(dateMillis, "", c, varianceReason.trim(), notes.trim(), "", rvId, rvName)
                    }
                },
                enabled = !isBusy && calc != null && calc.rawConsumedGrams > 0L && goodPacketsTotal > 0L && varianceReasonOk && (!isEditing || editReason.trim().length >= 3),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("packing_save_button")
            ) {
                Text(
                    if (isBusy) "Saving..." else if (editingBatch != null) "Update Packing Batch" else "${strings.save} ${strings.packing}",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showWarningConfirm && calc != null) {
        AlertDialog(
            onDismissRequest = { showWarningConfirm = false },
            title = { Text("Confirm Packing Reconciliation") },
            text = { Text(calc.wastageWarning ?: "Please confirm batch weights.") },
            confirmButton = {
                Button(onClick = {
                    showWarningConfirm = false
                    val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                    val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                    if (editingBatch != null) {
                        onUpdateBatch(editingBatch, dateMillis, "", calc, varianceReason.trim(), notes.trim(), editReason.trim(), rvId, rvName)
                    } else {
                        onSaveSmart(dateMillis, "", calc, varianceReason.trim(), notes.trim(), "", rvId, rvName)
                    }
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
