package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ExportManager
import com.example.domain.Formatters
import com.example.domain.LedgerRow
import com.example.domain.RetailerSummary
import com.example.domain.SupplierSummary
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.KhataCard
import com.example.ui.components.NumericTextField
import com.example.ui.theme.HarvestGreen
import com.example.ui.theme.NumericBodyStyle
import com.example.ui.theme.NumericDisplayStyle
import com.example.ui.theme.TerracottaRed

@Composable
fun PartiesScreen(
    strings: AppStrings,
    supplierSummaries: List<SupplierSummary>,
    retailerSummaries: List<RetailerSummary>,
    products: List<ProductRecord>,
    canWrite: Boolean,
    onSaveParty: (
        isSupplier: Boolean,
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        location: String,
        gstin: String,
        openingBalancePaise: Long,
        notes: String
    ) -> Unit,
    onQuickPurchaseForSupplier: (String) -> Unit,
    onQuickSaleForRetailer: (String) -> Unit,
    onQuickPaymentForParty: (PaymentDirection, String) -> Unit,
    onRecordReturn: (
        returnType: ReturnType,
        party: PartyRecord,
        product: ProductRecord?,
        qtyGrams: Long,
        packets: Long,
        amountPaise: Long,
        reason: String
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Suppliers, 1 = Retailers
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, PENDING, SETTLED
    var sortMode by remember { mutableStateOf("PENDING") } // NAME, PENDING, VALUE
    var showPartyEditor by remember { mutableStateOf<Pair<Boolean, PartyRecord?>?>(null) }
    var openSupplierId by remember { mutableStateOf<String?>(null) }
    var openRetailerId by remember { mutableStateOf<String?>(null) }

    val openSupplier = supplierSummaries.firstOrNull { it.supplier.id == openSupplierId }
    val openRetailer = retailerSummaries.firstOrNull { it.retailer.id == openRetailerId }

    if (openSupplier != null) {
        PartyLedgerDetailScreen(
            isSupplier = true,
            party = openSupplier.supplier,
            totalTransactionsLabel = "${openSupplier.purchaseCount} purchases • ${Formatters.formatWeight(openSupplier.totalPurchasedGrams)}",
            totalValuePaise = openSupplier.totalPurchaseValuePaise,
            totalSettledPaise = openSupplier.totalPaidPaise,
            pendingBalancePaise = openSupplier.currentPayablePaise,
            ledgerRows = openSupplier.ledgerRows,
            products = products,
            canWrite = canWrite,
            onPrimaryAction = { onQuickPurchaseForSupplier(openSupplier.supplier.id) },
            onPaymentAction = { onQuickPaymentForParty(PaymentDirection.SUPPLIER_PAYMENT, openSupplier.supplier.id) },
            onEditParty = { showPartyEditor = true to openSupplier.supplier },
            onRecordReturn = { retType, prod, grams, pkts, amt, reason ->
                onRecordReturn(retType, openSupplier.supplier, prod, grams, pkts, amt, reason)
            },
            onBack = { openSupplierId = null }
        )
    } else if (openRetailer != null) {
        PartyLedgerDetailScreen(
            isSupplier = false,
            party = openRetailer.retailer,
            totalTransactionsLabel = "${openRetailer.saleCount} bills • ${openRetailer.totalPacketsSold} pkts • ${Formatters.formatWeight(openRetailer.totalWeightSoldGrams)}",
            totalValuePaise = openRetailer.totalSalesValuePaise,
            totalSettledPaise = openRetailer.totalReceivedPaise,
            pendingBalancePaise = openRetailer.currentReceivablePaise,
            ledgerRows = openRetailer.ledgerRows,
            products = products,
            canWrite = canWrite,
            onPrimaryAction = { onQuickSaleForRetailer(openRetailer.retailer.id) },
            onPaymentAction = { onQuickPaymentForParty(PaymentDirection.RETAILER_RECEIPT, openRetailer.retailer.id) },
            onEditParty = { showPartyEditor = false to openRetailer.retailer },
            onRecordReturn = { retType, prod, grams, pkts, amt, reason ->
                onRecordReturn(retType, openRetailer.retailer, prod, grams, pkts, amt, reason)
            },
            onBack = { openRetailerId = null }
        )
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            TabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = { Text("${strings.suppliers} (${supplierSummaries.size})") },
                    modifier = Modifier.testTag("parties_suppliers_tab")
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = { Text("${strings.retailers} (${retailerSummaries.size})") },
                    modifier = Modifier.testTag("parties_retailers_tab")
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search name or phone...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (canWrite) {
                        FilledTonalButton(
                            onClick = { showPartyEditor = (activeTab == 0) to null },
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("parties_add_button")
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = "Add Party")
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ALL" to strings.allParties, "PENDING" to strings.pendingOnly, "SETTLED" to strings.settledOnly).forEach { (code, lbl) ->
                            FilterChip(selected = filterMode == code, onClick = { filterMode = code }, label = { Text(lbl) })
                        }
                    }
                    TextButton(onClick = {
                        sortMode = when (sortMode) {
                            "PENDING" -> "VALUE"
                            "VALUE" -> "NAME"
                            else -> "PENDING"
                        }
                    }) {
                        Text("Sort: $sortMode", style = MaterialTheme.typography.labelMedium)
                    }
                }

                val q = searchQuery.trim().lowercase()
                if (activeTab == 0) {
                    val list = supplierSummaries.filter { s ->
                        val qOk = q.isEmpty() || s.supplier.name.lowercase().contains(q) || s.supplier.phone.contains(q)
                        val fOk = when (filterMode) {
                            "PENDING" -> s.currentPayablePaise > 0L
                            "SETTLED" -> s.currentPayablePaise <= 0L
                            else -> true
                        }
                        qOk && fOk
                    }.let { items ->
                        when (sortMode) {
                            "VALUE" -> items.sortedByDescending { it.totalPurchaseValuePaise }
                            "NAME" -> items.sortedBy { it.supplier.name.lowercase() }
                            else -> items.sortedByDescending { it.currentPayablePaise }
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(top = 6.dp, bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (list.isEmpty()) {
                            item {
                                KhataCard(Modifier.fillMaxWidth()) {
                                    Text("No suppliers found. Tap '+' to add a supplier.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else {
                            items(list, key = { it.supplier.id }) { s ->
                                PartySummaryCard(
                                    name = s.supplier.name,
                                    phone = s.supplier.phone,
                                    subText = "${s.purchaseCount} purchases • ${Formatters.formatWeight(s.totalPurchasedGrams)}",
                                    pendingLabel = "Payable",
                                    pendingPaise = s.currentPayablePaise,
                                    onClick = { openSupplierId = s.supplier.id }
                                )
                            }
                        }
                    }
                } else {
                    val list = retailerSummaries.filter { r ->
                        val qOk = q.isEmpty() || r.retailer.name.lowercase().contains(q) || r.retailer.phone.contains(q)
                        val fOk = when (filterMode) {
                            "PENDING" -> r.currentReceivablePaise > 0L
                            "SETTLED" -> r.currentReceivablePaise <= 0L
                            else -> true
                        }
                        qOk && fOk
                    }.let { items ->
                        when (sortMode) {
                            "VALUE" -> items.sortedByDescending { it.totalSalesValuePaise }
                            "NAME" -> items.sortedBy { it.retailer.name.lowercase() }
                            else -> items.sortedByDescending { it.currentReceivablePaise }
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(top = 6.dp, bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (list.isEmpty()) {
                            item {
                                KhataCard(Modifier.fillMaxWidth()) {
                                    Text("No retailers found. Tap '+' to add a retailer.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        } else {
                            items(list, key = { it.retailer.id }) { r ->
                                PartySummaryCard(
                                    name = r.retailer.name,
                                    phone = r.retailer.phone,
                                    subText = "${r.saleCount} bills • ${r.totalPacketsSold} pkts",
                                    pendingLabel = "Pending",
                                    pendingPaise = r.currentReceivablePaise,
                                    onClick = { openRetailerId = r.retailer.id }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    showPartyEditor?.let { (isSupplier, existing) ->
        PartyEditorDialog(
            isSupplier = isSupplier,
            existing = existing,
            onDismiss = { showPartyEditor = null },
            onSave = { name, phone, address, location, gstin, openingPaise, notes ->
                showPartyEditor = null
                onSaveParty(isSupplier, existing?.id, name, phone, address, location, gstin, openingPaise, notes)
            }
        )
    }
}

@Composable
private fun PartySummaryCard(
    name: String,
    phone: String,
    subText: String,
    pendingLabel: String,
    pendingPaise: Long,
    onClick: () -> Unit
) {
    KhataCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (phone.isNotBlank()) {
                    Text(phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(subText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(pendingLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    Formatters.formatRupees(pendingPaise),
                    style = NumericBodyStyle,
                    color = if (pendingPaise > 0L) TerracottaRed else HarvestGreen
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartyLedgerDetailScreen(
    isSupplier: Boolean,
    party: PartyRecord,
    totalTransactionsLabel: String,
    totalValuePaise: Long,
    totalSettledPaise: Long,
    pendingBalancePaise: Long,
    ledgerRows: List<LedgerRow>,
    products: List<ProductRecord>,
    canWrite: Boolean,
    onPrimaryAction: () -> Unit,
    onPaymentAction: () -> Unit,
    onEditParty: () -> Unit,
    onRecordReturn: (ReturnType, ProductRecord?, Long, Long, Long, String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var showReturnDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(party.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (isSupplier) "Supplier Ledger" else "Retailer Ledger", style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (party.phone.isNotBlank()) {
                        IconButton(onClick = {
                            val msg = "Namaste ${party.name}, current pending balance in Mungfali Khata is ${Formatters.formatRupees(pendingBalancePaise)}."
                            ExportManager.openWhatsAppChat(context, party.phone, msg)
                        }) {
                            Icon(Icons.Default.Chat, contentDescription = "WhatsApp")
                        }
                    }
                    if (canWrite) {
                        IconButton(onClick = onEditParty) { Icon(Icons.Default.Edit, contentDescription = "Edit Party") }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                KhataCard(Modifier.fillMaxWidth()) {
                    Text(totalTransactionsLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(if (isSupplier) "Total Purchases" else "Total Sales", style = MaterialTheme.typography.labelSmall)
                            Text(Formatters.formatRupees(totalValuePaise), style = NumericBodyStyle)
                        }
                        Column {
                            Text(if (isSupplier) "Total Paid" else "Total Recd", style = MaterialTheme.typography.labelSmall)
                            Text(Formatters.formatRupees(totalSettledPaise), style = NumericBodyStyle, color = HarvestGreen)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Pending", style = MaterialTheme.typography.labelSmall)
                            Text(
                                Formatters.formatRupees(pendingBalancePaise),
                                style = NumericDisplayStyle,
                                color = if (pendingBalancePaise > 0L) TerracottaRed else HarvestGreen
                            )
                        }
                    }
                }
            }

            if (canWrite) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onPrimaryAction, modifier = Modifier.weight(1f)) {
                            Text(if (isSupplier) "+ Purchase" else "+ Sale")
                        }
                        FilledTonalButton(onClick = onPaymentAction, modifier = Modifier.weight(1f)) {
                            Text(if (isSupplier) "Pay" else "Receive")
                        }
                        OutlinedButton(onClick = { showReturnDialog = true }) {
                            Text("Return")
                        }
                    }
                }
            }

            item {
                Text("Running Balance Ledger", style = MaterialTheme.typography.titleMedium)
            }

            items(ledgerRows.reversed(), key = { "${it.entryType}_${it.id}" }) { row ->
                KhataCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(row.particulars, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(Formatters.formatFullDate(row.dateMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (row.debitPaise > 0L) {
                                Text("+${Formatters.formatRupees(row.debitPaise)}", style = NumericBodyStyle, color = TerracottaRed)
                            }
                            if (row.creditPaise > 0L) {
                                Text("-${Formatters.formatRupees(row.creditPaise)}", style = NumericBodyStyle, color = HarvestGreen)
                            }
                            Text("Bal: ${Formatters.formatRupees(row.runningBalancePaise)}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (showReturnDialog) {
        ReturnEntryDialog(
            isPurchaseReturn = isSupplier,
            partyName = party.name,
            products = products,
            onDismiss = { showReturnDialog = false },
            onSave = { retType, prod, grams, pkts, amt, reason ->
                showReturnDialog = false
                onRecordReturn(retType, prod, grams, pkts, amt, reason)
            }
        )
    }
}

@Composable
private fun PartyEditorDialog(
    isSupplier: Boolean,
    existing: PartyRecord?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, Long, String) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var location by remember { mutableStateOf(existing?.location ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var gstin by remember { mutableStateOf(existing?.gstin ?: "") }
    var openingText by remember { mutableStateOf(existing?.openingBalancePaise?.takeIf { it != 0L }?.let { Formatters.paiseToInputString(it) } ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${if (existing == null) "Add" else "Edit"} ${if (isSupplier) "Supplier" else "Retailer"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone / WhatsApp") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Village / Mandi / Market") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                NumericTextField(value = openingText, onValueChange = { openingText = it }, label = "Opening Balance (₹)", prefixText = "₹", modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("GSTIN (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val openPaise = Formatters.parseRupeesToPaise(openingText) ?: 0L
                    onSave(name.trim(), phone.trim(), address.trim(), location.trim(), gstin.trim(), openPaise, notes.trim())
                },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ReturnEntryDialog(
    isPurchaseReturn: Boolean,
    partyName: String,
    products: List<ProductRecord>,
    onDismiss: () -> Unit,
    onSave: (ReturnType, ProductRecord?, Long, Long, Long, String) -> Unit
) {
    var isRawSaleReturn by remember { mutableStateOf(false) }
    var selectedProdId by remember { mutableStateOf(products.firstOrNull()?.id ?: "") }
    var qtyKgText by remember { mutableStateOf("") }
    var packetsText by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isPurchaseReturn) "Purchase Return — $partyName" else "Sale Return — $partyName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isPurchaseReturn) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isRawSaleReturn,
                            onClick = { isRawSaleReturn = false },
                            label = { Text("Packed Packets") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = isRawSaleReturn,
                            onClick = { isRawSaleReturn = true },
                            label = { Text("Raw Mungfali") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (!isPurchaseReturn && !isRawSaleReturn && products.isNotEmpty()) {
                    FlowRowProducts(products = products.filter { it.active }, selectedId = selectedProdId, onSelect = { selectedProdId = it.id })
                    NumericTextField(value = packetsText, onValueChange = { packetsText = it }, label = "Packets Returned", allowDecimal = false, modifier = Modifier.fillMaxWidth())
                } else {
                    NumericTextField(value = qtyKgText, onValueChange = { qtyKgText = it }, label = "Raw Qty Returned (kg)", modifier = Modifier.fillMaxWidth())
                }
                NumericTextField(value = amountText, onValueChange = { amountText = it }, label = "Credit / Return Amount", prefixText = "₹", modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val amt = Formatters.parseRupeesToPaise(amountText) ?: 0L
            Button(
                onClick = {
                    val retType = when {
                        isPurchaseReturn -> ReturnType.PURCHASE_RETURN
                        isRawSaleReturn -> ReturnType.RAW_SALE_RETURN
                        else -> ReturnType.SALE_RETURN
                    }
                    val prod = if (retType == ReturnType.SALE_RETURN) products.firstOrNull { it.id == selectedProdId } else null
                    val pkts = if (retType == ReturnType.SALE_RETURN) (packetsText.toLongOrNull() ?: 0L) else 0L
                    val grams = if (retType == ReturnType.SALE_RETURN) {
                        pkts * (prod?.packetWeightGrams ?: 0L)
                    } else {
                        Formatters.parseWeightToGrams(qtyKgText, WeightUnit.KG) ?: 0L
                    }
                    onSave(retType, prod, grams, pkts, amt, reason.trim())
                },
                enabled = amt > 0L && reason.isNotBlank()
            ) { Text("Record Return") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
