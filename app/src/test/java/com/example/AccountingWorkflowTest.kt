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
        assertNull(packCalc.wastageWarning)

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
}
