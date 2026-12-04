package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthManager
import com.example.auth.AuthManager.authStateFlow
import com.example.data.*
import com.example.model.*
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.BusinessOnboardingScreen
import com.example.ui.components.OperatorSwitcherDialog
import com.example.ui.components.SyncAndOperatorTopBar
import com.example.ui.screens.*
import com.example.ui.theme.MungfaliKhataTheme
import com.example.viewmodel.BusinessViewModel
import com.example.viewmodel.RecentActivityItem
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private enum class MainTab(val tag: String, val icon: ImageVector) {
    HOME("nav_home", Icons.Default.Home),
    ENTRIES("nav_entries", Icons.Default.ReceiptLong),
    PARTIES("nav_parties", Icons.Default.Groups),
    STOCK("nav_stock", Icons.Default.Inventory2),
    REPORTS("nav_reports", Icons.Default.Assessment)
}

private sealed interface ActiveOverlay {
    data object None : ActiveOverlay
    data class Purchase(val supplierId: String? = null, val repeatFrom: PurchaseRecord? = null, val editingPurchase: PurchaseRecord? = null) : ActiveOverlay
    data class Packing(val editingBatch: PackingBatchRecord? = null) : ActiveOverlay
    data class Sale(val retailerId: String? = null, val repeatFrom: SaleRecord? = null, val editingSale: SaleRecord? = null) : ActiveOverlay
    data class Payment(val direction: PaymentDirection = PaymentDirection.RETAILER_RECEIPT, val partyId: String? = null, val editingPayment: PaymentRecord? = null) : ActiveOverlay
    data class Expense(val editingExpense: ExpenseRecord? = null) : ActiveOverlay
    data object Settings : ActiveOverlay
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MungfaliKhataApp()
        }
    }
}

@Composable
private fun MungfaliKhataApp() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val prefsStore = remember(appContext) { DevicePrefsStore(appContext) }
    val localPrefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(initialValue = DeviceLocalPrefs())
    val themeMode = localPrefs.themeMode
    val isDarkTheme = themeMode == AppThemeMode.DARK

    // Sync system status & navigation bar icon contrast with active Light/Dark theme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDarkTheme
                controller.isAppearanceLightNavigationBars = !isDarkTheme
            }
        }
    }

    MungfaliKhataTheme(darkTheme = isDarkTheme) {
        val auth = remember { Firebase.auth }
        val user by remember { auth.authStateFlow() }.collectAsStateWithLifecycle(initialValue = auth.currentUser)

        if (user == null) {
            AuthScreen(onAuthSuccess = { /* authStateFlow updates automatically */ })
        } else {
            val uid = user!!.uid
            key(uid) {
                AuthenticatedWorkspace(
                    userId = uid,
                    themeMode = themeMode,
                    onChangeThemeMode = { selected ->
                        scope.launch { prefsStore.setThemeMode(selected) }
                    }
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedWorkspace(
    userId: String,
    themeMode: AppThemeMode,
    onChangeThemeMode: (AppThemeMode) -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: BusinessViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val bizRepo = BusinessRepository(appContext)
                val txRepo = TransactionRepository(bizRepo)
                val prefsStore = DevicePrefsStore(appContext)
                val sheetsSync = GoogleSheetsSyncManager()
                BusinessViewModel(bizRepo, txRepo, prefsStore, sheetsSync, appContext, userId)
            }
        }
    )

    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val activeOperator by viewModel.activeOperator.collectAsStateWithLifecycle()
    val strings by viewModel.strings.collectAsStateWithLifecycle()
    val homeMetrics by viewModel.homeMetrics.collectAsStateWithLifecycle()
    val cashBankEstimate by viewModel.cashBankEstimate.collectAsStateWithLifecycle()
    val expenseSummaries by viewModel.expenseSummaries.collectAsStateWithLifecycle()
    val supplierSummaries by viewModel.supplierSummaries.collectAsStateWithLifecycle()
    val retailerSummaries by viewModel.retailerSummaries.collectAsStateWithLifecycle()
    val rawStockSummary by viewModel.rawStockSummary.collectAsStateWithLifecycle()
    val rawVariantStockList by viewModel.rawVariantStockList.collectAsStateWithLifecycle()
    val finishedStockList by viewModel.finishedStockList.collectAsStateWithLifecycle()
    val recentActivity by viewModel.recentActivity.collectAsStateWithLifecycle()
    val seasonReport by viewModel.seasonReport.collectAsStateWithLifecycle()
    val reportStart by viewModel.reportStartMillis.collectAsStateWithLifecycle()
    val reportEnd by viewModel.reportEndMillis.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            viewModel.clearBanner()
        }
    }

    val handleSignOut: () -> Unit = {
        AuthManager.signOut(
            credentialManager = credentialManager,
            scope = scope,
            beforeSignOut = { viewModel.clearLocalPrefsBeforeSignOut() }
        )
    }

    if (workspace.isLoading) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Loading your Khata...", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        return
    }

    if (workspace.businesses.isEmpty()) {
        BusinessOnboardingScreen(
            isBusy = isBusy,
            statusMessage = statusBanner ?: workspace.errorMessage,
            onCreateBusiness = { bName, oName, phone, addr, lang, pin ->
                viewModel.createBusiness(bName, oName, phone, addr, lang, pin)
            },
            onJoinWithPairingCode = { code -> viewModel.submitPairingCode(code) },
            onSignOutClick = handleSignOut
        )
        return
    }

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var entriesInitialFilter by remember { mutableStateOf("ALL") }
    var activeOverlay by remember { mutableStateOf<ActiveOverlay>(ActiveOverlay.None) }
    var showOperatorSwitcher by remember { mutableStateOf(false) }
    var showCustomizeDashboard by remember { mutableStateOf(false) }
    var homeDetailItem by remember { mutableStateOf<RecentActivityItem?>(null) }
    var lastSavedSaleIdForShare by remember { mutableStateOf<String?>(null) }
    val dashboardPanels by viewModel.dashboardPanels.collectAsStateWithLifecycle()

    val isOwner = viewModel.isAuthenticatedOwner()
    val canWrite = isOwner
    val pendingSheetsCount = remember(workspace.syncQueue) {
        workspace.syncQueue.count { SyncStatus.fromRaw(it.syncStatus) != SyncStatus.SYNCED }
    }
    val expSummaryById = remember(expenseSummaries) {
        expenseSummaries.associateBy { it.expense.id }
    }

    if (showCustomizeDashboard) {
        DashboardCustomizeDialog(
            currentPanels = dashboardPanels,
            isBusy = isBusy,
            onDismiss = { showCustomizeDashboard = false },
            onSave = { updated ->
                viewModel.saveDashboardPanels(updated) {
                    showCustomizeDashboard = false
                }
            },
            onResetDefault = {
                viewModel.resetDashboardPanels {
                    showCustomizeDashboard = false
                }
            }
        )
    }

    when (val overlay = activeOverlay) {
        is ActiveOverlay.Purchase -> {
            PurchaseFormScreen(
                strings = strings,
                workspace = workspace,
                initialSupplierId = overlay.supplierId,
                repeatFrom = overlay.repeatFrom,
                editingPurchase = overlay.editingPurchase,
                isBusy = isBusy,
                onQuickAddSupplier = { name, phone, onCreated ->
                    viewModel.saveParty(true, null, name, phone, "", "", "", 0L, "", true, onCreated)
                },
                onSave = { sup, dt, bill, unit, basis, rate, bags, calc, paid, mode, notes, rvId, rvName ->
                    viewModel.savePurchase(sup, dt, bill, unit, basis, rate, bags, calc, paid, mode, notes, rvId, rvName) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onUpdate = { orig, sup, dt, bill, unit, basis, rate, bags, calc, paid, mode, notes, reason, rvId, rvName ->
                    viewModel.editPurchase(orig, sup, dt, bill, unit, basis, rate, bags, calc, paid, mode, notes, reason, rvId, rvName) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onClose = { activeOverlay = ActiveOverlay.None }
            )
            return
        }

        is ActiveOverlay.Packing -> {
            PackingFormScreen(
                strings = strings,
                workspace = workspace,
                availableRawGrams = rawStockSummary.availableGrams,
                editingBatch = overlay.editingBatch,
                isBusy = isBusy,
                onSaveSmart = { dt, lotId, calc, varianceReason, notes, editedFromBatchId, rvId, rvName ->
                    viewModel.saveSmartPacking(dt, lotId, calc, varianceReason, notes, editedFromBatchId, rvId, rvName) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onUpdateBatch = { orig, dt, lotId, calc, varianceReason, notes, reason, rvId, rvName ->
                    viewModel.editPackingBatch(orig, dt, lotId, calc, varianceReason, notes, reason, rvId, rvName) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onClose = { activeOverlay = ActiveOverlay.None }
            )
            return
        }

        is ActiveOverlay.Sale -> {
            SaleFormScreen(
                strings = strings,
                workspace = workspace,
                finishedStock = finishedStockList,
                availableRawGrams = rawStockSummary.availableGrams,
                initialRetailerId = overlay.retailerId,
                repeatFrom = overlay.repeatFrom,
                editingSale = overlay.editingSale,
                isOwner = isOwner,
                isBusy = isBusy,
                onQuickAddRetailer = { name, phone, onCreated ->
                    viewModel.saveParty(false, null, name, phone, "", "", "", 0L, "", true, onCreated)
                },
                onSave = { ret, dt, items, calc, mode, negOverride, notes ->
                    viewModel.saveSale(ret, dt, items, calc, mode, negOverride, notes) { saleId ->
                        activeOverlay = ActiveOverlay.None
                        lastSavedSaleIdForShare = saleId
                    }
                },
                onSaveRaw = { ret, dt, basis, rateInput, calc, mode, negOverride, notes, rvId, rvName ->
                    viewModel.saveRawSale(ret, dt, basis, rateInput, calc, mode, negOverride, notes, rvId, rvName) { saleId ->
                        activeOverlay = ActiveOverlay.None
                        lastSavedSaleIdForShare = saleId
                    }
                },
                onUpdatePacked = { orig, ret, dt, items, calc, mode, negOverride, notes, reason ->
                    viewModel.editSale(orig, ret, dt, items, calc, mode, negOverride, notes, reason) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onUpdateRaw = { orig, ret, dt, basis, rateInput, calc, mode, negOverride, notes, reason, rvId, rvName ->
                    viewModel.editRawSale(orig, ret, dt, basis, rateInput, calc, mode, negOverride, notes, reason, rvId, rvName) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onClose = { activeOverlay = ActiveOverlay.None }
            )
            return
        }

        is ActiveOverlay.Payment -> {
            PaymentFormScreen(
                strings = strings,
                workspace = workspace,
                initialDirection = overlay.direction,
                initialPartyId = overlay.partyId,
                editingPayment = overlay.editingPayment,
                isBusy = isBusy,
                onSave = { dir, party, dt, amt, mode, refNo, invId, alloc, notes ->
                    viewModel.savePayment(dir, party, dt, amt, mode, refNo, invId, alloc, notes) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onUpdate = { orig, party, dt, amt, mode, refNo, invId, alloc, notes, reason ->
                    viewModel.editPayment(orig, party, dt, amt, mode, refNo, invId, alloc, notes, reason) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onClose = { activeOverlay = ActiveOverlay.None }
            )
            return
        }

        is ActiveOverlay.Expense -> {
            ExpenseFormScreen(
                strings = strings,
                workspace = workspace,
                editingExpense = overlay.editingExpense,
                isBusy = isBusy,
                onSave = { dt, cat, bucket, amt, mode, desc, partyName, inBatch, paidNow, payDt, payRef ->
                    viewModel.saveExpense(
                        dateMillis = dt,
                        category = cat,
                        costBucket = bucket,
                        amountPaise = amt,
                        mode = mode,
                        description = desc,
                        partyId = "",
                        partyName = partyName,
                        linkedRecordId = "",
                        includedInBatchCost = inBatch,
                        paidNowPaise = paidNow,
                        paymentDateMillis = payDt,
                        paymentReference = payRef
                    ) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onUpdate = { orig, dt, cat, bucket, amt, mode, desc, partyId, partyName, inBatch, paidNow, payDt, payRef, reason ->
                    viewModel.editExpense(
                        original = orig,
                        dateMillis = dt,
                        category = cat,
                        costBucket = bucket,
                        amountPaise = amt,
                        mode = mode,
                        description = desc,
                        partyId = partyId,
                        partyName = partyName,
                        includedInBatchCost = inBatch,
                        paidNowPaise = paidNow,
                        paymentDateMillis = payDt,
                        paymentReference = payRef,
                        reason = reason
                    ) {
                        activeOverlay = ActiveOverlay.None
                    }
                },
                onClose = { activeOverlay = ActiveOverlay.None }
            )
            return
        }

        is ActiveOverlay.Settings -> {
            SettingsScreen(
                strings = strings,
                workspace = workspace,
                cashBankEstimate = cashBankEstimate,
                themeMode = themeMode,
                onChangeThemeMode = onChangeThemeMode,
                onCustomizeDashboard = { showCustomizeDashboard = true },
                isOwner = isOwner,
                isBusy = isBusy,
                onUpdateSettings = { updates, msg -> viewModel.updateBusinessSettings(updates, msg) },
                onSaveMember = { id, name, role, pin, active -> viewModel.saveMember(id, name, role, pin, active) },
                onGeneratePairingCode = { onCode -> viewModel.generatePairingCode(onCode) },
                onApproveDeviceRequest = { req -> viewModel.approveDeviceRequest(req) },
                onCreateSeason = { name, s, e -> viewModel.createSeason(name, s, e) },
                onRecordCashFlow = { ft, acc, amt, note -> viewModel.saveCashFlow(ft, acc, amt, note) {} },
                onRetrySheetsSync = { reconcile -> viewModel.triggerBackgroundSheetsSync(reconcile) },
                onShowMessage = { msg -> viewModel.showMessage(msg) },
                onSignOut = handleSignOut,
                onBack = { activeOverlay = ActiveOverlay.None }
            )
            return
        }

        ActiveOverlay.None -> Unit
    }

    val tabLabel: (MainTab) -> String = { tab ->
        when (tab) {
            MainTab.HOME -> strings.navHome
            MainTab.ENTRIES -> strings.navEntries
            MainTab.PARTIES -> strings.navParties
            MainTab.STOCK -> strings.navStock
            MainTab.REPORTS -> strings.navReports
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                SyncAndOperatorTopBar(
                    businessName = workspace.business?.name ?: strings.appName,
                    operator = activeOperator,
                    isOnline = isOnline,
                    hasPendingWrites = workspace.syncMeta.hasPendingWrites,
                    pendingSheetsCount = pendingSheetsCount,
                    onSwitchOperatorClick = { showOperatorSwitcher = true },
                    onSearchClick = {
                        entriesInitialFilter = "ALL"
                        currentTab = MainTab.ENTRIES
                    },
                    onSettingsClick = { activeOverlay = ActiveOverlay.Settings }
                )
            },
            bottomBar = {
                if (!useRail) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            MainTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = {
                                        if (tab == MainTab.ENTRIES) entriesInitialFilter = "ALL"
                                        currentTab = tab
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tabLabel(tab)) },
                                    label = { Text(tabLabel(tab), maxLines = 1) },
                                    modifier = Modifier.testTag(tab.tag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        MainTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = {
                                    if (tab == MainTab.ENTRIES) entriesInitialFilter = "ALL"
                                    currentTab = tab
                                },
                                icon = { Icon(tab.icon, contentDescription = tabLabel(tab)) },
                                label = { Text(tabLabel(tab), maxLines = 1) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        MainTab.HOME -> HomeScreen(
                            strings = strings,
                            metrics = homeMetrics,
                            recentActivity = recentActivity,
                            canWrite = canWrite,
                            dashboardPanels = dashboardPanels,
                            onOpenCustomizeDashboard = { showCustomizeDashboard = true },
                            onAddPurchase = { activeOverlay = ActiveOverlay.Purchase() },
                            onAddSale = { activeOverlay = ActiveOverlay.Sale() },
                            onAddPacking = { activeOverlay = ActiveOverlay.Packing() },
                            onAddPayment = { activeOverlay = ActiveOverlay.Payment() },
                            onAddExpense = { activeOverlay = ActiveOverlay.Expense() },
                            onOpenActivityDetail = { homeDetailItem = it },
                            onOpenEntriesTab = {
                                entriesInitialFilter = "ALL"
                                currentTab = MainTab.ENTRIES
                            },
                            onOpenUnpaidExpenses = {
                                entriesInitialFilter = "EXPENSE_DUE"
                                currentTab = MainTab.ENTRIES
                            },
                            onOpenPartiesTab = { currentTab = MainTab.PARTIES },
                            onOpenStockTab = { currentTab = MainTab.STOCK },
                            onOpenReportsTab = { currentTab = MainTab.REPORTS }
                        )

                        MainTab.ENTRIES -> EntriesScreen(
                            strings = strings,
                            workspace = workspace,
                            allActivity = recentActivity,
                            expenseSummaries = expenseSummaries,
                            isOwner = isOwner,
                            canWrite = canWrite,
                            initialTypeFilter = entriesInitialFilter,
                            onRepeatPurchase = { activeOverlay = ActiveOverlay.Purchase(repeatFrom = it) },
                            onEditPurchase = { activeOverlay = ActiveOverlay.Purchase(editingPurchase = it) },
                            onRepeatSale = { activeOverlay = ActiveOverlay.Sale(repeatFrom = it) },
                            onEditSale = { activeOverlay = ActiveOverlay.Sale(editingSale = it) },
                            onEditExpense = { activeOverlay = ActiveOverlay.Expense(editingExpense = it) },
                            onEditPayment = { activeOverlay = ActiveOverlay.Payment(editingPayment = it) },
                            onEditExpensePayment = { orig, exp, amt, dt, mode, refNo, desc, reason ->
                                viewModel.editExpensePayment(orig, exp, amt, dt, mode, refNo, desc, reason)
                            },
                            onEditReturn = { orig, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason ->
                                viewModel.editReturn(orig, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason)
                            },
                            onEditStockAdjustment = { orig, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason ->
                                viewModel.editStockAdjustment(orig, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason)
                            },
                            onEditCashFlow = { orig, ft, acc, dt, amt, notes, editReason ->
                                viewModel.editCashFlow(orig, ft, acc, dt, amt, notes, editReason)
                            },
                            onEditPackingBatch = { batch -> activeOverlay = ActiveOverlay.Packing(editingBatch = batch) },
                            onPayExpense = { exp, existingPaid, amt, dt, mode, refNo, desc ->
                                viewModel.payExpense(exp, existingPaid, amt, dt, mode, refNo, desc)
                            },
                            onResolveLegacyExpense = { exp, markAsPaid, mode, dt ->
                                viewModel.resolveLegacyExpense(exp, markAsPaid, mode, dt)
                            },
                            onReverseEntry = { col, id, reason -> viewModel.reverseEntry(col, id, reason) },
                            onRestoreEntry = { col, id, reason -> viewModel.restoreEntry(col, id, reason) }
                        )

                        MainTab.PARTIES -> PartiesScreen(
                            strings = strings,
                            supplierSummaries = supplierSummaries,
                            retailerSummaries = retailerSummaries,
                            products = workspace.products,
                            canWrite = canWrite,
                            onSaveParty = { isSup, exId, name, phone, addr, loc, gstin, open, notes ->
                                viewModel.saveParty(isSup, exId, name, phone, addr, loc, gstin, open, notes)
                            },
                            onQuickPurchaseForSupplier = { supId -> activeOverlay = ActiveOverlay.Purchase(supplierId = supId) },
                            onQuickSaleForRetailer = { retId -> activeOverlay = ActiveOverlay.Sale(retailerId = retId) },
                            onQuickPaymentForParty = { dir, pid -> activeOverlay = ActiveOverlay.Payment(dir, pid) },
                            onRecordReturn = { retType, party, prod, grams, pkts, amt, reason ->
                                viewModel.saveReturn(retType, party, "", prod, System.currentTimeMillis(), grams, pkts, amt, reason) {}
                            }
                        )

                        MainTab.STOCK -> StockScreen(
                            strings = strings,
                            rawStock = rawStockSummary,
                            rawVariantStock = rawVariantStockList,
                            finishedStock = finishedStockList,
                            products = workspace.products,
                            movements = workspace.movements,
                            canWrite = canWrite,
                            onSaveRawVariant = { exId, name, unit, openGrams, openVal, notes, active ->
                                viewModel.saveRawVariant(exId, name, unit, openGrams, openVal, notes, active)
                            },
                            onSaveProduct = { exId, name, cat, grams, pkgType, pkgCost, sellRate, openPkts, openCost, rawCost, labourCost ->
                                viewModel.saveProduct(
                                    existingId = exId,
                                    name = name,
                                    category = cat,
                                    packetWeightGrams = grams,
                                    packagingType = pkgType,
                                    packagingCostPerPacketPaise = pkgCost,
                                    defaultSellingRatePaise = sellRate,
                                    openingPackets = openPkts,
                                    openingCostPerPacketPaise = openCost,
                                    defaultRawMaterialCostPerPacketPaise = rawCost,
                                    defaultLabourCostPerPacketPaise = labourCost
                                )
                            },
                            onSaveAdjustment = { stockType, prod, gDelta, pDelta, cost, reason, rvId, rvName ->
                                viewModel.saveStockAdjustment(stockType, prod, gDelta, pDelta, cost, reason, rvId, rvName) {}
                            }
                        )

                        MainTab.REPORTS -> ReportsScreen(
                            strings = strings,
                            workspace = workspace,
                            report = seasonReport,
                            startDateMillis = reportStart,
                            endDateMillis = reportEnd,
                            isOwner = isOwner,
                            onChangeRange = { s, e -> viewModel.setReportRange(s, e) },
                            onSaveSnapshot = { sid, sname, note -> viewModel.saveSeasonSnapshot(sid, sname, note) },
                            onCloseSeason = { season -> viewModel.closeSeason(season) }
                        )
                    }
                }
            }
        }
    }

    if (showOperatorSwitcher) {
        OperatorSwitcherDialog(
            members = workspace.members,
            activeMember = activeOperator,
            onSelectMember = { viewModel.selectOperator(it) },
            onDismiss = { showOperatorSwitcher = false }
        )
    }

    homeDetailItem?.let { item ->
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
            onRepeatPurchase = { homeDetailItem = null; activeOverlay = ActiveOverlay.Purchase(repeatFrom = it) },
            onEditPurchase = { homeDetailItem = null; activeOverlay = ActiveOverlay.Purchase(editingPurchase = it) },
            onRepeatSale = { homeDetailItem = null; activeOverlay = ActiveOverlay.Sale(repeatFrom = it) },
            onEditSale = { homeDetailItem = null; activeOverlay = ActiveOverlay.Sale(editingSale = it) },
            onEditExpense = { homeDetailItem = null; activeOverlay = ActiveOverlay.Expense(editingExpense = it) },
            onEditPayment = { homeDetailItem = null; activeOverlay = ActiveOverlay.Payment(editingPayment = it) },
            onEditExpensePayment = { orig, exp, amt, dt, mode, refNo, desc, reason ->
                homeDetailItem = null
                viewModel.editExpensePayment(orig, exp, amt, dt, mode, refNo, desc, reason)
            },
            onEditReturn = { orig, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason ->
                homeDetailItem = null
                viewModel.editReturn(orig, party, linkedId, prod, dt, grams, pkts, amt, retReason, editReason)
            },
            onEditStockAdjustment = { orig, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason ->
                homeDetailItem = null
                viewModel.editStockAdjustment(orig, st, prod, dt, gDelta, pDelta, cost, adjReason, editReason)
            },
            onEditCashFlow = { orig, ft, acc, dt, amt, notes, editReason ->
                homeDetailItem = null
                viewModel.editCashFlow(orig, ft, acc, dt, amt, notes, editReason)
            },
            onEditPackingBatch = { batch ->
                homeDetailItem = null
                activeOverlay = ActiveOverlay.Packing(editingBatch = batch)
            },
            onPayExpense = { exp, existingPaid, amt, dt, mode, refNo, desc ->
                homeDetailItem = null
                viewModel.payExpense(exp, existingPaid, amt, dt, mode, refNo, desc)
            },
            onResolveLegacyExpense = { exp, markAsPaid, mode, dt ->
                homeDetailItem = null
                viewModel.resolveLegacyExpense(exp, markAsPaid, mode, dt)
            },
            onReverse = { col, id, reason ->
                homeDetailItem = null
                viewModel.reverseEntry(col, id, reason)
            },
            onRestore = { col, id, reason ->
                homeDetailItem = null
                viewModel.restoreEntry(col, id, reason)
            },
            onDismiss = { homeDetailItem = null }
        )
    }

    // Offer instant PDF Invoice Share immediately after saving a sale
    lastSavedSaleIdForShare?.let { savedId ->
        val savedSale = workspace.sales.firstOrNull { it.id == savedId }
        val biz = workspace.business
        if (savedSale != null && biz != null) {
            AlertDialog(
                onDismissRequest = { lastSavedSaleIdForShare = null },
                title = { Text("Sale Invoice Saved") },
                text = { Text("Invoice ${savedSale.invoiceNumber} for ${savedSale.retailerName} (${com.example.domain.Formatters.formatRupees(savedSale.grandTotalPaise)}) is saved. Share PDF now?") },
                confirmButton = {
                    Button(onClick = {
                        val retailer = workspace.retailers.firstOrNull { it.id == savedSale.retailerId }
                        val pdf = ExportManager.generateSaleInvoicePdf(context, biz, savedSale, retailer)
                        ExportManager.shareFile(context, pdf, "application/pdf", "Share Invoice ${savedSale.invoiceNumber}")
                        lastSavedSaleIdForShare = null
                    }) { Text("Share Invoice PDF") }
                },
                dismissButton = {
                    TextButton(onClick = { lastSavedSaleIdForShare = null }) { Text("Done") }
                }
            )
        }
    }
}
