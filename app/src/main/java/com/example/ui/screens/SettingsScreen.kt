package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import com.example.data.AppThemeMode
import com.example.data.ExportManager
import com.example.data.GoogleSheetsSyncManager
import com.example.domain.CashBankEstimate
import com.example.domain.Formatters
import com.example.i18n.AppStrings
import com.example.model.*
import com.example.ui.components.DateSelectorField
import com.example.ui.components.KhataCard
import com.example.ui.components.NumericTextField
import com.example.ui.components.khataTextFieldColors
import com.example.ui.theme.KhataTheme
import com.example.ui.theme.NumericBodyStyle
import com.example.viewmodel.BusinessWorkspaceData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    strings: AppStrings,
    workspace: BusinessWorkspaceData,
    cashBankEstimate: CashBankEstimate,
    themeMode: AppThemeMode,
    onChangeThemeMode: (AppThemeMode) -> Unit,
    onCustomizeDashboard: () -> Unit = {},
    isOwner: Boolean,
    isBusy: Boolean,
    onUpdateSettings: (Map<String, Any>, String) -> Unit,
    onSaveMember: (existingId: String?, name: String, role: MemberRole, pin: String, active: Boolean) -> Unit,
    onGeneratePairingCode: ((String) -> Unit) -> Unit,
    onApproveDeviceRequest: (JoinRequest) -> Unit,
    onCreateSeason: (name: String, startMillis: Long, endMillis: Long) -> Unit,
    onRecordCashFlow: (CashFlowType, String, Long, String) -> Unit,
    onRetrySheetsSync: (reconcileAll: Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val biz = workspace.business ?: return
    val kc = KhataTheme.colors
    val cs = MaterialTheme.colorScheme

    var businessName by remember(biz.name) { mutableStateOf(biz.name) }
    var phone by remember(biz.phone) { mutableStateOf(biz.phone) }
    var address by remember(biz.address) { mutableStateOf(biz.address) }
    var gstEnabled by remember(biz.gstEnabled) { mutableStateOf(biz.gstEnabled) }
    var gstin by remember(biz.gstin) { mutableStateOf(biz.gstin) }
    var allowNegOverride by remember(biz.allowNegativeStockOverride) { mutableStateOf(biz.allowNegativeStockOverride) }
    var openRawKg by remember(biz.openingRawStockGrams) { mutableStateOf(if (biz.openingRawStockGrams > 0L) (biz.openingRawStockGrams / 1000.0).toString() else "") }
    var openRawVal by remember(biz.openingRawStockValuePaise) { mutableStateOf(Formatters.paiseToInputString(biz.openingRawStockValuePaise)) }
    var openCash by remember(biz.openingCashPaise) { mutableStateOf(Formatters.paiseToInputString(biz.openingCashPaise)) }
    var openBank by remember(biz.openingBankPaise) { mutableStateOf(Formatters.paiseToInputString(biz.openingBankPaise)) }
    var openingAsOfMillis by remember(biz.openingBalancesAsOfMillis) { mutableStateOf(biz.openingBalancesAsOfMillis) }
    var sheetsWebhookUrl by remember(biz.sheetsWebhookUrl) { mutableStateOf(biz.sheetsWebhookUrl) }
    var sheetsSpreadsheetId by remember(biz.sheetsSpreadsheetId) { mutableStateOf(biz.sheetsSpreadsheetId) }
    var newCategoryText by remember { mutableStateOf("") }

    var generatedCode by remember { mutableStateOf<String?>(null) }
    var showAddMemberDialog by remember { mutableStateOf(false) }
    var showCashFlowDialog by remember { mutableStateOf(false) }
    var showNewSeasonDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(strings.settings, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = cs.surface,
                        titleContentColor = cs.onSurface,
                        navigationIconContentColor = cs.onSurface
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
                HorizontalDivider(color = cs.outlineVariant)
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. Appearance (Light / Dark Mode) — Simple, high-contrast, saved persistently
            item {
                KhataCard(Modifier.fillMaxWidth()) {
                    Text(
                        text = "Appearance / Theme",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Choose Light mode (default) for brightest daylight readability or Dark mode for low-light comfort.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ThemeOptionTile(
                            title = "Light Mode",
                            subtitle = "Default • Paper Khata",
                            icon = Icons.Default.LightMode,
                            selected = themeMode == AppThemeMode.LIGHT,
                            testTag = "theme_light_option",
                            onClick = { onChangeThemeMode(AppThemeMode.LIGHT) },
                            modifier = Modifier.weight(1f)
                        )
                        ThemeOptionTile(
                            title = "Dark Mode",
                            subtitle = "Low-light charcoal",
                            icon = Icons.Default.DarkMode,
                            selected = themeMode == AppThemeMode.DARK,
                            testTag = "theme_dark_option",
                            onClick = { onChangeThemeMode(AppThemeMode.DARK) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onCustomizeDashboard,
                        modifier = Modifier.fillMaxWidth().testTag("settings_customize_dashboard_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Customize Dashboard Panels")
                    }
                }
            }

            // 1. Language & Accounting Defaults
            item {
                KhataCard(Modifier.fillMaxWidth()) {
                    Text("Language / भाषा & Defaults", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = AppLanguage.fromRaw(biz.language) == AppLanguage.EN,
                            onClick = { onUpdateSettings(mapOf("language" to AppLanguage.EN.name), "Language set to English") },
                            label = { Text("English") },
                            modifier = Modifier.weight(1f).testTag("lang_en_chip")
                        )
                        FilterChip(
                            selected = AppLanguage.fromRaw(biz.language) == AppLanguage.HI,
                            onClick = { onUpdateSettings(mapOf("language" to AppLanguage.HI.name), "भाषा हिन्दी सेट की गई") },
                            label = { Text("हिन्दी") },
                            modifier = Modifier.weight(1f).testTag("lang_hi_chip")
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Default Weight Unit", style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WeightUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = WeightUnit.fromRaw(biz.defaultWeightUnit) == unit,
                                onClick = { if (isOwner) onUpdateSettings(mapOf("defaultWeightUnit" to unit.name), "Default unit updated") },
                                label = { Text(unit.name) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Inventory Valuation Method: FIFO (First-In, First-Out)", style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                }
            }

            // 2. Business Profile, Opening Balances & GST (Owner Editable)
            if (isOwner) {
                item {
                    KhataCard(Modifier.fillMaxWidth()) {
                        Text("Business Profile, GST & Opening Balances", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = businessName,
                            onValueChange = { businessName = it },
                            label = { Text("Business Name") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Address / Mandi") },
                            singleLine = true,
                            colors = khataTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))

                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Enable Optional GST on Sales", color = cs.onSurface)
                            Switch(checked = gstEnabled, onCheckedChange = { gstEnabled = it })
                        }
                        if (gstEnabled) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = gstin,
                                onValueChange = { gstin = it },
                                label = { Text("GSTIN") },
                                singleLine = true,
                                colors = khataTextFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Allow Owner Negative Stock Override", color = cs.onSurface, modifier = Modifier.weight(1f))
                            Switch(checked = allowNegOverride, onCheckedChange = { allowNegOverride = it })
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumericTextField(value = openRawKg, onValueChange = { openRawKg = it }, label = "Open Raw (kg)", modifier = Modifier.weight(1f))
                            NumericTextField(value = openRawVal, onValueChange = { openRawVal = it }, label = "Open Raw Val", prefixText = "₹", modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumericTextField(value = openCash, onValueChange = { openCash = it }, label = "Open Cash", prefixText = "₹", modifier = Modifier.weight(1f))
                            NumericTextField(value = openBank, onValueChange = { openBank = it }, label = "Open Bank", prefixText = "₹", modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DateSelectorField(
                                label = if (openingAsOfMillis > 0L) "Opening Balance Cutoff Date" else "Cutoff Date (Optional — All Tx Included)",
                                dateMillis = if (openingAsOfMillis > 0L) openingAsOfMillis else System.currentTimeMillis(),
                                onDateSelected = { openingAsOfMillis = Formatters.startOfTodayMillis(it) },
                                modifier = Modifier.weight(1f)
                            )
                            if (openingAsOfMillis > 0L) {
                                TextButton(onClick = { openingAsOfMillis = 0L }) { Text("Clear") }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (openingAsOfMillis > 0L) {
                                "Transactions before ${Formatters.formatFullDate(openingAsOfMillis)} are excluded from Cash/Bank so historical entries are not double-counted."
                            } else {
                                "Set a cutoff date if Opening Cash/Bank already include older transactions."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                onUpdateSettings(
                                    mapOf(
                                        "name" to businessName.trim(),
                                        "phone" to phone.trim(),
                                        "address" to address.trim(),
                                        "gstEnabled" to gstEnabled,
                                        "gstin" to gstin.trim(),
                                        "allowNegativeStockOverride" to allowNegOverride,
                                        "openingRawStockGrams" to (Formatters.parseWeightToGrams(openRawKg, WeightUnit.KG) ?: 0L),
                                        "openingRawStockValuePaise" to (Formatters.parseRupeesToPaise(openRawVal) ?: 0L),
                                        "openingCashPaise" to (Formatters.parseRupeesToPaise(openCash) ?: 0L),
                                        "openingBankPaise" to (Formatters.parseRupeesToPaise(openBank) ?: 0L),
                                        "openingBalancesAsOfMillis" to openingAsOfMillis
                                    ),
                                    "Business settings updated"
                                )
                            },
                            enabled = !isBusy && businessName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_business_settings_button")
                        ) { Text("Save Business Settings") }
                    }
                }
            }

            // 3. Members, Operators & Multi-Device Pairing
            item {
                KhataCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Users & Devices (${workspace.members.size} users)", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                        if (isOwner) {
                            TextButton(onClick = { showAddMemberDialog = true }) { Text("+ Add User") }
                        }
                    }
                    workspace.members.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${m.name} (${m.role})", fontWeight = FontWeight.Medium, color = cs.onSurface)
                            Text(
                                if (m.pinHash.isNotBlank()) "PIN Set" else "No PIN",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    if (isOwner) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = cs.outlineVariant)
                        Button(
                            onClick = { onGeneratePairingCode { code -> generatedCode = code } },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_pairing_code_button")
                        ) {
                            Icon(Icons.Default.Devices, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Generate Device Pairing Code")
                        }
                        generatedCode?.let { code ->
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = kc.positiveContainer,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, kc.positiveText)
                            ) {
                                Text(
                                    "Share Code: $code (valid 24 hrs)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = kc.onPositiveContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        if (workspace.joinRequests.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text("Pending Device Requests (${workspace.joinRequests.size})", fontWeight = FontWeight.Bold)
                            workspace.joinRequests.forEach { req ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(req.deviceName, fontWeight = FontWeight.SemiBold)
                                        Text(req.requesterEmail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                    Button(onClick = { onApproveDeviceRequest(req) }) { Text("Approve") }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Google Sheets Live Mirror Sync
            item {
                val pendingCount = workspace.syncQueue.count { SyncStatus.fromRaw(it.syncStatus) != SyncStatus.SYNCED }
                val syncedCount = workspace.syncQueue.count { SyncStatus.fromRaw(it.syncStatus) == SyncStatus.SYNCED }
                KhataCard(Modifier.fillMaxWidth()) {
                    Text("Google Sheets Live Mirror", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                    Text(
                        "Synced: $syncedCount • Pending/Failed: $pendingCount",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sheetsWebhookUrl,
                        onValueChange = { sheetsWebhookUrl = it },
                        label = { Text("Apps Script Web App URL (https://...)") },
                        singleLine = true,
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sheetsSpreadsheetId,
                        onValueChange = { sheetsSpreadsheetId = it },
                        label = { Text("Spreadsheet ID (optional)") },
                        singleLine = true,
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isOwner) {
                            Button(
                                onClick = {
                                    onUpdateSettings(
                                        mapOf(
                                            "sheetsWebhookUrl" to sheetsWebhookUrl.trim(),
                                            "sheetsSpreadsheetId" to sheetsSpreadsheetId.trim()
                                        ),
                                        "Google Sheets config saved"
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Save URL") }
                        }
                        FilledTonalButton(
                            onClick = { onRetrySheetsSync(false) },
                            modifier = Modifier.weight(1f).testTag("retry_sheets_sync_button")
                        ) { Text("Retry Sync") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onRetrySheetsSync(true) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Full Reconcile") }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Mungfali Apps Script", GoogleSheetsSyncManager.getAppsScriptSetupTemplate()))
                                onShowMessage("Apps Script copied! Paste in Extensions > Apps Script in your Google Sheet and Deploy as Web App.")
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Copy Script") }
                    }
                }
            }

            // 5. Cash Flow, Seasons, Custom Expense Categories & Backup
            item {
                KhataCard(Modifier.fillMaxWidth()) {
                    Text("Cash / Bank Transfers, Capital & Backups", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val cashNeg = cashBankEstimate.cashBalancePaise < 0L
                        val bankNeg = cashBankEstimate.bankBalancePaise < 0L
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (cashNeg) kc.negativeContainer else cs.surfaceVariant,
                            border = BorderStroke(1.dp, if (cashNeg) kc.negativeBorder else cs.outlineVariant)
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Cash in Hand", style = MaterialTheme.typography.labelSmall, color = if (cashNeg) kc.onNegativeContainer else cs.onSurfaceVariant)
                                Text(
                                    Formatters.formatRupees(cashBankEstimate.cashBalancePaise),
                                    style = NumericBodyStyle,
                                    color = if (cashNeg) kc.onNegativeContainer else kc.positiveText
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (bankNeg) kc.negativeContainer else cs.surfaceVariant,
                            border = BorderStroke(1.dp, if (bankNeg) kc.negativeBorder else cs.outlineVariant)
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Bank Balance", style = MaterialTheme.typography.labelSmall, color = if (bankNeg) kc.onNegativeContainer else cs.onSurfaceVariant)
                                Text(
                                    Formatters.formatRupees(cashBankEstimate.bankBalancePaise),
                                    style = NumericBodyStyle,
                                    color = if (bankNeg) kc.onNegativeContainer else kc.infoText
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { showCashFlowDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("Transfer / Capital")
                        }
                        if (isOwner) {
                            FilledTonalButton(onClick = { showNewSeasonDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("+ New Season")
                            }
                        }
                    }
                    if (isOwner) {
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newCategoryText,
                                onValueChange = { newCategoryText = it },
                                label = { Text("Add Expense Category") },
                                singleLine = true,
                                colors = khataTextFieldColors(),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val clean = newCategoryText.trim()
                                    if (clean.isNotEmpty()) {
                                        val updated = (biz.expenseCategories + clean).distinct()
                                        newCategoryText = ""
                                        onUpdateSettings(mapOf("expenseCategories" to updated), "Category '$clean' added")
                                    }
                                },
                                enabled = newCategoryText.isNotBlank()
                            ) { Text("Add") }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val file = ExportManager.generateFullJsonBackup(
                                context = context,
                                business = biz,
                                suppliersCount = workspace.suppliers.size,
                                retailersCount = workspace.retailers.size,
                                summaryLines = listOf(
                                    "purchases" to workspace.purchases.size,
                                    "packingBatches" to workspace.packingBatches.size,
                                    "sales" to workspace.sales.size,
                                    "payments" to workspace.payments.size,
                                    "expenses" to workspace.expenses.size,
                                    "returns" to workspace.returns.size,
                                    "auditLogs" to workspace.auditLogs.size
                                )
                            )
                            ExportManager.shareFile(context, file, "application/json", "Export Business Backup JSON")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Export Full JSON Backup") }
                }
            }

            // 6. Sign Out
            item {
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.5.dp, kc.negativeBorder),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("sign_out_button")
                ) {
                    Icon(Icons.Default.Logout, contentDescription = null, tint = kc.negativeText)
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out", color = kc.negativeText, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showAddMemberDialog) {
        var mName by remember { mutableStateOf("") }
        var mRole by remember { mutableStateOf(MemberRole.OPERATOR) }
        var mPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            title = { Text("Add User / Operator") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = mName,
                        onValueChange = { mName = it },
                        label = { Text("Name *") },
                        singleLine = true,
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MemberRole.entries.forEach { role ->
                            FilterChip(selected = mRole == role, onClick = { mRole = role }, label = { Text(role.name) })
                        }
                    }
                    OutlinedTextField(
                        value = mPin,
                        onValueChange = { mPin = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("Optional 4-digit PIN") },
                        singleLine = true,
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAddMemberDialog = false
                        onSaveMember(null, mName.trim(), mRole, mPin, true)
                    },
                    enabled = mName.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddMemberDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCashFlowDialog) {
        var flowType by remember { mutableStateOf(CashFlowType.CASH_TO_BANK) }
        var account by remember { mutableStateOf("CASH") }
        var amtText by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        val isTransfer = flowType == CashFlowType.CASH_TO_BANK || flowType == CashFlowType.BANK_TO_CASH
        AlertDialog(
            onDismissRequest = { showCashFlowDialog = false },
            title = { Text("Cash / Bank Transfer & Capital") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Transfers, Owner Capital, and Owner Withdrawals update Cash/Bank balances only — zero impact on Profit & Loss.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    CashFlowType.entries.forEach { ft ->
                        val label = when (ft) {
                            CashFlowType.CASH_TO_BANK -> "Cash → Bank Deposit"
                            CashFlowType.BANK_TO_CASH -> "Bank → Cash Withdrawal"
                            CashFlowType.CAPITAL_IN -> "Owner Capital Introduced"
                            CashFlowType.OWNER_WITHDRAWAL -> "Owner Personal Withdrawal"
                        }
                        FilterChip(selected = flowType == ft, onClick = { flowType = ft }, label = { Text(label) })
                    }
                    if (!isTransfer) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = account == "CASH", onClick = { account = "CASH" }, label = { Text("Cash Drawer") })
                            FilterChip(selected = account == "BANK", onClick = { account = "BANK" }, label = { Text("Bank Account") })
                        }
                    }
                    NumericTextField(value = amtText, onValueChange = { amtText = it }, label = "Amount", prefixText = "₹", modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Notes / Bank Slip #") },
                        colors = khataTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val amt = Formatters.parseRupeesToPaise(amtText) ?: 0L
                val resolvedAccount = when (flowType) {
                    CashFlowType.CASH_TO_BANK -> "CASH"
                    CashFlowType.BANK_TO_CASH -> "BANK"
                    else -> account
                }
                Button(
                    onClick = {
                        showCashFlowDialog = false
                        onRecordCashFlow(flowType, resolvedAccount, amt, note.trim())
                    },
                    enabled = amt > 0L
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCashFlowDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewSeasonDialog) {
        var sName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewSeasonDialog = false },
            title = { Text("Create New Season") },
            text = {
                OutlinedTextField(
                    value = sName,
                    onValueChange = { sName = it },
                    label = { Text("Season Name (e.g. Kharif 2026-27)") },
                    singleLine = true,
                    colors = khataTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        showNewSeasonDialog = false
                        onCreateSeason(sName.trim(), Formatters.startOfMonthMillis(now), now + 180L * 24 * 60 * 60 * 1000)
                    },
                    enabled = sName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewSeasonDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ThemeOptionTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) cs.primary else cs.outline
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (selected) cs.onPrimaryContainer else cs.onSurface,
                    modifier = Modifier.size(22.dp)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = cs.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = if (selected) cs.onPrimaryContainer else cs.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant
            )
        }
    }
}
