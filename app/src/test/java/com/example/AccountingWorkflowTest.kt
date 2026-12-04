package com.example

import com.example.data.GoogleSheetsSyncManager
import com.example.domain.AccountingEngine
import com.example.domain.Formatters
import com.example.model.*
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

/**
 * End-to-end deterministic accounting, stock valuation, multi-operator, sync idempotency,
 * and Season-End Final Report verification covering Section 25 Tests 1–8.
 */
class AccountingWorkflowTest {

    private val baseTime = 1760000000000L // Fixed timestamp in range

    private fun sampleBusiness(
        openingRawGrams: Long = 0L,
        openingRawValPaise: Long = 0L,
        openingCashPaise: Long = 0L,
        costingMethod: CostingMethod = CostingMethod.FIFO
    ) = Business(
        id = "biz_1",
        name = "Sharma Mungfali Bhandar",
        ownerUid = "uid_owner",
        memberUids = listOf("uid_owner", "uid_staff"),
        adminUids = listOf("uid_owner"),
        costingMethod = costingMethod.name,
        openingRawStockGrams = openingRawGrams,
        openingRawStockValuePaise = openingRawValPaise,
        openingCashPaise = openingCashPaise
    )

    private fun sampleProduct500g() = ProductRecord(
        id = "prod_500g",
        businessId = "biz_1",
        name = "Mungfali 500g",
        packetWeightGrams = 500L,
        packagingCostPerPacketPaise = 200L, // ₹2
        defaultSellingRatePaise = 7000L // ₹70
    )

    // TEST 1 — Supplier Purchase + Immediate Payment + Raw Stock Update
    @Test
    fun test1_supplierPurchaseAndRawStockAndPayable() {
        val biz = sampleBusiness()
        val supplier = PartyRecord(id = "sup_1", businessId = "biz_1", name = "Kisan Mandi")

        // 500 kg @ ₹90/kg = ₹45,000, paid ₹15,000 now
        val calc = AccountingEngine.calculatePurchase(
            grossGrams = 500_000L,
            deductionGrams = 0L,
            rateInputPaise = 90_00L,
            rateBasis = RateBasis.PER_KG,
            additionalCostPaise = 0L,
            discountPaise = 0L,
            paidNowPaise = 15_000_00L
        )
        assertEquals(45_000_00L, calc.finalAmountPaise)
        assertEquals(30_000_00L, calc.outstandingPaise)

        val purchase = PurchaseRecord(
            id = "pur_1",
            businessId = "biz_1",
            supplierId = supplier.id,
            supplierName = supplier.name,
            dateMillis = baseTime,
            grossGrams = calc.grossGrams,
            acceptedGrams = calc.acceptedGrams,
            ratePerKgPaise = calc.ratePerKgPaise,
            basicAmountPaise = calc.basicAmountPaise,
            finalAmountPaise = calc.finalAmountPaise,
            landedCostPaise = calc.landedCostPaise,
            paidNowPaise = 15_000_00L,
            status = EntryStatus.POSTED.name
        )
        val payment = PaymentRecord(
            id = "pay_1",
            businessId = "biz_1",
            direction = PaymentDirection.SUPPLIER_PAYMENT.name,
            partyId = supplier.id,
            partyName = supplier.name,
            dateMillis = baseTime,
            amountPaise = 15_000_00L,
            mode = PaymentMode.CASH.name,
            status = EntryStatus.POSTED.name
        )

        val rawStock = AccountingEngine.computeRawStockSummary(biz, listOf(purchase), emptyList(), emptyList(), emptyList())
        assertEquals(500_000L, rawStock.availableGrams)
        assertEquals(45_000_00L, rawStock.valuationPaise)

        val supSummary = AccountingEngine.computeSupplierSummary(supplier, listOf(purchase), listOf(payment), emptyList())
        assertEquals(45_000_00L, supSummary.totalPurchaseValuePaise)
        assertEquals(15_000_00L, supSummary.totalPaidPaise)
        assertEquals(30_000_00L, supSummary.currentPayablePaise)
    }

    // TEST 2 — Packing Conversion (Raw -> Finished Stock) + Cost per Packet + No Double Counting
    @Test
    fun test2_packingConversionAndNoDoubleCounting() {
        val biz = sampleBusiness()
        val prod = sampleProduct500g()
        val purchase = PurchaseRecord(
            id = "pur_1",
            supplierId = "sup_1",
            dateMillis = baseTime,
            acceptedGrams = 500_000L,
            ratePerKgPaise = 90_00L,
            basicAmountPaise = 45_000_00L,
            finalAmountPaise = 45_000_00L,
            landedCostPaise = 45_000_00L,
            status = EntryStatus.POSTED.name
        )

        // Consume 200 kg raw -> produce 380 packets of 500g (= 190 kg finished, 10 kg wastage = 5%)
        // Raw cost = 200 * ₹90 = ₹18,000; Packaging = ₹760; Labour = ₹1,240 -> Total = ₹20,000
        val packCalc = AccountingEngine.estimatePackingBatch(
            business = biz,
            purchases = listOf(purchase),
            packingBatches = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            rawConsumedGrams = 200_000L,
            product = prod,
            packetsProduced = 380L,
            actualFinishedGrams = null,
            packagingCostPaise = 760_00L,
            labourCostPaise = 1_240_00L,
            otherPackingCostPaise = 0L
        )

        assertEquals(190_000L, packCalc.finishedNetGrams)
        assertEquals(10_000L, packCalc.wastageGrams)
        assertEquals(95.0, packCalc.yieldPercent, 0.01)
        assertEquals(18_000_00L, packCalc.rawMaterialCostPaise)
        assertEquals(20_000_00L, packCalc.totalBatchCostPaise)
        // ₹20,000 / 380 = 5263 paise (₹52.63/pkt)
        assertEquals(5263L, packCalc.costPerPacketPaise)
        // 10 kg unexplained variance (>2% threshold) should prompt for variance reason
        assertTrue(packCalc.requiresVarianceReason)
        assertNotNull(packCalc.wastageWarning)

        val batch = PackingBatchRecord(
            id = "pck_1",
            dateMillis = baseTime + 1000,
            rawConsumedGrams = 200_000L,
            productId = prod.id,
            productName = prod.name,
            packetWeightGrams = prod.packetWeightGrams,
            packetsProduced = 380L,
            finishedNetGrams = packCalc.finishedNetGrams,
            wastageGrams = packCalc.wastageGrams,
            rawMaterialCostPaise = packCalc.rawMaterialCostPaise,
            packagingCostPaise = packCalc.packagingCostPaise,
            labourCostPaise = packCalc.labourCostPaise,
            totalBatchCostPaise = packCalc.totalBatchCostPaise,
            costPerPacketPaise = packCalc.costPerPacketPaise,
            status = EntryStatus.POSTED.name
        )

        val rawAfter = AccountingEngine.computeRawStockSummary(biz, listOf(purchase), listOf(batch), emptyList(), emptyList())
        assertEquals(300_000L, rawAfter.availableGrams) // 500 - 200 = 300 kg
        assertEquals(27_000_00L, rawAfter.valuationPaise)

        val finAfter = AccountingEngine.computeFinishedStockList(listOf(prod), listOf(batch), emptyList(), emptyList(), emptyList())
        assertEquals(380L, finAfter.first().availablePackets)
        assertEquals(20_000_00L, finAfter.first().valuationPaise)
    }

    // TEST 3 & TEST 4 — Retailer Sale + Finished Stock + Multiple Partial Payments
    @Test
    fun test3And4_retailerSaleAndMultiplePartialPayments() {
        val biz = sampleBusiness()
        val prod = sampleProduct500g()
        val retailer = PartyRecord(id = "ret_1", name = "Gupta Kirana")

        val batch = PackingBatchRecord(
            id = "pck_1",
            dateMillis = baseTime,
            rawConsumedGrams = 200_000L,
            productId = prod.id,
            productName = prod.name,
            packetWeightGrams = 500L,
            packetsProduced = 400L,
            finishedNetGrams = 200_000L,
            totalBatchCostPaise = 20_000_00L, // ₹50/pkt exact
            costPerPacketPaise = 50_00L,
            status = EntryStatus.POSTED.name
        )

        // Sell 200 packets @ ₹70/pkt = ₹14,000; received ₹4,000 immediately
        val rawItems = listOf(
            SaleLineItem(prod.id, prod.name, 500L, 200L, 70_00L, 14_000_00L)
        )
        val itemsWithCogs = AccountingEngine.estimateSaleCogs(
            biz, listOf(prod), listOf(batch), emptyList(), emptyList(), emptyList(), rawItems
        )
        assertEquals(10_000_00L, itemsWithCogs.first().lineCogsPaise) // 200 * ₹50 = ₹10,000

        val saleCalc = AccountingEngine.calculateSale(itemsWithCogs, 0L, 0L, false, 0L, 4_000_00L)
        assertEquals(14_000_00L, saleCalc.grandTotalPaise)
        assertEquals(10_000_00L, saleCalc.outstandingPaise)

        val sale = SaleRecord(
            id = "sal_1",
            invoiceNumber = "INV-001",
            retailerId = retailer.id,
            retailerName = retailer.name,
            dateMillis = baseTime + 2000,
            items = itemsWithCogs,
            totalPackets = 200L,
            totalWeightGrams = 100_000L,
            grossAmountPaise = 14_000_00L,
            netSaleAmountPaise = 14_000_00L,
            grandTotalPaise = 14_000_00L,
            receivedNowPaise = 4_000_00L,
            cogsPaise = 10_000_00L,
            status = EntryStatus.POSTED.name
        )

        // Test 4: Multiple partial receipts: ₹4,000 on sale + ₹3,500 UPI + ₹2,500 Cash = ₹10,000 received -> ₹4,000 pending
        val payments = listOf(
            PaymentRecord("p1", "biz_1", direction = PaymentDirection.RETAILER_RECEIPT.name, partyId = retailer.id, dateMillis = baseTime + 2000, amountPaise = 4_000_00L, mode = PaymentMode.CASH.name),
            PaymentRecord("p2", "biz_1", direction = PaymentDirection.RETAILER_RECEIPT.name, partyId = retailer.id, dateMillis = baseTime + 5000, amountPaise = 3_500_00L, mode = PaymentMode.UPI.name),
            PaymentRecord("p3", "biz_1", direction = PaymentDirection.RETAILER_RECEIPT.name, partyId = retailer.id, dateMillis = baseTime + 8000, amountPaise = 2_500_00L, mode = PaymentMode.CASH.name)
        )

        val retSummary = AccountingEngine.computeRetailerSummary(retailer, listOf(sale), payments, emptyList())
        assertEquals(14_000_00L, retSummary.totalSalesValuePaise)
        assertEquals(10_000_00L, retSummary.totalReceivedPaise)
        assertEquals(4_000_00L, retSummary.currentReceivablePaise)
        assertEquals(4_000_00L, retSummary.grossProfitContributionPaise) // ₹14,000 - ₹10,000 COGS

        val finAfter = AccountingEngine.computeFinishedStockList(listOf(prod), listOf(batch), listOf(sale), emptyList(), emptyList())
        assertEquals(200L, finAfter.first().availablePackets) // 400 - 200 = 200 pkts remaining
    }

    // TEST 5 — Operator Attribution & PIN Hashing & Multi-Device Access
    @Test
    fun test5_operatorAttributionAndPinSecurity() {
        val hash1 = Formatters.hashPin("1234")
        val hash2 = Formatters.hashPin("1234")
        val hashWrong = Formatters.hashPin("4321")
        assertTrue(hash1.length == 64)
        assertEquals(hash1, hash2)
        assertNotEquals(hash1, hashWrong)
        assertEquals("", Formatters.hashPin(""))

        val biz = sampleBusiness()
        assertTrue("uid_owner" in biz.memberUids)
        assertTrue("uid_staff" in biz.memberUids)
        assertFalse("uid_staff" in biz.adminUids)
    }

    // TEST 6 & TEST 7 — Google Sheets Mirror Sync Idempotency, Validation & Error Handling
    @Test
    fun test6And7_googleSheetsSyncValidationAndRetry() = runTest {
        val event = SyncQueueEvent(
            id = "sales_sal_1",
            businessId = "biz_1",
            tabName = "Sales",
            entityType = "sales",
            entityId = "sal_1",
            payloadSummary = "Sale INV-001",
            deviceId = "dev_1"
        )

        // Blank webhook fails gracefully without crashing
        val manager = GoogleSheetsSyncManager()
        val blankRes = manager.dispatchSyncEvent("", "", event)
        assertFalse(blankRes.succeeded)
        assertTrue(blankRes.errorMessage.contains("not configured"))

        // Non-HTTPS webhook rejected for security
        val httpRes = manager.dispatchSyncEvent("http://insecure.example.com", "", event)
        assertFalse(httpRes.succeeded)
        assertTrue(httpRes.errorMessage.contains("https://"))

        // Simulated 200 OK Apps Script webhook succeeds
        val okClient = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"ok":true,"rowId":"sal_1"}""".toResponseBody())
                .build()
        }.build()
        val okManager = GoogleSheetsSyncManager(okClient)
        val okRes = okManager.dispatchSyncEvent("https://script.google.com/macros/s/demo/exec", "sheet_1", event)
        assertTrue(okRes.succeeded)

        // Apps Script template contains idempotent rowId lookup
        val template = GoogleSheetsSyncManager.getAppsScriptSetupTemplate()
        assertTrue(template.contains("indexOf(rowId)"))
        assertEquals(18, GoogleSheetsSyncManager.ALL_SHEET_TABS.size)
    }

    // TEST 8 — Season-End Final Report with Opening Balances, Discounts, Returns, Stock Adjustments, FIFO COGS & Expenses
    @Test
    fun test8_seasonEndFinalReportCompletenessAndProfitFormula() {
        val biz = sampleBusiness(
            openingRawGrams = 100_000L, // 100 kg opening @ ₹80/kg = ₹8,000
            openingRawValPaise = 8_000_00L,
            openingCashPaise = 20_000_00L
        )
        val supplier = PartyRecord(id = "sup_1", name = "Mandi Supplier")
        val retailer = PartyRecord(id = "ret_1", name = "City Retailer")
        val prod = sampleProduct500g()

        // Purchase 200 kg @ ₹100/kg = ₹20,000
        val purchase = PurchaseRecord(
            id = "pur_1", supplierId = supplier.id, supplierName = supplier.name, dateMillis = baseTime,
            acceptedGrams = 200_000L, ratePerKgPaise = 100_00L, basicAmountPaise = 20_000_00L,
            finalAmountPaise = 20_000_00L, landedCostPaise = 20_000_00L
        )

        // Pack 150 kg using FIFO: 100 kg @ ₹80 (₹8,000) + 50 kg @ ₹100 (₹5,000) = ₹13,000 raw + ₹2,000 packing = ₹15,000 for 300 packets (₹50/pkt)
        val packCalc = AccountingEngine.estimatePackingBatch(
            biz, listOf(purchase), emptyList(), emptyList(), emptyList(),
            rawConsumedGrams = 150_000L, product = prod, packetsProduced = 300L,
            actualFinishedGrams = 150_000L, packagingCostPaise = 1_000_00L, labourCostPaise = 1_000_00L, otherPackingCostPaise = 0L
        )
        assertEquals(13_000_00L, packCalc.rawMaterialCostPaise)
        assertEquals(15_000_00L, packCalc.totalBatchCostPaise)
        assertEquals(50_00L, packCalc.costPerPacketPaise)

        val batch = PackingBatchRecord(
            id = "pck_1", dateMillis = baseTime + 1000, rawConsumedGrams = 150_000L,
            productId = prod.id, productName = prod.name, packetWeightGrams = 500L,
            packetsProduced = 300L, finishedNetGrams = 150_000L, wastageGrams = 0L,
            rawMaterialCostPaise = 13_000_00L, packagingCostPaise = 1_000_00L, labourCostPaise = 1_000_00L,
            totalBatchCostPaise = 15_000_00L, costPerPacketPaise = 50_00L
        )

        // Sell 200 packets @ ₹80 = ₹16,000 gross, ₹500 discount -> ₹15,500 net sales, COGS = 200 * ₹50 = ₹10,000
        val sale = SaleRecord(
            id = "sal_1", invoiceNumber = "INV-1", retailerId = retailer.id, retailerName = retailer.name,
            dateMillis = baseTime + 2000,
            items = listOf(SaleLineItem(prod.id, prod.name, 500L, 200L, 80_00L, 16_000_00L, 10_000_00L)),
            totalPackets = 200L, totalWeightGrams = 100_000L,
            grossAmountPaise = 16_000_00L, discountPaise = 500_00L, netSaleAmountPaise = 15_500_00L,
            grandTotalPaise = 15_500_00L, receivedNowPaise = 10_000_00L, cogsPaise = 10_000_00L
        )

        // Sale Return: 10 packets worth ₹800
        val saleReturn = ReturnRecord(
            id = "rtn_1", returnType = ReturnType.SALE_RETURN.name, partyId = retailer.id, partyName = retailer.name,
            productId = prod.id, productName = prod.name, dateMillis = baseTime + 3000,
            quantityGrams = 5_000L, packets = 10L, amountPaise = 800_00L, reason = "Torn pouch"
        )

        // Expenses: ₹1,200 Electricity (operating, relevant) + ₹1,000 Labour (already includedInBatchCost = true -> MUST BE EXCLUDED)
        val expenses = listOf(
            ExpenseRecord(id = "e1", dateMillis = baseTime + 2500, category = "Electricity", costBucket = ExpenseBucket.OPERATING.name, amountPaise = 1_200_00L, mode = PaymentMode.CASH.name, includedInBatchCost = false),
            ExpenseRecord(id = "e2", dateMillis = baseTime + 2500, category = "Labour", costBucket = ExpenseBucket.PACKING.name, amountPaise = 1_000_00L, mode = PaymentMode.CASH.name, includedInBatchCost = true)
        )

        // Raw stock adjustment: -5 kg spoilage
        val adjustment = InventoryMovementRecord(
            id = "adj_1", dateMillis = baseTime + 4000, stockType = StockType.RAW.name,
            movementType = MovementType.STOCK_ADJUSTMENT.name, quantityGramsDelta = -5_000L, reason = "Moisture loss"
        )

        val payments = listOf(
            PaymentRecord("p1", direction = PaymentDirection.RETAILER_RECEIPT.name, partyId = retailer.id, dateMillis = baseTime + 2000, amountPaise = 10_000_00L, mode = PaymentMode.CASH.name),
            PaymentRecord("p2", direction = PaymentDirection.SUPPLIER_PAYMENT.name, partyId = supplier.id, dateMillis = baseTime + 2000, amountPaise = 12_000_00L, mode = PaymentMode.UPI.name)
        )

        val report = AccountingEngine.generateSeasonReport(
            business = biz,
            suppliers = listOf(supplier),
            retailers = listOf(retailer),
            products = listOf(prod),
            purchases = listOf(purchase),
            packingBatches = listOf(batch),
            sales = listOf(sale),
            payments = payments,
            expenses = expenses,
            returns = listOf(saleReturn),
            movements = listOf(adjustment),
            cashFlows = emptyList(),
            startDateMillis = baseTime - 10_000,
            endDateMillis = baseTime + 10_000
        )

        // Net Sales = ₹15,500 - ₹800 return = ₹14,700
        assertEquals(14_700_00L, report.totalNetSalesPaise)
        // COGS = ₹10,000
        assertEquals(10_000_00L, report.cogsPaise)
        // Gross Profit = ₹14,700 - ₹10,000 = ₹4,700
        assertEquals(4_700_00L, report.grossProfitPaise)
        // Relevant Expenses = ₹1,200 ONLY (₹1,000 already in batch cost excluded!)
        assertEquals(1_200_00L, report.totalRelevantExpensesPaise)
        // Net Profit = ₹4,700 - ₹1,200 = ₹3,500
        assertEquals(3_500_00L, report.netProfitBeforeTaxPaise)
        // Closing Raw Stock = 100 open + 200 bought - 150 packed - 5 adjustment = 145 kg
        assertEquals(145_000L, report.closingRawStock.availableGrams)
        // Closing Finished Stock = 300 produced - 200 sold + 10 returned = 110 packets
        assertEquals(110L, report.totalClosingFinishedPackets)
        // Pending Receivable = ₹15,500 - ₹10,000 recd - ₹800 return = ₹4,700
        assertEquals(4_700_00L, report.totalOutstandingReceivablesPaise)
        // Pending Payable = ₹20,000 - ₹12,000 paid = ₹8,000
        assertEquals(8_000_00L, report.totalOutstandingPayablesPaise)
    }

    // TEST 9 — Cash/Bank Fix: includedInBatchCost=true PAID expense reduces Cash/Bank, excluded from P&L
    @Test
    fun test9_includedInBatchCostPaidReducesCashBankButExcludedFromPnl() {
        val biz = sampleBusiness(openingCashPaise = 10_000_00L)
        val exp = ExpenseRecord(
            id = "exp_lab_1",
            dateMillis = baseTime,
            category = "Packing Labour",
            costBucket = ExpenseBucket.PACKING.name,
            amountPaise = 500_00L,
            mode = PaymentMode.CASH.name,
            includedInBatchCost = true,
            paymentStatus = ExpensePaymentStatus.PAID.name,
            paidAmountPaise = 500_00L
        )
        val expPay = ExpensePaymentRecord(
            id = "epay_1",
            expenseId = exp.id,
            expenseCategory = exp.category,
            dateMillis = baseTime,
            amountPaise = 500_00L,
            mode = PaymentMode.CASH.name,
            account = PaymentAccount.CASH.name
        )

        val cb = AccountingEngine.computeCashBankEstimate(
            business = biz,
            payments = emptyList(),
            expenses = listOf(exp),
            cashFlows = emptyList(),
            expensePayments = listOf(expPay)
        )
        // Cash MUST drop by ₹500 even though includedInBatchCost = true!
        assertEquals(9_500_00L, cb.cashBalancePaise)
        assertEquals(500_00L, cb.cashPaidPaise)

        val report = AccountingEngine.generateSeasonReport(
            business = biz,
            suppliers = emptyList(),
            retailers = emptyList(),
            products = emptyList(),
            purchases = emptyList(),
            packingBatches = emptyList(),
            sales = emptyList(),
            payments = emptyList(),
            expenses = listOf(exp),
            returns = emptyList(),
            movements = emptyList(),
            cashFlows = emptyList(),
            startDateMillis = baseTime - 10_000,
            endDateMillis = baseTime + 10_000,
            expensePayments = listOf(expPay)
        )
        // P&L MUST exclude it to avoid double counting with packing batch cost
        assertEquals(0L, report.totalRelevantExpensesPaise)
        assertEquals(500_00L, report.totalExpenseCashPaidInPeriodPaise)
    }

    // TEST 10 — Unpaid, Partially Paid (multi-payment) & Legacy Review Expense Tracking
    @Test
    fun test10_unpaidPartialAndLegacyExpensesCashBankAndPnl() {
        val biz = sampleBusiness(openingCashPaise = 5_000_00L).copy(openingBankPaise = 8_000_00L)

        // 1) Unpaid electricity bill ₹1,000 -> reduces P&L, ZERO cash/bank impact
        val unpaidExp = ExpenseRecord(
            id = "e_unpaid", dateMillis = baseTime, category = "Electricity",
            costBucket = ExpenseBucket.OPERATING.name, amountPaise = 1_000_00L,
            mode = PaymentMode.CASH.name, paymentStatus = ExpensePaymentStatus.UNPAID.name, paidAmountPaise = 0L
        )
        // 2) Partially paid rent ₹3,000 -> ₹1,000 Cash + ₹500 UPI + ₹300 OTHER = ₹1,800 paid, ₹1,200 outstanding
        val partialExp = ExpenseRecord(
            id = "e_partial", dateMillis = baseTime, category = "Shop Rent",
            costBucket = ExpenseBucket.OPERATING.name, amountPaise = 3_000_00L,
            mode = PaymentMode.CASH.name, paymentStatus = ExpensePaymentStatus.PARTIALLY_PAID.name, paidAmountPaise = 1_800_00L
        )
        val partialPays = listOf(
            ExpensePaymentRecord("ep1", expenseId = "e_partial", dateMillis = baseTime, amountPaise = 1_000_00L, mode = PaymentMode.CASH.name, account = PaymentAccount.CASH.name),
            ExpensePaymentRecord("ep2", expenseId = "e_partial", dateMillis = baseTime + 1000, amountPaise = 500_00L, mode = PaymentMode.UPI.name, account = PaymentAccount.BANK.name),
            ExpensePaymentRecord("ep3", expenseId = "e_partial", dateMillis = baseTime + 2000, amountPaise = 300_00L, mode = PaymentMode.OTHER.name, account = PaymentAccount.OTHER.name)
        )
        // 3) Legacy pre-overhaul expense (blank paymentStatus, no ExpensePaymentRecord) -> surfaced as LEGACY_REVIEW
        val legacyExp = ExpenseRecord(
            id = "e_legacy", dateMillis = baseTime, category = "Repairs",
            costBucket = ExpenseBucket.OTHER.name, amountPaise = 400_00L,
            mode = PaymentMode.CASH.name, paymentStatus = "", paidAmountPaise = 0L
        )

        val summaries = AccountingEngine.computeExpenseSummaries(
            listOf(unpaidExp, partialExp, legacyExp), partialPays
        ).associateBy { it.expense.id }

        assertEquals(ExpensePaymentStatus.UNPAID, summaries["e_unpaid"]!!.resolvedStatus)
        assertEquals(1_000_00L, summaries["e_unpaid"]!!.outstandingAmountPaise)
        assertEquals(ExpensePaymentStatus.PARTIALLY_PAID, summaries["e_partial"]!!.resolvedStatus)
        assertEquals(1_800_00L, summaries["e_partial"]!!.paidAmountPaise)
        assertEquals(1_200_00L, summaries["e_partial"]!!.outstandingAmountPaise)
        assertEquals(ExpensePaymentStatus.LEGACY_REVIEW, summaries["e_legacy"]!!.resolvedStatus)

        val cb = AccountingEngine.computeCashBankEstimate(
            business = biz,
            payments = emptyList(),
            expenses = listOf(unpaidExp, partialExp, legacyExp),
            cashFlows = emptyList(),
            expensePayments = partialPays
        )
        // Cash: 5,000 - 1,000 = 4,000
        assertEquals(4_000_00L, cb.cashBalancePaise)
        // Bank: 8,000 - 500 = 7,500 (OTHER ₹300 NOT merged into Bank!)
        assertEquals(7_500_00L, cb.bankBalancePaise)
        assertEquals(300_00L, cb.otherAccountPaymentsPaise)
        // Unpaid = 1,000 + 1,200 = 2,200
        assertEquals(2_200_00L, cb.unpaidExpensesPaise)
        // Legacy review surfaced separately
        assertEquals(1, cb.legacyUnreviewedCount)
        assertEquals(400_00L, cb.legacyUnreviewedExpensesPaise)
    }

    // TEST 11 — Transfers, Owner Capital, Withdrawals (Zero P&L) + Opening Balance Cutoff Date
    @Test
    fun test11_transfersCapitalWithdrawalsAndOpeningBalanceCutoff() {
        val cutoff = baseTime
        val biz = sampleBusiness(openingCashPaise = 10_000_00L).copy(
            openingBankPaise = 20_000_00L,
            openingBalancesAsOfMillis = cutoff
        )
        val payments = listOf(
            // Historical receipt BEFORE cutoff -> MUST NOT be double-counted!
            PaymentRecord("p_old", direction = PaymentDirection.RETAILER_RECEIPT.name, dateMillis = cutoff - 86_400_000L, amountPaise = 9_999_00L, mode = PaymentMode.CASH.name),
            // Receipt AFTER cutoff -> included
            PaymentRecord("p_new", direction = PaymentDirection.RETAILER_RECEIPT.name, dateMillis = cutoff + 1_000L, amountPaise = 5_000_00L, mode = PaymentMode.CASH.name)
        )
        val cashFlows = listOf(
            // Deposit ₹4,000 Cash -> Bank
            CashFlowRecord("cf1", dateMillis = cutoff + 2_000L, flowType = CashFlowType.CASH_TO_BANK.name, account = "CASH", amountPaise = 4_000_00L),
            // Withdraw ₹1,000 Bank -> Cash
            CashFlowRecord("cf2", dateMillis = cutoff + 3_000L, flowType = CashFlowType.BANK_TO_CASH.name, account = "BANK", amountPaise = 1_000_00L),
            // Owner introduces ₹15,000 Capital into Bank
            CashFlowRecord("cf3", dateMillis = cutoff + 4_000L, flowType = CashFlowType.CAPITAL_IN.name, account = "BANK", amountPaise = 15_000_00L),
            // Owner personal withdrawal ₹2,000 from Cash
            CashFlowRecord("cf4", dateMillis = cutoff + 5_000L, flowType = CashFlowType.OWNER_WITHDRAWAL.name, account = "CASH", amountPaise = 2_000_00L)
        )

        val cb = AccountingEngine.computeCashBankEstimate(
            business = biz,
            payments = payments,
            expenses = emptyList(),
            cashFlows = cashFlows,
            expensePayments = emptyList()
        )
        // Cash = 10,000 open + 5,000 recd + 1,000 bank->cash - 4,000 cash->bank - 2,000 withdrawal = 10,000
        assertEquals(10_000_00L, cb.cashBalancePaise)
        // Bank = 20,000 open + 15,000 capital + 4,000 cash->bank - 1,000 bank->cash = 38,000
        assertEquals(38_000_00L, cb.bankBalancePaise)

        // Verify ZERO effect on Profit & Loss!
        val report = AccountingEngine.generateSeasonReport(
            biz, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            emptyList(), payments, emptyList(), emptyList(), emptyList(), cashFlows,
            cutoff - 100_000L, cutoff + 100_000L
        )
        assertEquals(0L, report.totalNetSalesPaise)
        assertEquals(0L, report.totalRelevantExpensesPaise)
        assertEquals(0L, report.netProfitBeforeTaxPaise)
    }

    // TEST 12 — Incoming Transport Paid Separately (Landed Cost ₹51,000, Supplier Payable ₹50,000, Cash -₹1,000)
    @Test
    fun test12_incomingTransportPaidSeparatelyNoDuplicateAccounting() {
        val biz = sampleBusiness(openingCashPaise = 20_000_00L)
        val supplier = PartyRecord(id = "sup_1", name = "Mandi Trader")

        // Raw purchase ₹50,000 (500 kg @ ₹100/kg) + Incoming transport ₹1,000 paid separately
        val calc = AccountingEngine.calculatePurchase(
            grossGrams = 500_000L,
            deductionGrams = 0L,
            rateInputPaise = 100_00L,
            rateBasis = RateBasis.PER_KG,
            additionalCostPaise = 1_000_00L,
            discountPaise = 0L,
            paidNowPaise = 0L,
            additionalCostPaidSeparately = true
        )
        assertEquals(50_000_00L, calc.finalAmountPaise)   // Supplier payable is ₹50,000 ONLY
        assertEquals(51_000_00L, calc.landedCostPaise)    // Raw inventory valuation is ₹51,000
        assertEquals(102_00L, calc.landedCostPerKgPaise)  // ₹102/kg landed

        val purchase = PurchaseRecord(
            id = "pur_t", supplierId = supplier.id, supplierName = supplier.name, dateMillis = baseTime,
            grossGrams = 500_000L, acceptedGrams = 500_000L, ratePerKgPaise = 100_00L,
            basicAmountPaise = 50_000_00L, additionalCostPaise = 1_000_00L,
            additionalCostPaidSeparately = true, finalAmountPaise = 50_000_00L, landedCostPaise = 51_000_00L
        )
        val transportExp = ExpenseRecord(
            id = "exp_tr", dateMillis = baseTime, category = "Incoming Raw Transport",
            costBucket = ExpenseBucket.DIRECT_PURCHASE.name, amountPaise = 1_000_00L,
            mode = PaymentMode.CASH.name, includedInBatchCost = true,
            paymentStatus = ExpensePaymentStatus.PAID.name, paidAmountPaise = 1_000_00L
        )
        val transportPay = ExpensePaymentRecord(
            id = "ep_tr", expenseId = "exp_tr", dateMillis = baseTime,
            amountPaise = 1_000_00L, mode = PaymentMode.CASH.name, account = PaymentAccount.CASH.name
        )

        val rawStock = AccountingEngine.computeRawStockSummary(biz, listOf(purchase), emptyList(), emptyList(), emptyList())
        assertEquals(51_000_00L, rawStock.valuationPaise)

        val supSum = AccountingEngine.computeSupplierSummary(supplier, listOf(purchase), emptyList(), emptyList())
        assertEquals(50_000_00L, supSum.currentPayablePaise)

        val cb = AccountingEngine.computeCashBankEstimate(
            business = biz,
            payments = emptyList(),
            expenses = listOf(transportExp),
            cashFlows = emptyList(),
            expensePayments = listOf(transportPay)
        )
        assertEquals(19_000_00L, cb.cashBalancePaise)
    }

    // TEST 13 — Dual Revenue Streams: Direct Raw Mungfali Sale + Raw Sale Return + Packed Sale
    @Test
    fun test13_dualRevenueStreamsRawAndPackedProfitability() {
        val biz = sampleBusiness()
        val prod = sampleProduct500g()
        val buyer = PartyRecord(id = "ret_1", name = "Wholesale Buyer")

        // Buy 500 kg @ ₹100/kg = ₹50,000
        val purchase = PurchaseRecord(
            id = "pur_1", supplierId = "sup_1", dateMillis = baseTime,
            acceptedGrams = 500_000L, ratePerKgPaise = 100_00L,
            basicAmountPaise = 50_000_00L, finalAmountPaise = 50_000_00L, landedCostPaise = 50_000_00L
        )

        // Stream 1: Sell 100 kg raw directly @ ₹125/kg = ₹12,500; FIFO raw COGS = 100 * ₹100 = ₹10,000
        val rawCogs = AccountingEngine.estimateRawSaleCogs(
            biz, listOf(purchase), emptyList(), emptyList(), emptyList(), emptyList(), 100_000L
        )
        assertEquals(10_000_00L, rawCogs)

        val rawSaleCalc = AccountingEngine.calculateRawSale(
            rawQuantityGrams = 100_000L, rateInputPaise = 12_500_00L, rateBasis = RateBasis.PER_QUINTAL,
            discountPaise = 0L, deliveryChargePaise = 0L, gstEnabled = false, gstBasisPoints = 0L, receivedNowPaise = 12_500_00L
        )
        assertEquals(125_00L, rawSaleCalc.rawRatePerKgPaise)
        assertEquals(12_500_00L, rawSaleCalc.grandTotalPaise)

        val rawSale = SaleRecord(
            id = "sal_raw_1", invoiceNumber = "INV-R1", saleType = SaleType.RAW.name,
            retailerId = buyer.id, retailerName = buyer.name, dateMillis = baseTime + 1_000L,
            rawQuantityGrams = 100_000L, rawRateBasis = RateBasis.PER_QUINTAL.name,
            rawRateInputPaise = 12_500_00L, rawRatePerKgPaise = 125_00L,
            totalPackets = 0L, totalWeightGrams = 100_000L,
            grossAmountPaise = 12_500_00L, netSaleAmountPaise = 12_500_00L,
            grandTotalPaise = 12_500_00L, receivedNowPaise = 12_500_00L, cogsPaise = rawCogs
        )

        // Raw Sale Return of 10 kg worth ₹1,250 -> restores 10 kg raw stock!
        val rawReturn = ReturnRecord(
            id = "rtn_raw_1", returnType = ReturnType.RAW_SALE_RETURN.name,
            partyId = buyer.id, partyName = buyer.name, dateMillis = baseTime + 1_500L,
            quantityGrams = 10_000L, packets = 0L, amountPaise = 1_250_00L, reason = "Damaged bag"
        )

        // Stream 2: Pack 100 kg -> 200 packets of 500g (total batch cost ₹11,000 = ₹55/pkt), sell 100 pkts @ ₹75 = ₹7,500 (COGS ₹5,500)
        val batch = PackingBatchRecord(
            id = "pck_1", dateMillis = baseTime + 2_000L, rawConsumedGrams = 100_000L,
            productId = prod.id, productName = prod.name, packetWeightGrams = 500L,
            packetsProduced = 200L, finishedNetGrams = 100_000L,
            rawMaterialCostPaise = 10_000_00L, packagingCostPaise = 400_00L, labourCostPaise = 600_00L,
            totalBatchCostPaise = 11_000_00L, costPerPacketPaise = 55_00L
        )
        val packedSale = SaleRecord(
            id = "sal_pck_1", invoiceNumber = "INV-P1", saleType = SaleType.PACKED.name,
            retailerId = buyer.id, retailerName = buyer.name, dateMillis = baseTime + 3_000L,
            items = listOf(SaleLineItem(prod.id, prod.name, 500L, 100L, 75_00L, 7_500_00L, 5_500_00L)),
            totalPackets = 100L, totalWeightGrams = 50_000L,
            grossAmountPaise = 7_500_00L, netSaleAmountPaise = 7_500_00L,
            grandTotalPaise = 7_500_00L, receivedNowPaise = 7_500_00L, cogsPaise = 5_500_00L
        )

        val report = AccountingEngine.generateSeasonReport(
            biz, emptyList(), listOf(buyer), listOf(prod), listOf(purchase), listOf(batch),
            listOf(rawSale, packedSale), emptyList(), emptyList(), listOf(rawReturn), emptyList(), emptyList(),
            baseTime - 10_000L, baseTime + 10_000L
        )

        // Raw Stock = 500 bought - 100 raw sold + 10 raw returned - 100 packed = 310 kg
        assertEquals(310_000L, report.closingRawStock.availableGrams)
        // Finished Stock = 200 packed - 100 packed sold = 100 pkts (raw sale did NOT touch finished stock!)
        assertEquals(100L, report.totalClosingFinishedPackets)

        // Raw Trading Stream: Net Sales = 12,500 - 1,250 = 11,250; COGS = 10,000; GP = 1,250
        assertEquals(11_250_00L, report.rawTradingStream.netSalesPaise)
        assertEquals(10_000_00L, report.rawTradingStream.cogsPaise)
        assertEquals(1_250_00L, report.rawTradingStream.grossProfitPaise)

        // Packed Products Stream: Net Sales = 7,500; COGS = 5,500; GP = 2,000
        assertEquals(7_500_00L, report.packedProductStream.netSalesPaise)
        assertEquals(5_500_00L, report.packedProductStream.cogsPaise)
        assertEquals(2_000_00L, report.packedProductStream.grossProfitPaise)

        // Combined Gross Profit = 1,250 + 2,000 = 3,250
        assertEquals(3_250_00L, report.grossProfitPaise)
    }

    // TEST 14 — Smart Multi-Variant Packing Batch + Recoverable Raw Returned + Spillage + Pro-Rata Costing
    @Test
    fun test14_smartMultiVariantPackingAndRecoverableRaw() {
        val biz = sampleBusiness()
        val prod500 = sampleProduct500g()
        val prod1kg = ProductRecord(
            id = "prod_1kg", businessId = "biz_1", name = "Mungfali 1kg",
            packetWeightGrams = 1_000L, packagingCostPerPacketPaise = 300L, defaultSellingRatePaise = 140_00L
        )
        // Buy 500 kg @ ₹100/kg
        val purchase = PurchaseRecord(
            id = "pur_1", supplierId = "sup_1", dateMillis = baseTime,
            acceptedGrams = 500_000L, ratePerKgPaise = 100_00L,
            basicAmountPaise = 50_000_00L, finalAmountPaise = 50_000_00L, landedCostPaise = 50_000_00L
        )

        // Issue 120 kg gross; return 15 kg unused clean raw to godown -> net raw consumed = 105 kg (raw cost ₹10,500)
        // Produce 100 pkts x 500g (50 kg) + 50 pkts x 1kg (50 kg) = 100 kg finished good output
        // Spillage loss = 5 kg -> variance = 0 kg!
        // Packaging: 100*₹2 (₹200) + 50*₹3 (₹150) = ₹350; Labour = ₹1,000 -> Total batch cost = ₹11,850
        val calc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = listOf(purchase),
            packingBatches = emptyList(),
            sales = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            variantInputs = listOf(
                com.example.domain.PackingVariantInput(prod500, packetsProduced = 100L, defectivePackets = 2L),
                com.example.domain.PackingVariantInput(prod1kg, packetsProduced = 50L, defectivePackets = 1L)
            ),
            grossIssuedRawGrams = 120_000L,
            recoverableUnusedRawGrams = 15_000L,
            spillageLossGrams = 5_000L,
            otherLossGrams = 0L,
            labourCostPaise = 1_000_00L,
            otherPackingCostPaise = 0L
        )

        assertEquals(105_000L, calc.rawConsumedGrams)
        assertEquals(100_000L, calc.finishedNetGrams)
        assertEquals(5_000L, calc.wastageGrams)
        assertEquals(0L, calc.varianceGrams)
        assertEquals(0L, calc.defectivePacketsTotal)
        assertEquals(10_500_00L, calc.rawMaterialCostPaise)
        // Defective packets are excluded from new packing calculations: 100*₹2 (₹200) + 50*₹3 (₹150) = ₹350
        assertEquals(350_00L, calc.packagingCostPaise)
        assertEquals(11_850_00L, calc.totalBatchCostPaise)
        assertEquals(2, calc.variants.size)
        // Total allocated across variants MUST equal totalBatchCostPaise with zero rounding drift!
        assertEquals(calc.totalBatchCostPaise, calc.variants.sumOf { it.allocatedTotalCostPaise })

        val batch = PackingBatchRecord(
            id = "pck_multi_1", dateMillis = baseTime + 1_000L,
            rawConsumedGrams = calc.rawConsumedGrams,
            productId = "MULTI", productName = "Mungfali 500g + 1 more",
            packetsProduced = 150L, finishedNetGrams = calc.finishedNetGrams,
            wastageGrams = calc.wastageGrams,
            rawMaterialCostPaise = calc.rawMaterialCostPaise,
            packagingCostPaise = calc.packagingCostPaise,
            labourCostPaise = calc.labourCostPaise,
            totalBatchCostPaise = calc.totalBatchCostPaise,
            costPerPacketPaise = calc.costPerPacketPaise,
            variants = calc.variants,
            recoverableUnusedRawGrams = calc.recoverableUnusedRawGrams,
            spillageLossGrams = calc.spillageLossGrams,
            defectivePacketsTotal = calc.defectivePacketsTotal
        )

        // Raw stock: 500 - 105 net consumed = 395 kg (15 kg recoverable was never lost)
        val rawAfter = AccountingEngine.computeRawStockSummary(biz, listOf(purchase), listOf(batch), emptyList(), emptyList())
        assertEquals(395_000L, rawAfter.availableGrams)

        // Finished stock: BOTH 500g (100 pkts) and 1kg (50 pkts) updated accurately
        val finMap = AccountingEngine.computeFinishedStockList(
            listOf(prod500, prod1kg), listOf(batch), emptyList(), emptyList(), emptyList()
        ).associateBy { it.product.id }
        assertEquals(100L, finMap[prod500.id]!!.availablePackets)
        assertEquals(50L, finMap[prod1kg.id]!!.availablePackets)
        assertEquals(11_850_00L, finMap[prod500.id]!!.valuationPaise + finMap[prod1kg.id]!!.valuationPaise)
    }
}

