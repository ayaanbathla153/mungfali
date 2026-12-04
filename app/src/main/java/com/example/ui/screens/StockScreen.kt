package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.FinishedProductStock
import com.example.domain.Formatters
import com.example.domain.RawStockSummary
import com.example.domain.RawVariantStockSummary
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.KhataCard
import com.example.ui.components.NumericTextField
import com.example.ui.theme.HarvestGreen
import com.example.ui.theme.NumericBodyStyle
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.TerracottaRed

@Composable
fun StockScreen(
    strings: AppStrings,
    rawStock: RawStockSummary,
    rawVariantStock: List<RawVariantStockSummary> = emptyList(),
    finishedStock: List<FinishedProductStock>,
    products: List<ProductRecord>,
    movements: List<InventoryMovementRecord>,
    canWrite: Boolean,
    onSaveRawVariant: (
        existingId: String?,
        name: String,
        defaultUnit: WeightUnit,
        openingStockGrams: Long,
        openingStockValuePaise: Long,
        notes: String,
        active: Boolean
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onSaveProduct: (
        existingId: String?,
        name: String,
        category: String,
        packetWeightGrams: Long,
        packagingType: String,
        packagingCostPerPacketPaise: Long,
        defaultSellingRatePaise: Long,
        openingPackets: Long,
        openingCostPerPacketPaise: Long,
        defaultRawMaterialCostPerPacketPaise: Long,
        defaultLabourCostPerPacketPaise: Long
    ) -> Unit,
    onSaveAdjustment: (
        stockType: StockType,
        product: ProductRecord?,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        reason: String,
        rawVariantId: String,
        rawVariantName: String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Stock, 1 = Products, 2 = History
    var editingProduct by remember { mutableStateOf<ProductRecord?>(null) }
    var showAddProduct by remember { mutableStateOf(false) }
    var editingRawVariant by remember { mutableStateOf<RawMaterialVariantRecord?>(null) }
    var showAddRawVariant by remember { mutableStateOf(false) }
    var showAdjustDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Stock") })
            Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Products") })
            Tab(selected = activeTab == 2, onClick = { activeTab = 2 }, text = { Text("History") })
        }

        when (activeTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        KhataCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(strings.rawStock, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (canWrite) {
                                    TextButton(onClick = { showAdjustDialog = true }, modifier = Modifier.testTag("stock_adjust_button")) {
                                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Adjust")
                                    }
                                }
                            }
                            Text(
                                Formatters.formatWeight(rawStock.availableGrams),
                                style = NumericDisplayStyle,
                                color = if (rawStock.availableGrams < 0L) TerracottaRed else HarvestGreen
                            )
                            Text(
                                "Valuation: ${Formatters.formatRupees(rawStock.valuationPaise)} • Avg: ${Formatters.formatRupees(rawStock.avgCostPerKgPaise)}/kg",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Opening: ${Formatters.formatWeight(rawStock.openingGrams)}", style = MaterialTheme.typography.labelSmall)
                                Text("Bought: ${Formatters.formatWeight(rawStock.purchasedGrams)}", style = MaterialTheme.typography.labelSmall)
                                Text("Packed: ${Formatters.formatWeight(rawStock.consumedInPackingGrams)}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Raw Material Variants", style = MaterialTheme.typography.titleMedium)
                            if (canWrite) {
                                TextButton(
                                    onClick = { showAddRawVariant = true },
                                    modifier = Modifier.testTag("stock_add_raw_variant_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Variant")
                                }
                            }
                        }
                    }

                    items(rawVariantStock, key = { it.variant.id }) { item ->
                        KhataCard(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.variant.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Unit: ${item.variant.defaultUnit} • Avg ${Formatters.formatRupees(item.summary.avgCostPerKgPaise)}/kg",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Bought: ${Formatters.formatWeight(item.summary.purchasedGrams)} • Packed: ${Formatters.formatWeight(item.summary.consumedInPackingGrams)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        Formatters.formatWeight(item.summary.availableGrams),
                                        style = NumericBodyStyle,
                                        color = if (item.summary.availableGrams < 0L) TerracottaRed else HarvestGreen
                                    )
                                    Text(
                                        Formatters.formatRupees(item.summary.valuationPaise),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (canWrite && !item.variant.isDefault) {
                                    IconButton(onClick = { editingRawVariant = item.variant }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit raw variant")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(strings.finishedStock, style = MaterialTheme.typography.titleMedium)
                    }

                    items(finishedStock, key = { it.product.id }) { item ->
                        KhataCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.product.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${Formatters.formatPacketWeight(item.product.packetWeightGrams)} • Cost ${Formatters.formatRupees(item.avgCostPerPacketPaise, true)}/pkt",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Packed: ${item.producedPackets} • Sold: ${item.soldPackets}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "${item.availablePackets} pkts",
                                        style = NumericBodyStyle,
                                        color = if (item.availablePackets < 0L) TerracottaRed else HarvestGreen
                                    )
                                    Text(
                                        Formatters.formatWeight(item.availableWeightGrams),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Text(
                                        Formatters.formatRupees(item.valuationPaise),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canWrite) {
                        item {
                            Button(
                                onClick = { showAddProduct = true },
                                modifier = Modifier.fillMaxWidth().testTag("stock_add_product_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.addProduct)
                            }
                        }
                    }
                    items(products, key = { it.id }) { prod ->
                        KhataCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(prod.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${Formatters.formatPacketWeight(prod.packetWeightGrams)} • ${prod.packagingType} • Sell: ${Formatters.formatRupees(prod.defaultSellingRatePaise)}/pkt",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (prod.defaultRawMaterialCostPerPacketPaise > 0L || prod.packagingCostPerPacketPaise > 0L || prod.defaultLabourCostPerPacketPaise > 0L) {
                                        Text(
                                            "Defaults/pkt: Raw ${Formatters.formatRupees(prod.defaultRawMaterialCostPerPacketPaise, true)} • Pkg ${Formatters.formatRupees(prod.packagingCostPerPacketPaise, true)} • Labour ${Formatters.formatRupees(prod.defaultLabourCostPerPacketPaise, true)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (canWrite) {
                                    IconButton(onClick = { editingProduct = prod }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit product")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (movements.isEmpty()) {
                        item {
                            KhataCard(Modifier.fillMaxWidth()) {
                                Text("No stock movements recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(movements.take(100), key = { it.id }) { mv ->
                            KhataCard(Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text(mv.movementType.replace('_', ' '), style = MaterialTheme.typography.titleSmall)
                                        Text(mv.productName.ifBlank { mv.stockType }, style = MaterialTheme.typography.bodySmall)
                                        if (mv.reason.isNotBlank()) {
                                            Text(mv.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text("${Formatters.formatShortDate(mv.dateMillis)} • ${mv.createdByMemberName}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        val deltaText = if (mv.packetsDelta != 0L) {
                                            "${if (mv.packetsDelta > 0) "+" else ""}${mv.packetsDelta} pkts"
                                        } else {
                                            "${if (mv.quantityGramsDelta > 0) "+" else ""}${Formatters.formatWeight(mv.quantityGramsDelta)}"
                                        }
                                        Text(
                                            deltaText,
                                            style = NumericBodyStyle,
                                            color = if (mv.packetsDelta < 0 || mv.quantityGramsDelta < 0) TerracottaRed else HarvestGreen
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddProduct || editingProduct != null) {
        ProductEditorDialog(
            existing = editingProduct,
            onDismiss = { showAddProduct = false; editingProduct = null },
            onSave = { name, cat, grams, pkgType, rawCost, pkgCost, labourCost, sellRate, openPkts, openCost ->
                val exId = editingProduct?.id
                showAddProduct = false
                editingProduct = null
                onSaveProduct(exId, name, cat, grams, pkgType, pkgCost, sellRate, openPkts, openCost, rawCost, labourCost)
            }
        )
    }

    if (showAddRawVariant || editingRawVariant != null) {
        RawVariantEditorDialog(
            existing = editingRawVariant,
            onDismiss = { showAddRawVariant = false; editingRawVariant = null },
            onSave = { name, unit, openGrams, openValPaise, notes, active ->
                val exId = editingRawVariant?.id
                showAddRawVariant = false
                editingRawVariant = null
                onSaveRawVariant(exId, name, unit, openGrams, openValPaise, notes, active)
            }
        )
    }

    if (showAdjustDialog) {
        StockAdjustmentDialog(
            products = products.filter { it.active },
            rawVariants = rawVariantStock.map { it.variant }.filter { it.active },
            onDismiss = { showAdjustDialog = false },
            onSave = { stockType, prod, gramsDelta, pktsDelta, costPaise, reason, rawVarId, rawVarName ->
                showAdjustDialog = false
                onSaveAdjustment(stockType, prod, gramsDelta, pktsDelta, costPaise, reason, rawVarId, rawVarName)
            }
        )
    }
}

@Composable
private fun RawVariantEditorDialog(
    existing: RawMaterialVariantRecord?,
    onDismiss: () -> Unit,
    onSave: (String, WeightUnit, Long, Long, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var unit by remember { mutableStateOf(WeightUnit.fromRaw(existing?.defaultUnit)) }
    var openKgText by remember {
        mutableStateOf(
            existing?.openingStockGrams?.takeIf { it > 0L }?.let { (it / 1000.0).toString() } ?: ""
        )
    }
    var openValText by remember {
        mutableStateOf(
            existing?.openingStockValuePaise?.takeIf { it > 0L }?.let { Formatters.paiseToInputString(it) } ?: ""
        )
    }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var active by remember { mutableStateOf(existing?.active ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Raw-Material Variant" else "Edit Raw Variant") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Variant Name * (e.g. Bold / G20)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("raw_variant_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = unit == WeightUnit.KG, onClick = { unit = WeightUnit.KG }, label = { Text("KG") })
                    FilterChip(selected = unit == WeightUnit.QUINTAL, onClick = { unit = WeightUnit.QUINTAL }, label = { Text("QUINTAL") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(
                        value = openKgText,
                        onValueChange = { openKgText = it },
                        label = "Opening Stock (kg)",
                        modifier = Modifier.weight(1f)
                    )
                    NumericTextField(
                        value = openValText,
                        onValueChange = { openValText = it },
                        label = "Opening Value",
                        prefixText = "₹",
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (grade/quality)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (existing != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = active, onCheckedChange = { active = it })
                        Text("Active")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val openGrams = Formatters.parseWeightToGrams(openKgText, WeightUnit.KG) ?: 0L
                    val openVal = Formatters.parseRupeesToPaise(openValText) ?: 0L
                    onSave(name.trim(), unit, openGrams, openVal, notes.trim(), active)
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("raw_variant_save_button")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ProductEditorDialog(
    existing: ProductRecord?,
    onDismiss: () -> Unit,
    onSave: (String, String, Long, String, Long, Long, Long, Long, Long, Long) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var weightGramsText by remember { mutableStateOf(existing?.packetWeightGrams?.toString() ?: "500") }
    var packagingType by remember { mutableStateOf(existing?.packagingType ?: "Pouch") }
    var rawCostText by remember { mutableStateOf(existing?.defaultRawMaterialCostPerPacketPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var pkgCostText by remember { mutableStateOf(existing?.packagingCostPerPacketPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var labourCostText by remember { mutableStateOf(existing?.defaultLabourCostPerPacketPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var sellRateText by remember { mutableStateOf(existing?.defaultSellingRatePaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var openPktsText by remember { mutableStateOf(existing?.openingPackets?.takeIf { it > 0 }?.toString() ?: "") }
    var openCostText by remember { mutableStateOf(existing?.openingCostPerPacketPaise?.takeIf { it > 0 }?.let { Formatters.paiseToInputString(it) } ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Product / Packet Size" else "Edit Product") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Product Name * (e.g. Mungfali 1kg)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(value = weightGramsText, onValueChange = { weightGramsText = it }, label = "Weight (g) *", allowDecimal = false, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = packagingType, onValueChange = { packagingType = it }, label = { Text("Packaging") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Default Costs per Packet (prefilled in Packing)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(value = rawCostText, onValueChange = { rawCostText = it }, label = "Raw Mat/pkt", prefixText = "₹", modifier = Modifier.weight(1f))
                    NumericTextField(value = pkgCostText, onValueChange = { pkgCostText = it }, label = "Pkg Cost/pkt", prefixText = "₹", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(value = labourCostText, onValueChange = { labourCostText = it }, label = "Labour/pkt", prefixText = "₹", modifier = Modifier.weight(1f))
                    NumericTextField(value = sellRateText, onValueChange = { sellRateText = it }, label = "Sell Rate/pkt", prefixText = "₹", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericTextField(value = openPktsText, onValueChange = { openPktsText = it }, label = "Opening Pkts", allowDecimal = false, modifier = Modifier.weight(1f))
                    NumericTextField(value = openCostText, onValueChange = { openCostText = it }, label = "Open Cost/pkt", prefixText = "₹", modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            val grams = weightGramsText.toLongOrNull() ?: 0L
            Button(
                onClick = {
                    onSave(
                        name.trim(),
                        "Mungfali",
                        grams,
                        packagingType.trim().ifBlank { "Pouch" },
                        Formatters.parseRupeesToPaise(rawCostText) ?: 0L,
                        Formatters.parseRupeesToPaise(pkgCostText) ?: 0L,
                        Formatters.parseRupeesToPaise(labourCostText) ?: 0L,
                        Formatters.parseRupeesToPaise(sellRateText) ?: 0L,
                        openPktsText.toLongOrNull() ?: 0L,
                        Formatters.parseRupeesToPaise(openCostText) ?: 0L
                    )
                },
                enabled = name.isNotBlank() && grams > 0L
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StockAdjustmentDialog(
    products: List<ProductRecord>,
    rawVariants: List<RawMaterialVariantRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (StockType, ProductRecord?, Long, Long, Long, String, String, String) -> Unit
) {
    var stockType by remember { mutableStateOf(StockType.RAW) }
    var isIncrease by remember { mutableStateOf(false) }
    var selectedProdId by remember { mutableStateOf(products.firstOrNull()?.id ?: "") }
    var selectedRawVarId by remember { mutableStateOf(rawVariants.firstOrNull()?.id ?: RawMaterialVariantRecord.DEFAULT_VARIANT_ID) }
    var qtyText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stock Adjustment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = stockType == StockType.RAW, onClick = { stockType = StockType.RAW }, label = { Text("Raw Stock") })
                    FilterChip(selected = stockType == StockType.FINISHED, onClick = { stockType = StockType.FINISHED }, label = { Text("Finished Pkts") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isIncrease, onClick = { isIncrease = false }, label = { Text("Reduce (-)") })
                    FilterChip(selected = isIncrease, onClick = { isIncrease = true }, label = { Text("Increase (+)") })
                }
                if (stockType == StockType.RAW && rawVariants.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rawVariants.forEach { rv ->
                            FilterChip(
                                selected = selectedRawVarId == rv.id,
                                onClick = { selectedRawVarId = rv.id },
                                label = { Text(rv.name) }
                            )
                        }
                    }
                }
                if (stockType == StockType.FINISHED && products.isNotEmpty()) {
                    FlowRowProducts(products = products, selectedId = selectedProdId, onSelect = { selectedProdId = it.id })
                }
                NumericTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = if (stockType == StockType.RAW) "Quantity (kg)" else "Packets",
                    allowDecimal = stockType == StockType.RAW,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Mandatory Reason (e.g. Spoilage, Audit) *") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sign = if (isIncrease) 1L else -1L
                    if (stockType == StockType.RAW) {
                        val g = Formatters.parseWeightToGrams(qtyText, WeightUnit.KG) ?: 0L
                        val rv = rawVariants.firstOrNull { it.id == selectedRawVarId }
                        val rvId = if (rv == null || rv.isDefault) "" else rv.id
                        onSave(StockType.RAW, null, g * sign, 0L, 0L, reason.trim(), rvId, rv?.name ?: "Raw Mungfali")
                    } else {
                        val prod = products.firstOrNull { it.id == selectedProdId }
                        val pkts = qtyText.toLongOrNull() ?: 0L
                        val g = pkts * (prod?.packetWeightGrams ?: 0L)
                        onSave(StockType.FINISHED, prod, g * sign, pkts * sign, 0L, reason.trim(), "", "")
                    }
                },
                enabled = qtyText.isNotBlank() && reason.isNotBlank()
            ) { Text("Apply Adjustment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
