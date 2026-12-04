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
    availableRawGrams: Long = 0L,
    initialRetailerId: String? = null,
    repeatFrom: SaleRecord? = null,
    editingSale: SaleRecord? = null,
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
    onSaveRaw: (
        retailer: PartyRecord,
        dateMillis: Long,
        rawRateBasis: RateBasis,
        rawRateInputPaise: Long,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdatePacked: (
        original: SaleRecord,
        retailer: PartyRecord,
        dateMillis: Long,
        items: List<SaleLineItem>,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        reason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onUpdateRaw: (
        original: SaleRecord,
        retailer: PartyRecord,
        dateMillis: Long,
        rawRateBasis: RateBasis,
        rawRateInputPaise: Long,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        reason: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val biz = workspace.business ?: return
    val isEditing = editingSale != null
    val prefill = editingSale ?: repeatFrom
    val activeProducts = workspace.products.filter { it.active }
    val stockByProduct = remember(finishedStock) { finishedStock.associateBy { it.product.id } }

    var saleType by remember {
        mutableStateOf(prefill?.let { SaleType.fromRaw(it.saleType) } ?: SaleType.PACKED)
    }
    var selectedRetailerId by remember { mutableStateOf(prefill?.retailerId ?: initialRetailerId ?: "") }
    val selectedRetailer = workspace.retailers.firstOrNull { it.id == selectedRetailerId }
    var dateMillis by remember { mutableStateOf(editingSale?.dateMillis ?: System.currentTimeMillis()) }

    // Packed Sale state
    var nextLineUid by remember { mutableIntStateOf(10) }
    var lines by remember {
        mutableStateOf(
            if (prefill != null && prefill.items.isNotEmpty()) {
                prefill.items.mapIndexed { idx, it ->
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

    // Raw Mungfali Sale state
    var rawUnit by remember { mutableStateOf(WeightUnit.fromRaw(biz.defaultWeightUnit)) }
    var rawRateBasis by remember { mutableStateOf(prefill?.let { RateBasis.fromRaw(it.rawRateBasis) } ?: RateBasis.PER_KG) }
    var rawQtyText by remember {
        mutableStateOf(
            if (prefill != null && SaleType.fromRaw(prefill.saleType) == SaleType.RAW && prefill.rawQuantityGrams > 0L) {
                (prefill.rawQuantityGrams / 1000.0).toString()
            } else ""
        )
    }
    var rawRateText by remember {
        mutableStateOf(
            if (prefill != null && SaleType.fromRaw(prefill.saleType) == SaleType.RAW && prefill.rawRateInputPaise > 0L) {
                Formatters.paiseToInputString(prefill.rawRateInputPaise)
            } else ""
        )
    }

    var discountText by remember {
        mutableStateOf(editingSale?.discountPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }
    var deliveryText by remember {
        mutableStateOf(editingSale?.deliveryChargePaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }
    var applyGst by remember { mutableStateOf(editingSale?.let { it.taxPaise > 0L } ?: biz.gstEnabled) }
    var receivedNowText by remember {
        mutableStateOf(editingSale?.receivedNowPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }
    var paymentMode by remember {
        mutableStateOf(editingSale?.let { PaymentMode.fromRaw(it.paymentMode) } ?: PaymentMode.CASH)
    }
    var notes by remember { mutableStateOf(prefill?.notes ?: "") }
    var editReason by remember { mutableStateOf("") }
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

    val rawVariants = remember(biz, workspace.rawVariants, prefill) {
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

    val rawQtyGrams = Formatters.parseWeightToGrams(rawQtyText, rawUnit) ?: 0L
    val rawRateInputPaise = Formatters.parseRupeesToPaise(rawRateText) ?: 0L

    val selectedVariantRawAvailable = remember(
        biz, selectedRawVariantId, selectedRawVariant, workspace.purchases, workspace.packingBatches, workspace.sales, workspace.returns, workspace.movements, editingSale
    ) {
        if (rawVariants.size <= 1) {
            availableRawGrams + (editingSale?.takeIf { SaleType.fromRaw(it.saleType) == SaleType.RAW }?.rawQuantityGrams ?: 0L)
        } else {
            val ownOldGrams = if (
                editingSale != null &&
                SaleType.fromRaw(editingSale.saleType) == SaleType.RAW &&
                RawMaterialVariantRecord.normalizeId(editingSale.rawVariantId) == RawMaterialVariantRecord.normalizeId(selectedRawVariantId)
            ) editingSale.rawQuantityGrams else 0L
            AccountingEngine.computeRawStockSummary(
                business = biz,
                purchases = workspace.purchases,
                packingBatches = workspace.packingBatches,
                returns = workspace.returns,
                movements = workspace.movements,
                sales = workspace.sales,
                rawVariantId = selectedRawVariantId,
                rawVariant = selectedRawVariant
            ).availableGrams + ownOldGrams
        }
    }
    val effectiveRawAvailable = selectedVariantRawAvailable
    val insufficientMessages = remember(saleType, saleItems, stockByProduct, rawQtyGrams, effectiveRawAvailable, editingSale) {
        if (saleType == SaleType.RAW) {
            if (rawQtyGrams > effectiveRawAvailable) {
                listOf("Raw Mungfali: need ${Formatters.formatWeight(rawQtyGrams)}, have ${Formatters.formatWeight(effectiveRawAvailable)}")
            } else emptyList()
        } else {
            saleItems.groupBy { it.productId }.mapNotNull { (pid, grouped) ->
                val needed = grouped.sumOf { it.packets }
                val ownOldPkts = editingSale?.items?.filter { it.productId == pid }?.sumOf { it.packets } ?: 0L
                val avail = (stockByProduct[pid]?.availablePackets ?: 0L) + ownOldPkts
                if (needed > avail) "${grouped.first().productName}: need $needed, have $avail" else null
            }
        }
    }

    val discountPaise = Formatters.parseRupeesToPaise(discountText) ?: 0L
    val deliveryPaise = Formatters.parseRupeesToPaise(deliveryText) ?: 0L
    val receivedPaise = Formatters.parseRupeesToPaise(receivedNowText) ?: 0L

    val calc = remember(
        saleType, saleItems, rawQtyGrams, rawRateInputPaise, rawRateBasis,
        discountPaise, deliveryPaise, applyGst, biz.defaultGstBasisPoints, receivedPaise
    ) {
        if (saleType == SaleType.RAW) {
            AccountingEngine.calculateRawSale(
                rawQtyGrams, rawRateInputPaise, rawRateBasis,
                discountPaise, deliveryPaise, applyGst, biz.defaultGstBasisPoints, receivedPaise
            )
        } else {
            AccountingEngine.calculateSale(
                saleItems, discountPaise, deliveryPaise, applyGst, biz.defaultGstBasisPoints, receivedPaise
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "Edit ${editingSale?.invoiceNumber ?: strings.sale}" else strings.addSale, fontWeight = FontWeight.Bold) },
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
            // Dual Revenue Stream Toggle: Packed Products vs Direct Raw Mungfali Trading
            if (!isEditing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = saleType == SaleType.PACKED,
                        onClick = { saleType = SaleType.PACKED },
                        label = { Text("Packed Products") },
                        modifier = Modifier.weight(1f).testTag("sale_type_packed")
                    )
                    FilterChip(
                        selected = saleType == SaleType.RAW,
                        onClick = { saleType = SaleType.RAW },
                        label = { Text("Raw Mungfali Sale") },
                        modifier = Modifier.weight(1f).testTag("sale_type_raw")
                    )
                }
            }

            SearchablePartySelector(
                label = if (saleType == SaleType.RAW) "Buyer / Trader / Retailer" else "Retailer",
                parties = workspace.retailers,
                selectedParty = selectedRetailer,
                onSelect = { selectedRetailerId = it.id },
                onQuickAddClick = { showQuickAdd = true },
                testTag = "sale_retailer_selector"
            )

            DateSelectorField(label = strings.date, dateMillis = dateMillis, onDateSelected = { dateMillis = it })

            if (saleType == SaleType.RAW) {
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
                KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            if (rawVariants.size > 1) "Available (${selectedRawVariant?.name ?: "Raw"})" else "Available Raw Stock",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(Formatters.formatWeight(effectiveRawAvailable), style = NumericBodyStyle, color = HarvestGreen)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NumericTextField(
                        value = rawQtyText,
                        onValueChange = { rawQtyText = it },
                        label = "Raw Qty (${if (rawUnit == WeightUnit.KG) "kg" else "qtl"})",
                        enableVoice = true,
                        testTag = "raw_sale_qty_input",
                        modifier = Modifier.weight(1f)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = rawUnit == WeightUnit.KG, onClick = { rawUnit = WeightUnit.KG }, label = { Text("kg") })
                        FilterChip(selected = rawUnit == WeightUnit.QUINTAL, onClick = { rawUnit = WeightUnit.QUINTAL }, label = { Text("qtl") })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NumericTextField(
                        value = rawRateText,
                        onValueChange = { rawRateText = it },
                        label = "Selling Rate (${if (rawRateBasis == RateBasis.PER_KG) "/kg" else "/qtl"})",
                        prefixText = "₹",
                        enableVoice = true,
                        testTag = "raw_sale_rate_input",
                        modifier = Modifier.weight(1f)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = rawRateBasis == RateBasis.PER_KG, onClick = { rawRateBasis = RateBasis.PER_KG }, label = { Text("/kg") })
                        FilterChip(selected = rawRateBasis == RateBasis.PER_QUINTAL, onClick = { rawRateBasis = RateBasis.PER_QUINTAL }, label = { Text("/qtl") })
                    }
                }
            } else {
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
            }

            if (insufficientMessages.isNotEmpty()) {
                KhataCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Text(
                        if (saleType == SaleType.RAW) "Insufficient Raw Stock" else "Insufficient Finished Stock",
                        fontWeight = FontWeight.Bold,
                        color = TerracottaRed
                    )
                    insufficientMessages.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TerracottaRed) }
                    if (!biz.allowNegativeStockOverride) {
                        Text(
                            "Enable Negative Stock Override in Settings (Owner) or record purchase/packing first.",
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
                    Text(if (saleType == SaleType.RAW) "Raw Weight Sold" else "Total Packets / Weight")
                    Text(
                        if (saleType == SaleType.RAW) "${Formatters.formatWeight(calc.rawQuantityGrams)} @ ${Formatters.formatRupees(calc.rawRatePerKgPaise)}/kg"
                        else "${calc.totalPackets} pkts (${Formatters.formatWeight(calc.totalWeightGrams)})",
                        style = NumericBodyStyle
                    )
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

            if (isEditing) {
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    placeholder = { Text("e.g. Corrected quantity or rate") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sale_edit_reason_input")
                )
            }

            val canOverride = biz.allowNegativeStockOverride && isOwner
            val stockBlocked = insufficientMessages.isNotEmpty() && !canOverride
            val hasValidQty = if (saleType == SaleType.RAW) rawQtyGrams > 0L else saleItems.isNotEmpty()

            Button(
                onClick = {
                    val ret = selectedRetailer ?: return@Button
                    if (insufficientMessages.isNotEmpty() && canOverride) {
                        showNegStockDialog = true
                    } else if (editingSale != null) {
                        if (saleType == SaleType.RAW) {
                            val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                            val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                            onUpdateRaw(editingSale, ret, dateMillis, rawRateBasis, rawRateInputPaise, calc, paymentMode, false, notes.trim(), editReason.trim(), rvId, rvName)
                        } else {
                            onUpdatePacked(editingSale, ret, dateMillis, saleItems, calc, paymentMode, false, notes.trim(), editReason.trim())
                        }
                    } else if (saleType == SaleType.RAW) {
                        val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                        val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                        onSaveRaw(ret, dateMillis, rawRateBasis, rawRateInputPaise, calc, paymentMode, false, notes.trim(), rvId, rvName)
                    } else {
                        onSave(ret, dateMillis, saleItems, calc, paymentMode, false, notes.trim())
                    }
                },
                enabled = !isBusy && selectedRetailer != null && hasValidQty && calc.grandTotalPaise > 0L && !stockBlocked && (!isEditing || editReason.trim().length >= 3),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("sale_save_button")
            ) {
                Text(
                    when {
                        isBusy -> "Saving..."
                        isEditing -> "Update Sale"
                        saleType == SaleType.RAW -> "Save Raw Sale"
                        else -> "${strings.save} ${strings.sale}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showQuickAdd) {
        QuickAddPartyDialog(
            title = "New Retailer / Buyer",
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
            text = { Text("This sale exceeds available stock. Owner override will be logged in Audit Log.") },
            confirmButton = {
                Button(onClick = {
                    showNegStockDialog = false
                    if (editingSale != null) {
                        if (saleType == SaleType.RAW) {
                            val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                            val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                            onUpdateRaw(editingSale, selectedRetailer, dateMillis, rawRateBasis, rawRateInputPaise, calc, paymentMode, true, notes.trim(), editReason.trim(), rvId, rvName)
                        } else {
                            onUpdatePacked(editingSale, selectedRetailer, dateMillis, saleItems, calc, paymentMode, true, notes.trim(), editReason.trim())
                        }
                    } else if (saleType == SaleType.RAW) {
                        val rvId = if (selectedRawVariant == null || selectedRawVariant.isDefault) "" else selectedRawVariant.id
                        val rvName = selectedRawVariant?.name ?: "Raw Mungfali"
                        onSaveRaw(selectedRetailer, dateMillis, rawRateBasis, rawRateInputPaise, calc, paymentMode, true, notes.trim(), rvId, rvName)
                    } else {
                        onSave(selectedRetailer, dateMillis, saleItems, calc, paymentMode, true, notes.trim())
                    }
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
    editingPayment: PaymentRecord? = null,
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
    onUpdate: (
        original: PaymentRecord,
        party: PartyRecord,
        dateMillis: Long,
        amountPaise: Long,
        mode: PaymentMode,
        referenceNumber: String,
        linkedInvoiceId: String,
        allocatedAmountPaise: Long,
        notes: String,
        reason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val isEditing = editingPayment != null
    var direction by remember {
        mutableStateOf(editingPayment?.let { PaymentDirection.fromRaw(it.direction) } ?: initialDirection)
    }
    var selectedPartyId by remember { mutableStateOf(editingPayment?.partyId ?: initialPartyId ?: "") }
    val parties = if (direction == PaymentDirection.SUPPLIER_PAYMENT) workspace.suppliers else workspace.retailers
    val selectedParty = parties.firstOrNull { it.id == selectedPartyId }

    var dateMillis by remember { mutableStateOf(editingPayment?.dateMillis ?: System.currentTimeMillis()) }
    var amountText by remember {
        mutableStateOf(editingPayment?.amountPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }
    var mode by remember { mutableStateOf(editingPayment?.let { PaymentMode.fromRaw(it.mode) } ?: PaymentMode.CASH) }
    var referenceNumber by remember { mutableStateOf(editingPayment?.referenceNumber ?: "") }
    var linkedInvoiceId by remember { mutableStateOf(editingPayment?.linkedInvoiceId ?: "") }
    var notes by remember { mutableStateOf(editingPayment?.notes ?: "") }
    var editReason by remember { mutableStateOf("") }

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
                title = {
                    Text(
                        if (isEditing) {
                            if (direction == PaymentDirection.SUPPLIER_PAYMENT) "Edit Supplier Payment" else "Edit Customer Receipt"
                        } else strings.addPayment,
                        fontWeight = FontWeight.Bold
                    )
                },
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
            if (!isEditing) {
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
            val accLabel = when (PaymentAccount.fromMode(mode)) {
                PaymentAccount.CASH -> "Affects Cash Drawer balance"
                PaymentAccount.BANK -> "Affects Bank Account balance (UPI / Transfer / Cheque)"
                PaymentAccount.OTHER -> "Tracked separately under Non-Cash / Non-Bank settlements"
            }
            Text(accLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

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

            if (isEditing) {
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    placeholder = { Text("e.g. Corrected amount or mode") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("payment_edit_reason_input")
                )
            }

            Button(
                onClick = {
                    val party = selectedParty ?: return@Button
                    val allocated = if (linkedInvoiceId.isNotBlank()) amountPaise else 0L
                    if (editingPayment != null) {
                        onUpdate(editingPayment, party, dateMillis, amountPaise, mode, referenceNumber.trim(), linkedInvoiceId, allocated, notes.trim(), editReason.trim())
                    } else {
                        onSave(direction, party, dateMillis, amountPaise, mode, referenceNumber.trim(), linkedInvoiceId, allocated, notes.trim())
                    }
                },
                enabled = !isBusy && selectedParty != null && amountPaise > 0L && (!isEditing || editReason.trim().length >= 3),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("payment_save_button")
            ) {
                Text(
                    when {
                        isBusy -> "Saving..."
                        isEditing -> "Update ${strings.payment}"
                        else -> "${strings.save} ${strings.payment}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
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
    editingExpense: ExpenseRecord? = null,
    isBusy: Boolean,
    onSave: (
        dateMillis: Long,
        category: String,
        costBucket: ExpenseBucket,
        amountPaise: Long,
        mode: PaymentMode,
        description: String,
        partyName: String,
        includedInBatchCost: Boolean,
        paidNowPaise: Long,
        paymentDateMillis: Long,
        paymentReference: String
    ) -> Unit,
    onUpdate: (
        original: ExpenseRecord,
        dateMillis: Long,
        category: String,
        costBucket: ExpenseBucket,
        amountPaise: Long,
        mode: PaymentMode,
        description: String,
        partyId: String,
        partyName: String,
        includedInBatchCost: Boolean,
        paidNowPaise: Long?,
        paymentDateMillis: Long,
        paymentReference: String,
        reason: String
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val isEditing = editingExpense != null
    val postedPaymentsForExpense = remember(editingExpense, workspace.expensePayments) {
        if (editingExpense == null) emptyList()
        else workspace.expensePayments.filter {
            it.expenseId == editingExpense.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }
    }
    val initPayment = remember(editingExpense, postedPaymentsForExpense) {
        if (editingExpense == null) null
        else postedPaymentsForExpense.firstOrNull { it.id == "epay_init_${editingExpense.id}" }
    }
    val hasMultipleOrSubsequentPayments = remember(editingExpense, postedPaymentsForExpense) {
        editingExpense != null && postedPaymentsForExpense.any { it.id != "epay_init_${editingExpense.id}" }
    }
    val existingPaidTotal = remember(postedPaymentsForExpense) {
        postedPaymentsForExpense.sumOf { it.amountPaise }
    }

    val categories = workspace.business?.expenseCategories?.ifEmpty { DEFAULT_EXPENSE_CATEGORIES } ?: DEFAULT_EXPENSE_CATEGORIES
    var selectedCategory by remember { mutableStateOf(editingExpense?.category ?: categories.first()) }
    var bucket by remember {
        mutableStateOf(
            editingExpense?.let { ExpenseBucket.fromRaw(it.costBucket) } ?: defaultBucketForCategory(categories.first())
        )
    }
    var dateMillis by remember { mutableStateOf(editingExpense?.dateMillis ?: System.currentTimeMillis()) }
    var amountText by remember {
        mutableStateOf(editingExpense?.amountPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "")
    }

    // Separated Payment Tracking
    var payStatusChoice by remember {
        mutableStateOf(
            if (editingExpense == null) ExpensePaymentStatus.PAID
            else {
                val paid = initPayment?.amountPaise ?: editingExpense.paidAmountPaise
                when {
                    paid >= editingExpense.amountPaise && editingExpense.amountPaise > 0L -> ExpensePaymentStatus.PAID
                    paid > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
                    else -> ExpensePaymentStatus.UNPAID
                }
            }
        )
    }
    var partialPaidText by remember {
        mutableStateOf(
            if (editingExpense != null) {
                val paid = initPayment?.amountPaise ?: editingExpense.paidAmountPaise
                if (paid in 1L until editingExpense.amountPaise) Formatters.paiseToInputString(paid) else ""
            } else ""
        )
    }
    var mode by remember {
        mutableStateOf(
            initPayment?.let { PaymentMode.fromRaw(it.mode) }
                ?: editingExpense?.let { PaymentMode.fromRaw(it.mode) }
                ?: PaymentMode.CASH
        )
    }
    var paymentDateMillis by remember { mutableStateOf(initPayment?.dateMillis ?: editingExpense?.dateMillis ?: System.currentTimeMillis()) }
    var paymentReference by remember { mutableStateOf(initPayment?.referenceNumber ?: "") }
    var partyName by remember { mutableStateOf(editingExpense?.partyName ?: "") }
    var description by remember { mutableStateOf(editingExpense?.description ?: "") }
    var includedInBatchCost by remember { mutableStateOf(editingExpense?.includedInBatchCost ?: false) }
    var editReason by remember { mutableStateOf("") }

    val amountPaise = Formatters.parseRupeesToPaise(amountText) ?: 0L
    val paidNowPaise = if (hasMultipleOrSubsequentPayments) {
        existingPaidTotal
    } else when (payStatusChoice) {
        ExpensePaymentStatus.PAID -> amountPaise
        ExpensePaymentStatus.PARTIALLY_PAID -> (Formatters.parseRupeesToPaise(partialPaidText) ?: 0L).coerceIn(0L, amountPaise)
        else -> 0L
    }
    val outstandingPaise = maxOf(0L, amountPaise - paidNowPaise)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "Edit ${strings.expense}" else strings.addExpense, fontWeight = FontWeight.Bold) },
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
            DateSelectorField(label = "Expense / Bill Date", dateMillis = dateMillis, onDateSelected = {
                dateMillis = it
                paymentDateMillis = it
            })

            Text("Category", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = {
                            selectedCategory = cat
                            bucket = defaultBucketForCategory(cat)
                        },
                        label = { Text(cat) }
                    )
                }
            }

            NumericTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = "Total Expense Amount",
                prefixText = "₹",
                enableVoice = true,
                testTag = "expense_amount_input",
                modifier = Modifier.fillMaxWidth()
            )

            // Payment Status Separation (Paid / Partial / Unpaid Pay Later)
            if (hasMultipleOrSubsequentPayments) {
                KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        "Multiple or subsequent expense payments exist (Total paid: ${Formatters.formatRupees(existingPaidTotal)}). Edit or delete individual payments from the entry detail view.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (amountPaise in 1L until existingPaidTotal) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Expense amount cannot be less than already paid (${Formatters.formatRupees(existingPaidTotal)}).",
                            style = MaterialTheme.typography.labelSmall,
                            color = TerracottaRed
                        )
                    }
                }
            } else {
                Text("Payment Status (Cash/Bank Impact)", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = payStatusChoice == ExpensePaymentStatus.PAID,
                        onClick = { payStatusChoice = ExpensePaymentStatus.PAID },
                        label = { Text("Paid Full") },
                        modifier = Modifier.weight(1f).testTag("expense_status_paid")
                    )
                    FilterChip(
                        selected = payStatusChoice == ExpensePaymentStatus.PARTIALLY_PAID,
                        onClick = { payStatusChoice = ExpensePaymentStatus.PARTIALLY_PAID },
                        label = { Text("Partial") },
                        modifier = Modifier.weight(1f).testTag("expense_status_partial")
                    )
                    FilterChip(
                        selected = payStatusChoice == ExpensePaymentStatus.UNPAID,
                        onClick = { payStatusChoice = ExpensePaymentStatus.UNPAID },
                        label = { Text("Unpaid") },
                        modifier = Modifier.weight(1f).testTag("expense_status_unpaid")
                    )
                }

                if (payStatusChoice == ExpensePaymentStatus.PARTIALLY_PAID) {
                    NumericTextField(
                        value = partialPaidText,
                        onValueChange = { partialPaidText = it },
                        label = "Amount Paid Now (₹)",
                        prefixText = "₹",
                        testTag = "expense_paid_now_input",
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (payStatusChoice != ExpensePaymentStatus.UNPAID) {
                    Text(strings.paymentMode, style = MaterialTheme.typography.labelLarge)
                    PaymentModeSelector(selected = mode, onSelect = { mode = it })
                    val accNote = when (PaymentAccount.fromMode(mode)) {
                        PaymentAccount.CASH -> "Reduces Cash Drawer by ${Formatters.formatRupees(paidNowPaise)}"
                        PaymentAccount.BANK -> "Reduces Bank Balance by ${Formatters.formatRupees(paidNowPaise)}"
                        PaymentAccount.OTHER -> "Tracked separately under Non-Cash / Non-Bank settlements"
                    }
                    Text(accNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DateSelectorField(label = "Payment Date", dateMillis = paymentDateMillis, onDateSelected = { paymentDateMillis = it })
                    OutlinedTextField(
                        value = paymentReference,
                        onValueChange = { paymentReference = it },
                        label = { Text("Payment Reference / Bill # (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    KhataCard(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            "Unpaid expense: counted in Profit & Loss today, does NOT reduce Cash/Bank until you record a payment later from Entries.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (amountPaise > 0L) {
                KhataCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Expense")
                        Text(Formatters.formatRupees(amountPaise), style = NumericBodyStyle)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Paid Now (Cash/Bank Outflow)")
                        Text(Formatters.formatRupees(paidNowPaise), style = NumericBodyStyle, color = HarvestGreen)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Outstanding Payable")
                        Text(
                            Formatters.formatRupees(outstandingPaise),
                            style = NumericBodyStyle,
                            color = if (outstandingPaise > 0L) TerracottaRed else HarvestGreen
                        )
                    }
                }
            }

            Text("Cost Bucket (P&L Classification)", style = MaterialTheme.typography.labelLarge)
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
                        Text("Already included in Purchase/Packing cost?", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Controls Profit & Loss ONLY (prevents double-counting). Actual payments ALWAYS reduce Cash/Bank.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = includedInBatchCost, onCheckedChange = { includedInBatchCost = it })
                }
            }

            OutlinedTextField(
                value = partyName,
                onValueChange = { partyName = it },
                label = { Text("Payee / Transporter / Vendor (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description / Notes") },
                modifier = Modifier.fillMaxWidth()
            )

            if (isEditing) {
                OutlinedTextField(
                    value = editReason,
                    onValueChange = { editReason = it },
                    label = { Text("Reason for edit *") },
                    placeholder = { Text("e.g. Corrected amount or category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("expense_edit_reason_input")
                )
            }

            val partialValid = hasMultipleOrSubsequentPayments || payStatusChoice != ExpensePaymentStatus.PARTIALLY_PAID || (paidNowPaise > 0L && paidNowPaise < amountPaise)
            val amountCoversPaid = !hasMultipleOrSubsequentPayments || amountPaise >= existingPaidTotal

            Button(
                onClick = {
                    if (editingExpense != null) {
                        onUpdate(
                            editingExpense, dateMillis, selectedCategory, bucket, amountPaise, mode,
                            description.trim(), editingExpense.partyId, partyName.trim(), includedInBatchCost,
                            if (hasMultipleOrSubsequentPayments) null else paidNowPaise,
                            paymentDateMillis, paymentReference.trim(), editReason.trim()
                        )
                    } else {
                        onSave(
                            dateMillis, selectedCategory, bucket, amountPaise, mode,
                            description.trim(), partyName.trim(), includedInBatchCost,
                            paidNowPaise, paymentDateMillis, paymentReference.trim()
                        )
                    }
                },
                enabled = !isBusy && amountPaise > 0L && partialValid && amountCoversPaid && (!isEditing || editReason.trim().length >= 3),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("expense_save_button")
            ) {
                Text(
                    when {
                        isBusy -> "Saving..."
                        isEditing -> "Update ${strings.expense}"
                        else -> "${strings.save} ${strings.expense}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun defaultBucketForCategory(cat: String): ExpenseBucket = when {
    cat.contains("Incoming", true) || cat.contains("Loading", true) || cat.contains("Mandi", true) -> ExpenseBucket.DIRECT_PURCHASE
    cat.contains("Pack", true) || cat.contains("Pouch", true) || cat.contains("Bag", true) -> ExpenseBucket.PACKING
    cat.contains("Delivery", true) || cat.contains("Commission", true) || cat.contains("Retailer", true) -> ExpenseBucket.SELLING_DISTRIBUTION
    cat.contains("Repair", true) || cat.contains("Misc", true) -> ExpenseBucket.OTHER
    else -> ExpenseBucket.OPERATING
}
