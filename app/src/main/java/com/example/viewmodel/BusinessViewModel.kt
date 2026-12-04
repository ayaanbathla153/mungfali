package com.example.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.domain.*
import com.example.i18n.AppStrings
import com.example.i18n.StringsCatalog
import com.example.model.*
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class BusinessWorkspaceData(
    val business: Business? = null,
    val businesses: List<Business> = emptyList(),
    val members: List<MemberProfile> = emptyList(),
    val devices: List<DeviceRecord> = emptyList(),
    val joinRequests: List<JoinRequest> = emptyList(),
    val suppliers: List<PartyRecord> = emptyList(),
    val retailers: List<PartyRecord> = emptyList(),
    val products: List<ProductRecord> = emptyList(),
    val rawVariants: List<RawMaterialVariantRecord> = emptyList(),
    val purchases: List<PurchaseRecord> = emptyList(),
    val packingBatches: List<PackingBatchRecord> = emptyList(),
    val sales: List<SaleRecord> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val expenses: List<ExpenseRecord> = emptyList(),
    val expensePayments: List<ExpensePaymentRecord> = emptyList(),
    val movements: List<InventoryMovementRecord> = emptyList(),
    val returns: List<ReturnRecord> = emptyList(),
    val cashFlows: List<CashFlowRecord> = emptyList(),
    val seasons: List<SeasonRecord> = emptyList(),
    val seasonReports: List<SeasonReportSnapshot> = emptyList(),
    val auditLogs: List<AuditLogRecord> = emptyList(),
    val syncQueue: List<SyncQueueEvent> = emptyList(),
    val syncMeta: SyncSnapshotMeta = SyncSnapshotMeta(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

data class RecentActivityItem(
    val id: String,
    val type: String, // PURCHASE, SALE, PACKING, PAYMENT_OUT, PAYMENT_IN, EXPENSE, RETURN
    val title: String,
    val subtitle: String,
    val amountDisplay: String,
    val dateMillis: Long,
    val operatorName: String,
    val reversed: Boolean,
    val rawAmountPaise: Long
)

@OptIn(ExperimentalCoroutinesApi::class)
class BusinessViewModel(
    private val businessRepo: BusinessRepository,
    private val txRepo: TransactionRepository,
    private val prefsStore: DevicePrefsStore,
    private val sheetsSyncManager: GoogleSheetsSyncManager,
    appContext: Context,
    val currentUserId: String
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _deviceId = MutableStateFlow("")
    val deviceId: StateFlow<String> = _deviceId.asStateFlow()

    val deviceName: String = prefsStore.getDeviceFriendlyName()

    private val _selectedBusinessId = MutableStateFlow("")
    private val _selectedMemberId = MutableStateFlow("")

    private val _reportStartMillis = MutableStateFlow(Formatters.startOfMonthMillis())
    val reportStartMillis: StateFlow<Long> = _reportStartMillis.asStateFlow()

    private val _reportEndMillis = MutableStateFlow(Formatters.endOfDayMillis(System.currentTimeMillis()))
    val reportEndMillis: StateFlow<Long> = _reportEndMillis.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    init {
        viewModelScope.launch {
            _deviceId.value = prefsStore.getOrCreateDeviceId()
        }
        viewModelScope.launch {
            prefsStore.prefsFlow.collect { prefs ->
                if (prefs.selectedBusinessId.isNotBlank() && _selectedBusinessId.value.isBlank()) {
                    _selectedBusinessId.value = prefs.selectedBusinessId
                }
                if (prefs.selectedMemberId.isNotBlank() && _selectedMemberId.value.isBlank()) {
                    _selectedMemberId.value = prefs.selectedMemberId
                }
            }
        }
        observeNetworkConnectivity(appContext.applicationContext)
    }

    private fun observeNetworkConnectivity(context: Context) {
        viewModelScope.launch {
            callbackFlow {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                if (cm == null) {
                    trySend(true)
                    close()
                    return@callbackFlow
                }
                fun checkNow(): Boolean {
                    val net = cm.activeNetwork ?: return false
                    val caps = cm.getNetworkCapabilities(net) ?: return false
                    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
                trySend(checkNow())
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { trySend(true) }
                    override fun onLost(network: Network) { trySend(checkNow()) }
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                        trySend(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
                    }
                }
                try {
                    cm.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
                } catch (_: Exception) {
                    trySend(true)
                }
                awaitClose {
                    try { cm.unregisterNetworkCallback(cb) } catch (_: Exception) {}
                }
            }.collect { online ->
                _isOnline.value = online
            }
        }
    }

    private fun <T> Flow<T>.safeCatch(label: String, fallback: T): Flow<T> = this.catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Stream error [$label]: ${root.message}", root)
        emit(fallback)
    }

    private val userBusinessesFlow: Flow<Pair<List<Business>, String?>> =
        businessRepo.observeUserBusinesses()
            .map { list -> Pair(list, null as String?) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing businesses", root)
                emit(Pair(emptyList(), root.message ?: "Failed to load business data"))
            }

    val workspace: StateFlow<BusinessWorkspaceData> = combine(
        userBusinessesFlow,
        _selectedBusinessId
    ) { (businesses, err), selectedId ->
        Triple(businesses, err, selectedId)
    }.flatMapLatest { (businesses, err, selectedId) ->
        if (err != null) {
            flowOf(BusinessWorkspaceData(isLoading = false, errorMessage = err))
        } else if (businesses.isEmpty()) {
            flowOf(BusinessWorkspaceData(businesses = emptyList(), isLoading = false))
        } else {
            val activeBiz = businesses.firstOrNull { it.id == selectedId } ?: businesses.first()
            val bid = activeBiz.id
            val group1 = combine(
                businessRepo.observeMembers(bid).safeCatch("members", emptyList()),
                businessRepo.observeDevices(bid).safeCatch("devices", emptyList()),
                businessRepo.observeJoinRequests(bid).safeCatch("joinRequests", emptyList()),
                businessRepo.observeSuppliers(bid).safeCatch("suppliers", emptyList()),
                businessRepo.observeRetailers(bid).safeCatch("retailers", emptyList())
            ) { members, devices, joinReqs, suppliers, retailers ->
                Group1(members, devices, joinReqs, suppliers, retailers)
            }
            val group2 = combine(
                businessRepo.observeProducts(bid).safeCatch("products", emptyList()),
                businessRepo.observePurchases(bid).safeCatch("purchases", emptyList()),
                businessRepo.observePackingBatches(bid).safeCatch("packing", emptyList()),
                businessRepo.observeSales(bid).safeCatch("sales", emptyList()),
                businessRepo.observePayments(bid).safeCatch("payments", emptyList())
            ) { products, purchases, packing, sales, payments ->
                Group2(products, purchases, packing, sales, payments)
            }
            val rawVariantsFlow = businessRepo.observeRawVariants(bid).safeCatch("rawVariants", emptyList())
            val group3 = combine(
                businessRepo.observeExpenses(bid).safeCatch("expenses", emptyList()),
                businessRepo.observeInventoryMovements(bid).safeCatch("movements", emptyList()),
                businessRepo.observeReturns(bid).safeCatch("returns", emptyList()),
                businessRepo.observeCashFlows(bid).safeCatch("cashFlows", emptyList()),
                businessRepo.observeSeasons(bid).safeCatch("seasons", emptyList())
            ) { expenses, movements, returns, cashFlows, seasons ->
                Group3(expenses, movements, returns, cashFlows, seasons)
            }
            val group4 = combine(
                businessRepo.observeSeasonReports(bid).safeCatch("reports", emptyList()),
                businessRepo.observeAuditLogs(bid).safeCatch("audit", emptyList()),
                businessRepo.observeSyncQueue(bid).safeCatch("syncQueue", emptyList()),
                businessRepo.observeBusinessSyncMeta(bid).safeCatch("syncMeta", SyncSnapshotMeta()),
                businessRepo.observeExpensePayments(bid).safeCatch("expensePayments", emptyList())
            ) { reports, logs, queue, meta, expPayments ->
                Group4(reports, logs, queue, meta, expPayments)
            }
            combine(group1, group2, group3, group4, rawVariantsFlow) { g1, g2, g3, g4, rawVariants ->
                BusinessWorkspaceData(
                    business = activeBiz,
                    businesses = businesses,
                    members = g1.members.sortedBy { it.name },
                    devices = g1.devices,
                    joinRequests = g1.joinRequests.filter { it.status == "PENDING" },
                    suppliers = g1.suppliers.sortedBy { it.name },
                    retailers = g1.retailers.sortedBy { it.name },
                    products = g2.products.sortedBy { it.packetWeightGrams },
                    rawVariants = rawVariants.sortedBy { it.name },
                    purchases = g2.purchases.sortedByDescending { it.dateMillis },
                    packingBatches = g2.packing.sortedByDescending { it.dateMillis },
                    sales = g2.sales.sortedByDescending { it.dateMillis },
                    payments = g2.payments.sortedByDescending { it.dateMillis },
                    expenses = g3.expenses.sortedByDescending { it.dateMillis },
                    expensePayments = g4.expensePayments.sortedByDescending { it.dateMillis },
                    movements = g3.movements.sortedByDescending { it.dateMillis },
                    returns = g3.returns.sortedByDescending { it.dateMillis },
                    cashFlows = g3.cashFlows.sortedByDescending { it.dateMillis },
                    seasons = g3.seasons.sortedByDescending { it.startDateMillis },
                    seasonReports = g4.reports.sortedByDescending { it.version },
                    auditLogs = g4.logs.sortedByDescending { it.createdAt?.seconds ?: 0L },
                    syncQueue = g4.queue.sortedByDescending { it.updatedAt?.seconds ?: 0L },
                    syncMeta = g4.meta,
                    isLoading = false,
                    errorMessage = null
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = BusinessWorkspaceData(isLoading = true)
    )

    val activeOperator: StateFlow<MemberProfile?> = combine(workspace, _selectedMemberId) { ws, selId ->
        val activeMembers = ws.members.filter { it.active }
        activeMembers.firstOrNull { it.id == selId }
            ?: activeMembers.firstOrNull { it.linkedUid == currentUserId }
            ?: activeMembers.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val strings: StateFlow<AppStrings> = workspace.map { ws ->
        val lang = AppLanguage.fromRaw(ws.business?.language)
        StringsCatalog.forLanguage(lang)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), StringsCatalog.English)

    val dashboardPanels: StateFlow<List<DashboardPanelConfig>> = workspace
        .map { it.business?.id.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { bizId ->
            if (bizId.isBlank()) flowOf(DashboardPreferenceManager.DEFAULT_PANELS)
            else businessRepo.observeDashboardPreferences(bizId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DashboardPreferenceManager.DEFAULT_PANELS)

    val homeMetrics: StateFlow<HomeDashboardMetrics> = workspace.map { ws ->
        val biz = ws.business ?: return@map emptyHomeMetrics()
        AccountingEngine.computeHomeDashboard(
            business = biz,
            suppliers = ws.suppliers,
            retailers = ws.retailers,
            products = ws.products,
            purchases = ws.purchases,
            packingBatches = ws.packingBatches,
            sales = ws.sales,
            payments = ws.payments,
            expenses = ws.expenses,
            returns = ws.returns,
            movements = ws.movements,
            expensePayments = ws.expensePayments,
            cashFlows = ws.cashFlows
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyHomeMetrics())

    val cashBankEstimate: StateFlow<CashBankEstimate> = workspace.map { ws ->
        val biz = ws.business ?: return@map emptyCashBankEstimate()
        AccountingEngine.computeCashBankEstimate(
            business = biz,
            payments = ws.payments,
            expenses = ws.expenses,
            cashFlows = ws.cashFlows,
            expensePayments = ws.expensePayments
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyCashBankEstimate())

    val expenseSummaries: StateFlow<List<ExpensePaymentSummary>> = workspace.map { ws ->
        AccountingEngine.computeExpenseSummaries(ws.expenses, ws.expensePayments)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val supplierSummaries: StateFlow<List<SupplierSummary>> = workspace.map { ws ->
        ws.suppliers.map { AccountingEngine.computeSupplierSummary(it, ws.purchases, ws.payments, ws.returns) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val retailerSummaries: StateFlow<List<RetailerSummary>> = workspace.map { ws ->
        ws.retailers.map { AccountingEngine.computeRetailerSummary(it, ws.sales, ws.payments, ws.returns) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val rawStockSummary: StateFlow<RawStockSummary> = workspace.map { ws ->
        val biz = ws.business ?: return@map emptyRawStockSummary()
        AccountingEngine.computeRawStockSummary(biz, ws.purchases, ws.packingBatches, ws.returns, ws.movements, Long.MAX_VALUE, ws.sales)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyRawStockSummary())

    val rawVariantStockList: StateFlow<List<RawVariantStockSummary>> = workspace.map { ws ->
        val biz = ws.business ?: return@map emptyList()
        AccountingEngine.computeRawVariantStockList(
            biz, ws.rawVariants, ws.purchases, ws.packingBatches, ws.returns, ws.movements, Long.MAX_VALUE, ws.sales
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val finishedStockList: StateFlow<List<FinishedProductStock>> = workspace.map { ws ->
        val method = CostingMethod.fromRaw(ws.business?.costingMethod)
        AccountingEngine.computeFinishedStockList(ws.products, ws.packingBatches, ws.sales, ws.returns, ws.movements, Long.MAX_VALUE, method)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val recentActivity: StateFlow<List<RecentActivityItem>> = workspace.map { ws ->
        val list = mutableListOf<RecentActivityItem>()
        val expSummaryMap = AccountingEngine.computeExpenseSummaries(ws.expenses, ws.expensePayments).associateBy { it.expense.id }
        ws.purchases.forEach {
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "PURCHASE",
                    title = it.supplierName,
                    subtitle = "${Formatters.formatWeight(it.acceptedGrams)} @ ${Formatters.formatRupees(it.ratePerKgPaise)}/kg",
                    amountDisplay = Formatters.formatRupees(it.finalAmountPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.finalAmountPaise
                )
            )
        }
        ws.sales.forEach {
            val isRaw = SaleType.fromRaw(it.saleType) == SaleType.RAW
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "SALE",
                    title = it.retailerName,
                    subtitle = if (isRaw) {
                        "${it.invoiceNumber} • RAW ${Formatters.formatWeight(it.rawQuantityGrams)} @ ${Formatters.formatRupees(it.rawRatePerKgPaise)}/kg"
                    } else {
                        "${it.invoiceNumber} • ${it.totalPackets} pkts (${Formatters.formatWeight(it.totalWeightGrams)})"
                    },
                    amountDisplay = Formatters.formatRupees(it.grandTotalPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.grandTotalPaise
                )
            )
        }
        ws.packingBatches.forEach {
            val variantCount = it.effectiveVariants().size
            val variantInfo = if (variantCount > 1) "$variantCount sizes • " else ""
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "PACKING",
                    title = it.productName,
                    subtitle = "${variantInfo}${Formatters.formatWeight(it.rawConsumedGrams)} → ${it.packetsProduced} pkts",
                    amountDisplay = "${it.packetsProduced} pkts",
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.totalBatchCostPaise
                )
            )
        }
        ws.payments.forEach {
            val isSup = PaymentDirection.fromRaw(it.direction) == PaymentDirection.SUPPLIER_PAYMENT
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = if (isSup) "PAYMENT_OUT" else "PAYMENT_IN",
                    title = it.partyName,
                    subtitle = "${if (isSup) "Paid Supplier" else "Received"} • ${it.mode.replace('_', ' ')}",
                    amountDisplay = Formatters.formatRupees(it.amountPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.amountPaise
                )
            )
        }
        ws.expenses.forEach {
            val sum = expSummaryMap[it.id]
            val badge = when (sum?.resolvedStatus) {
                ExpensePaymentStatus.PAID -> "PAID"
                ExpensePaymentStatus.PARTIALLY_PAID -> "PARTIAL (${Formatters.formatRupees(sum.paidAmountPaise)} paid)"
                ExpensePaymentStatus.UNPAID -> "UNPAID"
                ExpensePaymentStatus.LEGACY_REVIEW -> "LEGACY REVIEW"
                null -> it.paymentStatus.ifBlank { "POSTED" }
            }
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "EXPENSE",
                    title = it.category,
                    subtitle = "$badge • ${it.description.ifBlank { it.mode.replace('_', ' ') }}",
                    amountDisplay = Formatters.formatRupees(it.amountPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.amountPaise
                )
            )
        }
        ws.returns.forEach {
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "RETURN",
                    title = it.partyName,
                    subtitle = "${it.returnType.replace('_', ' ')} • ${it.reason}",
                    amountDisplay = Formatters.formatRupees(it.amountPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.amountPaise
                )
            )
        }
        ws.expensePayments.forEach {
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "EXPENSE_PAYMENT",
                    title = it.expenseCategory.ifBlank { "Expense Payment" },
                    subtitle = "${it.mode.replace('_', ' ')} • ${it.description.ifBlank { it.partyName.ifBlank { "Settlement" } }}",
                    amountDisplay = Formatters.formatRupees(it.amountPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.amountPaise
                )
            )
        }
        ws.movements
            .filter { MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT }
            .forEach {
                val qtyStr = if (StockType.fromRaw(it.stockType) == StockType.RAW) {
                    Formatters.formatWeight(it.quantityGramsDelta)
                } else {
                    "${it.packetsDelta} pkts"
                }
                list.add(
                    RecentActivityItem(
                        id = it.id,
                        type = "STOCK_ADJUSTMENT",
                        title = it.productName.ifBlank { "Raw Mungfali" },
                        subtitle = "Stock Adj ($qtyStr) • ${it.reason}",
                        amountDisplay = Formatters.formatRupees(kotlin.math.abs(it.costPaise)),
                        dateMillis = it.dateMillis,
                        operatorName = it.createdByMemberName,
                        reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                        rawAmountPaise = it.costPaise
                    )
                )
            }
        ws.cashFlows.forEach {
            val label = when (CashFlowType.fromRaw(it.flowType)) {
                CashFlowType.CAPITAL_IN -> "Capital In (${it.account})"
                CashFlowType.OWNER_WITHDRAWAL -> "Owner Withdrawal (${it.account})"
                CashFlowType.CASH_TO_BANK -> "Transfer Cash -> Bank"
                CashFlowType.BANK_TO_CASH -> "Transfer Bank -> Cash"
            }
            list.add(
                RecentActivityItem(
                    id = it.id,
                    type = "CASH_FLOW",
                    title = label,
                    subtitle = it.notes.ifBlank { it.flowType.replace('_', ' ') },
                    amountDisplay = Formatters.formatRupees(it.amountPaise),
                    dateMillis = it.dateMillis,
                    operatorName = it.createdByMemberName,
                    reversed = EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED,
                    rawAmountPaise = it.amountPaise
                )
            )
        }
        list.sortedByDescending { it.dateMillis }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val seasonReport: StateFlow<SeasonFinalReport?> = combine(
        workspace,
        _reportStartMillis,
        _reportEndMillis
    ) { ws, start, end ->
        val biz = ws.business ?: return@combine null
        AccountingEngine.generateSeasonReport(
            business = biz,
            suppliers = ws.suppliers,
            retailers = ws.retailers,
            products = ws.products,
            purchases = ws.purchases,
            packingBatches = ws.packingBatches,
            sales = ws.sales,
            payments = ws.payments,
            expenses = ws.expenses,
            returns = ws.returns,
            movements = ws.movements,
            cashFlows = ws.cashFlows,
            startDateMillis = start,
            endDateMillis = end,
            expensePayments = ws.expensePayments
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    fun clearBanner() { _statusBanner.value = null }
    fun showMessage(msg: String) { _statusBanner.value = msg }

    fun setReportRange(startMillis: Long, endMillis: Long) {
        _reportStartMillis.value = startMillis
        _reportEndMillis.value = endMillis
    }

    fun selectOperator(member: MemberProfile) {
        _selectedMemberId.value = member.id
        viewModelScope.launch {
            prefsStore.setSelectedMember(member.id)
            val biz = workspace.value.business ?: return@launch
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            businessRepo.upsertDeviceSession(biz, devId, deviceName, member)
        }
    }

    fun isDateInClosedSeason(dateMillis: Long): SeasonRecord? {
        return workspace.value.seasons.firstOrNull {
            it.closed && dateMillis in it.startDateMillis..Formatters.endOfDayMillis(it.endDateMillis)
        }
    }

    fun isAuthenticatedOwner(business: Business? = workspace.value.business): Boolean {
        val biz = business ?: return false
        return currentUserId.isNotBlank() && biz.ownerUid == currentUserId
    }

    private fun effectiveOperator(ws: BusinessWorkspaceData = workspace.value): MemberProfile? {
        val biz = ws.business ?: return null
        if (!isAuthenticatedOwner(biz)) return null
        return activeOperator.value ?: MemberProfile(
            id = "owner_$currentUserId",
            businessId = biz.id,
            memberUids = biz.memberUids,
            name = biz.name.ifBlank { "Owner" },
            role = MemberRole.OWNER.name,
            active = true,
            linkedUid = currentUserId
        )
    }

    fun canCurrentOperatorWrite(): Boolean = isAuthenticatedOwner()

    fun isCurrentOperatorOwner(): Boolean = isAuthenticatedOwner()

    private fun runAction(onSuccessMsg: String? = null, block: suspend () -> Result<*>) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = block()
                if (res.isSuccess) {
                    if (onSuccessMsg != null) _statusBanner.value = onSuccessMsg
                    triggerBackgroundSheetsSync()
                } else {
                    _statusBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Action failed"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun createBusiness(
        businessName: String,
        ownerName: String,
        phone: String,
        address: String,
        language: AppLanguage,
        ownerPin: String
    ) {
        runAction("Business created!") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            val res = businessRepo.createBusiness(
                businessName = businessName,
                ownerName = ownerName,
                phone = phone,
                address = address,
                language = language,
                deviceId = devId,
                deviceName = deviceName,
                ownerPin = ownerPin
            )
            res.onSuccess { bid ->
                _selectedBusinessId.value = bid
                prefsStore.setSelectedBusiness(bid)
            }
            res
        }
    }

    fun submitPairingCode(code: String) {
        runAction("Approval request sent to business owner!") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            businessRepo.submitPairingCodeRequest(code, devId, deviceName)
        }
    }

    fun generatePairingCode(onCodeGenerated: (String) -> Unit) {
        val biz = workspace.value.business ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = businessRepo.generatePairingCode(biz)
                res.onSuccess { onCodeGenerated(it) }
                    .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to generate code" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun approveDeviceRequest(request: JoinRequest) {
        val biz = workspace.value.business ?: return
        runAction("Device '${request.deviceName}' approved!") {
            businessRepo.approveJoinRequest(biz, request)
        }
    }

    fun updateBusinessSettings(updates: Map<String, Any>, message: String = "Settings saved") {
        val biz = workspace.value.business ?: return
        runAction(message) { businessRepo.updateBusinessSettings(biz.id, updates) }
    }

    fun saveDashboardPanels(panels: List<DashboardPanelConfig>, onSaved: () -> Unit = {}) {
        val biz = workspace.value.business ?: return
        runAction("Dashboard layout saved") {
            businessRepo.saveDashboardPreferences(biz.id, panels)
                .also { if (it.isSuccess) onSaved() }
        }
    }

    fun resetDashboardPanels(onReset: () -> Unit = {}) {
        val biz = workspace.value.business ?: return
        runAction("Dashboard reset to default") {
            businessRepo.saveDashboardPreferences(biz.id, DashboardPreferenceManager.resetToDefault())
                .also { if (it.isSuccess) onReset() }
        }
    }

    fun saveMember(existingId: String?, name: String, role: MemberRole, pin: String, active: Boolean) {
        val biz = workspace.value.business ?: return
        runAction("Member saved") {
            businessRepo.saveMember(biz, existingId, name, role, pin, active)
        }
    }

    fun saveParty(
        isSupplier: Boolean,
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        location: String,
        gstin: String,
        openingBalancePaise: Long,
        notes: String,
        active: Boolean = true,
        onCreated: ((String) -> Unit)? = null
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val res = businessRepo.saveParty(
                    biz, isSupplier, existingId, name, phone, address, location, gstin,
                    openingBalancePaise, notes, active, op, devId
                )
                res.onSuccess { id ->
                    _statusBanner.value = if (isSupplier) "Supplier saved" else "Retailer saved"
                    onCreated?.invoke(id)
                }.onFailure {
                    _statusBanner.value = it.localizedMessage ?: "Failed to save party"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveProduct(
        existingId: String?,
        name: String,
        category: String,
        packetWeightGrams: Long,
        packagingType: String,
        packagingCostPerPacketPaise: Long,
        defaultSellingRatePaise: Long,
        openingPackets: Long,
        openingCostPerPacketPaise: Long,
        active: Boolean = true,
        defaultRawMaterialCostPerPacketPaise: Long = 0L,
        defaultLabourCostPerPacketPaise: Long = 0L
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Product saved") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            businessRepo.saveProduct(
                biz, existingId, name, category, packetWeightGrams, packagingType,
                packagingCostPerPacketPaise, defaultSellingRatePaise, openingPackets,
                openingCostPerPacketPaise, active, op, devId,
                defaultRawMaterialCostPerPacketPaise = defaultRawMaterialCostPerPacketPaise,
                defaultLabourCostPerPacketPaise = defaultLabourCostPerPacketPaise
            )
        }
    }

    fun saveRawVariant(
        existingId: String?,
        name: String,
        defaultUnit: WeightUnit,
        openingStockGrams: Long,
        openingStockValuePaise: Long,
        notes: String,
        active: Boolean = true
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Raw-material variant saved") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            businessRepo.saveRawVariant(
                biz, existingId, name, defaultUnit, openingStockGrams, openingStockValuePaise,
                notes, active, op, devId
            )
        }
    }

    fun savePurchase(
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
        rawVariantId: String = "",
        rawVariantName: String = "",
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        val closedSeason = isDateInClosedSeason(dateMillis)
        if (closedSeason != null && !isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Season '${closedSeason.name}' is closed. Owner permission required."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val res = txRepo.recordPurchase(
                    biz, supplier, dateMillis, billNumber, inputUnit, rateBasis, rateInputPaise,
                    bagCount, calc, paidNowPaise, paymentMode, notes, op, devId,
                    rawVariantId = rawVariantId,
                    rawVariantName = rawVariantName
                )
                res.onSuccess {
                    _statusBanner.value = "Purchase saved (${Formatters.formatRupees(calc.finalAmountPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save purchase" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun editPurchase(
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
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName,
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val res = txRepo.correctPurchase(
                    biz, original, supplier, dateMillis, billNumber, inputUnit, rateBasis, rateInputPaise,
                    bagCount, calc, paidNowPaise, paymentMode, notes, reason, op, devId,
                    rawVariantId = rawVariantId,
                    rawVariantName = rawVariantName
                )
                res.onSuccess {
                    _statusBanner.value = "Purchase updated (${Formatters.formatRupees(calc.finalAmountPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update purchase" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun savePacking(
        product: ProductRecord,
        dateMillis: Long,
        rawLotPurchaseId: String,
        packetsProduced: Long,
        calc: PackingCalcResult,
        notes: String,
        onSaved: () -> Unit
    ) {
        saveSmartPacking(
            dateMillis = dateMillis,
            rawLotPurchaseId = rawLotPurchaseId,
            calc = calc,
            varianceReason = "",
            notes = notes,
            editedFromBatchId = "",
            onSaved = onSaved
        )
    }

    fun saveSmartPacking(
        dateMillis: Long,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        editedFromBatchId: String = "",
        rawVariantId: String = "",
        rawVariantName: String = "",
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        val closedSeason = isDateInClosedSeason(dateMillis)
        if (closedSeason != null && !isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Season '${closedSeason.name}' is closed. Owner permission required."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val batchCode = Formatters.generateBatchCode(dateMillis, workspace.value.packingBatches.size)
                val res = txRepo.recordSmartPackingBatch(
                    business = biz,
                    dateMillis = dateMillis,
                    batchCode = batchCode,
                    rawLotPurchaseId = rawLotPurchaseId,
                    calc = calc,
                    varianceReason = varianceReason,
                    notes = notes,
                    editedFromBatchId = editedFromBatchId,
                    operator = op,
                    deviceId = devId,
                    rawVariantId = rawVariantId,
                    rawVariantName = rawVariantName
                )
                val totalPkts = calc.variants.sumOf { it.packetsProduced }
                res.onSuccess {
                    _statusBanner.value = "Packing saved ($totalPkts pkts across ${calc.variants.size} size(s))"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save packing" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun editPackingBatch(
        original: PackingBatchRecord,
        dateMillis: Long,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        reason: String,
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName,
        onSaved: () -> Unit
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted packing batches."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val linkedMovs = ws.movements.filter { it.linkedRecordId == original.id }
                val res = txRepo.correctPackingBatch(
                    business = biz,
                    original = original,
                    dateMillis = dateMillis,
                    rawLotPurchaseId = rawLotPurchaseId,
                    calc = calc,
                    varianceReason = varianceReason,
                    notes = notes,
                    existingLinkedMovements = linkedMovs,
                    reason = reason,
                    operator = op,
                    deviceId = devId,
                    rawVariantId = rawVariantId,
                    rawVariantName = rawVariantName
                )
                val totalPkts = calc.variants.sumOf { it.packetsProduced }
                res.onSuccess {
                    _statusBanner.value = "Packing batch ${original.batchCode} updated ($totalPkts pkts)"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update packing batch" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveSale(
        retailer: PartyRecord,
        dateMillis: Long,
        items: List<SaleLineItem>,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        rawVariantId: String = "",
        rawVariantName: String = "",
        onSaved: (String) -> Unit
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        val closedSeason = isDateInClosedSeason(dateMillis)
        if (closedSeason != null && !isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Season '${closedSeason.name}' is closed. Owner permission required."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val invNo = Formatters.generateInvoiceNumber(dateMillis, ws.sales.size)
                val itemsWithCogs = AccountingEngine.estimateSaleCogs(
                    biz, ws.products, ws.packingBatches, ws.sales, ws.returns, ws.movements, items
                )
                val res = txRepo.recordSale(
                    biz, retailer, invNo, dateMillis, itemsWithCogs, calc,
                    paymentMode, negativeStockOverride, notes, op, devId
                )
                res.onSuccess { saleId ->
                    _statusBanner.value = "Sale $invNo saved (${Formatters.formatRupees(calc.grandTotalPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved(saleId)
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save sale" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun editSale(
        original: SaleRecord,
        retailer: PartyRecord,
        dateMillis: Long,
        items: List<SaleLineItem>,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        reason: String,
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName,
        onSaved: () -> Unit
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val otherSales = ws.sales.filter { it.id != original.id }
                val linkedMovs = ws.movements.filter { it.linkedRecordId == original.id }
                val otherMovs = ws.movements.filter { it.linkedRecordId != original.id }
                val itemsWithCogs = AccountingEngine.estimateSaleCogs(
                    biz, ws.products, ws.packingBatches, otherSales, ws.returns, otherMovs, items
                )
                val res = txRepo.correctPackedSale(
                    biz, original, retailer, dateMillis, itemsWithCogs, calc,
                    paymentMode, negativeStockOverride, notes, linkedMovs, reason, op, devId
                )
                res.onSuccess {
                    _statusBanner.value = "Sale ${original.invoiceNumber} updated (${Formatters.formatRupees(calc.grandTotalPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update sale" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveRawSale(
        retailer: PartyRecord,
        dateMillis: Long,
        rawRateBasis: RateBasis,
        rawRateInputPaise: Long,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        rawVariantId: String = "",
        rawVariantName: String = "",
        onSaved: (String) -> Unit
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        val closedSeason = isDateInClosedSeason(dateMillis)
        if (closedSeason != null && !isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Season '${closedSeason.name}' is closed. Owner permission required."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val invNo = Formatters.generateInvoiceNumber(dateMillis, ws.sales.size)
                val rawVariantObj = AccountingEngine.resolveRawVariants(biz, ws.rawVariants)
                    .firstOrNull { it.id == RawMaterialVariantRecord.normalizeId(rawVariantId) }
                val rawCogs = AccountingEngine.estimateRawSaleCogs(
                    biz, ws.purchases, ws.packingBatches, ws.sales, ws.returns, ws.movements, calc.rawQuantityGrams,
                    rawVariantId = rawVariantId.ifBlank { null },
                    rawVariant = rawVariantObj
                )
                val res = txRepo.recordRawSale(
                    biz, retailer, invNo, dateMillis, rawRateBasis, rawRateInputPaise,
                    calc, rawCogs, paymentMode, negativeStockOverride, notes, op, devId,
                    rawVariantId = rawVariantId,
                    rawVariantName = rawVariantName
                )
                res.onSuccess { saleId ->
                    _statusBanner.value = "Raw Sale $invNo saved (${Formatters.formatRupees(calc.grandTotalPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved(saleId)
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save raw sale" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun editRawSale(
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
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName,
        onSaved: () -> Unit
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val otherSales = ws.sales.filter { it.id != original.id }
                val otherMovs = ws.movements.filter { it.linkedRecordId != original.id }
                val rawVariantObj = AccountingEngine.resolveRawVariants(biz, ws.rawVariants)
                    .firstOrNull { it.id == RawMaterialVariantRecord.normalizeId(rawVariantId) }
                val rawCogs = AccountingEngine.estimateRawSaleCogs(
                    biz, ws.purchases, ws.packingBatches, otherSales, ws.returns, otherMovs, calc.rawQuantityGrams,
                    rawVariantId = rawVariantId.ifBlank { null },
                    rawVariant = rawVariantObj
                )
                val res = txRepo.correctRawSale(
                    biz, original, retailer, dateMillis, rawRateBasis, rawRateInputPaise,
                    calc, rawCogs, paymentMode, negativeStockOverride, notes, reason, op, devId,
                    rawVariantId = rawVariantId,
                    rawVariantName = rawVariantName
                )
                res.onSuccess {
                    _statusBanner.value = "Raw Sale ${original.invoiceNumber} updated (${Formatters.formatRupees(calc.grandTotalPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update raw sale" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun savePayment(
        direction: PaymentDirection,
        party: PartyRecord,
        dateMillis: Long,
        amountPaise: Long,
        mode: PaymentMode,
        referenceNumber: String,
        linkedInvoiceId: String,
        allocatedAmountPaise: Long,
        notes: String,
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val res = txRepo.recordPayment(
                    biz, direction, party, dateMillis, amountPaise, mode,
                    referenceNumber, linkedInvoiceId, allocatedAmountPaise, notes, op, devId
                )
                res.onSuccess {
                    _statusBanner.value = "Payment saved (${Formatters.formatRupees(amountPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save payment" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveExpense(
        dateMillis: Long,
        category: String,
        costBucket: ExpenseBucket,
        amountPaise: Long,
        mode: PaymentMode,
        description: String,
        partyId: String,
        partyName: String,
        linkedRecordId: String,
        includedInBatchCost: Boolean,
        paidNowPaise: Long = amountPaise,
        paymentDateMillis: Long = dateMillis,
        paymentReference: String = "",
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val res = txRepo.recordExpense(
                    business = biz,
                    dateMillis = dateMillis,
                    category = category,
                    costBucket = costBucket,
                    amountPaise = amountPaise,
                    mode = mode,
                    description = description,
                    partyId = partyId,
                    partyName = partyName,
                    linkedRecordId = linkedRecordId,
                    includedInBatchCost = includedInBatchCost,
                    operator = op,
                    deviceId = devId,
                    paidNowPaise = paidNowPaise,
                    paymentDateMillis = paymentDateMillis,
                    paymentReference = paymentReference
                )
                res.onSuccess {
                    val statusMsg = when {
                        paidNowPaise <= 0L -> "Unpaid bill saved"
                        paidNowPaise < amountPaise -> "Partial payment (${Formatters.formatRupees(paidNowPaise)}) saved"
                        else -> "Paid expense saved"
                    }
                    _statusBanner.value = "$statusMsg (${Formatters.formatRupees(amountPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save expense" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun editExpense(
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
        reason: String,
        onSaved: () -> Unit
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
                val res = txRepo.correctExpense(
                    business = biz,
                    original = original,
                    dateMillis = dateMillis,
                    category = category,
                    costBucket = costBucket,
                    amountPaise = amountPaise,
                    mode = mode,
                    description = description,
                    partyId = partyId,
                    partyName = partyName,
                    includedInBatchCost = includedInBatchCost,
                    existingExpensePayments = ws.expensePayments,
                    paidNowPaise = paidNowPaise,
                    paymentDateMillis = paymentDateMillis,
                    paymentReference = paymentReference,
                    reason = reason,
                    operator = op,
                    deviceId = devId
                )
                res.onSuccess {
                    _statusBanner.value = "Expense updated (${Formatters.formatRupees(amountPaise)})"
                    triggerBackgroundSheetsSync()
                    onSaved()
                }.onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update expense" }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun payExpense(
        expense: ExpenseRecord,
        existingPaidPaise: Long,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        onSaved: () -> Unit = {}
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Expense payment recorded (${Formatters.formatRupees(amountPaise)})") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.recordExpensePayment(
                biz, expense, existingPaidPaise, amountPaise, paymentDateMillis,
                mode, referenceNumber, description, op, devId
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun resolveLegacyExpense(
        expense: ExpenseRecord,
        markAsPaid: Boolean,
        paymentMode: PaymentMode,
        paymentDateMillis: Long = expense.dateMillis,
        onResolved: () -> Unit = {}
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        val msg = if (markAsPaid) "Legacy expense confirmed as PAID" else "Legacy expense marked UNPAID"
        runAction(msg) {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.resolveLegacyExpense(biz, expense, markAsPaid, paymentMode, paymentDateMillis, op, devId)
                .also { if (it.isSuccess) onResolved() }
        }
    }

    fun saveReturn(
        returnType: ReturnType,
        party: PartyRecord,
        linkedRecordId: String,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGrams: Long,
        packets: Long,
        amountPaise: Long,
        reason: String,
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Return recorded") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.recordReturn(biz, returnType, party, linkedRecordId, product, dateMillis, quantityGrams, packets, amountPaise, reason, op, devId)
                .also { if (it.isSuccess) onSaved() }
        }
    }

    fun saveStockAdjustment(
        stockType: StockType,
        product: ProductRecord?,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        reason: String,
        rawVariantId: String = "",
        rawVariantName: String = "",
        onSaved: () -> Unit
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Stock adjustment recorded") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.recordStockAdjustment(
                biz, stockType, product, System.currentTimeMillis(),
                quantityGramsDelta, packetsDelta, costPaise, reason, op, devId,
                rawVariantId = rawVariantId, rawVariantName = rawVariantName
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun saveCashFlow(flowType: CashFlowType, account: String, amountPaise: Long, notes: String, onSaved: () -> Unit) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Cash flow recorded") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.recordCashFlow(biz, flowType, account, System.currentTimeMillis(), amountPaise, notes, op, devId)
                .also { if (it.isSuccess) onSaved() }
        }
    }

    fun editPayment(
        original: PaymentRecord,
        party: PartyRecord,
        dateMillis: Long,
        amountPaise: Long,
        mode: PaymentMode,
        referenceNumber: String,
        linkedInvoiceId: String,
        allocatedAmountPaise: Long,
        notes: String,
        reason: String,
        onSaved: () -> Unit = {}
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        runAction("Payment updated (${Formatters.formatRupees(amountPaise)})") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.correctPayment(
                biz, original, party, dateMillis, amountPaise, mode,
                referenceNumber, linkedInvoiceId, allocatedAmountPaise, notes, reason, op, devId
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun editExpensePayment(
        original: ExpensePaymentRecord,
        parentExpense: ExpenseRecord,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        reason: String,
        onSaved: () -> Unit = {}
    ) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        runAction("Expense payment updated (${Formatters.formatRupees(amountPaise)})") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.correctExpensePayment(
                biz, original, parentExpense, ws.expensePayments, amountPaise, paymentDateMillis,
                mode, referenceNumber, description, reason, op, devId
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun editReturn(
        original: ReturnRecord,
        party: PartyRecord,
        linkedRecordId: String,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGrams: Long,
        packets: Long,
        amountPaise: Long,
        returnReason: String,
        reason: String,
        onSaved: () -> Unit = {}
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        runAction("Return updated") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.correctReturn(
                biz, original, party, linkedRecordId, product, dateMillis, quantityGrams,
                packets, amountPaise, returnReason, reason, op, devId
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun editStockAdjustment(
        original: InventoryMovementRecord,
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        adjustmentReason: String,
        reason: String,
        onSaved: () -> Unit = {}
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        runAction("Stock adjustment updated") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.correctStockAdjustment(
                biz, original, stockType, product, dateMillis, quantityGramsDelta,
                packetsDelta, costPaise, adjustmentReason, reason, op, devId
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun editCashFlow(
        original: CashFlowRecord,
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        reason: String,
        onSaved: () -> Unit = {}
    ) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can edit posted entries."
            return
        }
        runAction("Cash/bank entry updated") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.correctCashFlow(
                biz, original, flowType, account, dateMillis, amountPaise, notes, reason, op, devId
            ).also { if (it.isSuccess) onSaved() }
        }
    }

    fun reverseEntry(collectionName: String, docId: String, reason: String, onReversed: () -> Unit = {}) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        val linkedExpPayments = if (collectionName == "expenses") {
            ws.expensePayments.filter { it.expenseId == docId }
        } else emptyList()
        val linkedMovementIds = if (collectionName == "inventoryMovements") emptyList() else {
            ws.movements.filter { it.linkedRecordId == docId }.map { it.id }
        }
        val remainingExpPaid = if (collectionName == "expensePayments") {
            val target = ws.expensePayments.firstOrNull { it.id == docId }
            target?.let { t ->
                ws.expensePayments
                    .filter { it.expenseId == t.expenseId && it.id != docId && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED }
                    .sumOf { it.amountPaise }
            }
        } else null
        runAction("Entry reversed with audit trail") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.reverseEntry(biz, collectionName, docId, reason, op, devId, linkedExpPayments, linkedMovementIds, remainingExpPaid)
                .also { if (it.isSuccess) onReversed() }
        }
    }

    fun restoreEntry(collectionName: String, docId: String, reason: String, onRestored: () -> Unit = {}) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        if (!isAuthenticatedOwner(biz)) {
            _statusBanner.value = "Only Owner/Admin can restore reversed records."
            return
        }
        val linkedExpPayments = if (collectionName == "expenses") {
            ws.expensePayments.filter { it.expenseId == docId && it.reversalReason.startsWith("Parent expenses deleted:") }
        } else emptyList()
        val linkedMovementIds = if (collectionName == "inventoryMovements") emptyList() else {
            ws.movements.filter { it.linkedRecordId == docId }.map { it.id }
        }
        val restoredExpPaid = if (collectionName == "expensePayments") {
            val target = ws.expensePayments.firstOrNull { it.id == docId }
            target?.let { t ->
                ws.expensePayments
                    .filter { it.expenseId == t.expenseId && (it.id == docId || EntryStatus.fromRaw(it.status) == EntryStatus.POSTED) }
                    .sumOf { it.amountPaise }
            }
        } else null
        runAction("Entry restored with new correction version") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.restoreEntry(biz, collectionName, docId, reason, op, devId, linkedExpPayments, linkedMovementIds, restoredExpPaid)
                .also { if (it.isSuccess) onRestored() }
        }
    }

    fun saveSeasonSnapshot(seasonId: String, seasonName: String, note: String) {
        val ws = workspace.value
        val biz = ws.business ?: return
        val op = effectiveOperator() ?: return
        val rep = seasonReport.value ?: return
        val nextVersion = (ws.seasonReports.filter { it.seasonId == seasonId }.maxOfOrNull { it.version } ?: 0L) + 1L
        runAction("Season closing snapshot v$nextVersion saved") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.saveSeasonSnapshot(biz, seasonId, seasonName, nextVersion, rep, note, op, devId)
        }
    }

    fun createSeason(name: String, startMillis: Long, endMillis: Long) {
        val biz = workspace.value.business ?: return
        runAction("Season '$name' created") {
            txRepo.createSeason(biz, name, startMillis, endMillis)
        }
    }

    fun closeSeason(season: SeasonRecord) {
        val biz = workspace.value.business ?: return
        val op = effectiveOperator() ?: return
        runAction("Season '${season.name}' closed & protected") {
            val devId = _deviceId.value.ifBlank { prefsStore.getOrCreateDeviceId() }
            txRepo.closeSeason(biz, season, op, devId)
        }
    }

    /**
     * Dispatches pending or failed Google Sheets sync events via the configured Apps Script / Cloud Function webhook.
     */
    fun triggerBackgroundSheetsSync(includeSyncedForReconcile: Boolean = false) {
        val ws = workspace.value
        val biz = ws.business ?: return
        if (biz.sheetsWebhookUrl.isBlank() || !_isOnline.value) return
        val targets = ws.syncQueue.filter { ev ->
            val st = SyncStatus.fromRaw(ev.syncStatus)
            includeSyncedForReconcile || st == SyncStatus.PENDING || st == SyncStatus.FAILED
        }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var syncedCount = 0
            var failedCount = 0
            for (ev in targets) {
                txRepo.updateSyncQueueStatus(biz.id, ev.id, SyncStatus.SYNCING, ev.retryCount, "", ev.lastSyncedAtMillis)
                val result = sheetsSyncManager.dispatchSyncEvent(biz.sheetsWebhookUrl, biz.sheetsSpreadsheetId, ev)
                if (result.succeeded) {
                    syncedCount++
                    txRepo.updateSyncQueueStatus(biz.id, ev.id, SyncStatus.SYNCED, ev.retryCount, "", System.currentTimeMillis())
                } else {
                    failedCount++
                    txRepo.updateSyncQueueStatus(biz.id, ev.id, SyncStatus.FAILED, ev.retryCount + 1L, result.errorMessage, ev.lastSyncedAtMillis)
                }
            }
            if (includeSyncedForReconcile) {
                _statusBanner.value = "Sheets sync complete: $syncedCount synced, $failedCount failed"
            }
        }
    }

    suspend fun clearLocalPrefsBeforeSignOut() {
        prefsStore.clearSessionSelection()
    }

    private data class Group1(
        val members: List<MemberProfile>,
        val devices: List<DeviceRecord>,
        val joinRequests: List<JoinRequest>,
        val suppliers: List<PartyRecord>,
        val retailers: List<PartyRecord>
    )
    private data class Group2(
        val products: List<ProductRecord>,
        val purchases: List<PurchaseRecord>,
        val packing: List<PackingBatchRecord>,
        val sales: List<SaleRecord>,
        val payments: List<PaymentRecord>
    )
    private data class Group3(
        val expenses: List<ExpenseRecord>,
        val movements: List<InventoryMovementRecord>,
        val returns: List<ReturnRecord>,
        val cashFlows: List<CashFlowRecord>,
        val seasons: List<SeasonRecord>
    )
    private data class Group4(
        val reports: List<SeasonReportSnapshot>,
        val logs: List<AuditLogRecord>,
        val queue: List<SyncQueueEvent>,
        val meta: SyncSnapshotMeta,
        val expensePayments: List<ExpensePaymentRecord>
    )

    private fun emptyHomeMetrics() = HomeDashboardMetrics(
        todaySalesPaise = 0L,
        todayRawSalesPaise = 0L,
        todayPackedSalesPaise = 0L,
        todayPurchasesPaise = 0L,
        totalReceivableFromRetailersPaise = 0L,
        totalPayableToSuppliersPaise = 0L,
        totalUnpaidExpensesPaise = 0L,
        cashBalancePaise = 0L,
        bankBalancePaise = 0L,
        availableRawGrams = 0L,
        availableFinishedPackets = 0L,
        availableFinishedGrams = 0L,
        todayProfitEstimatePaise = 0L,
        todayCogsPaise = 0L,
        todayExpensesPaise = 0L,
        legacyUnreviewedExpenseCount = 0
    )

    private fun emptyCashBankEstimate() = CashBankEstimate(
        cashBalancePaise = 0L,
        bankBalancePaise = 0L,
        cashReceivedPaise = 0L,
        cashPaidPaise = 0L,
        bankReceivedPaise = 0L,
        bankPaidPaise = 0L,
        ownerCapitalInPaise = 0L,
        ownerWithdrawalsPaise = 0L
    )

    private fun emptyRawStockSummary() = RawStockSummary(
        openingGrams = 0L,
        purchasedGrams = 0L,
        consumedInPackingGrams = 0L,
        purchaseReturnsGrams = 0L,
        adjustmentsGrams = 0L,
        availableGrams = 0L,
        valuationPaise = 0L,
        avgCostPerKgPaise = 0L
    )

    companion object {
        private const val TAG = "BusinessVM"
    }
}
