package com.example

import com.example.domain.*
import com.example.model.*
import org.junit.Assert.*
import org.junit.Test

class TransactionCorrectionSuiteTest {

    private val baseTime = 1760000000000L
    private val biz = Business(
        id = "biz_1",
        name = "Test Mungfali",
        ownerUid = "uid_1",
        memberUids = listOf("uid_1"),
        adminUids = listOf("uid_1"),
        costingMethod = CostingMethod.FIFO.name,
        openingCashPaise = 100_000_00L,
        openingBankPaise = 50_000_00L
    )
    private val supplier = PartyRecord(id = "sup_1", businessId = "biz_1", name = "Kisan Mandi")
    private val retailer = PartyRecord(id = "ret_1", businessId = "biz_1", name = "Gupta Kirana")
    private val prod500g = ProductRecord(
        id = "prod_500", businessId = "biz_1", name = "Mungfali 500g",
        packetWeightGrams = 500L, packagingCostPerPacketPaise = 200L, defaultSellingRatePaise = 70_00L
    )
    private val prod1kg = ProductRecord(
        id = "prod_1kg", businessId = "biz_1", name = "Mungfali 1kg",
        packetWeightGrams = 1000L, packagingCostPerPacketPaise = 350L, defaultSellingRatePaise = 135_00L
    )

    @Test
    fun `purchase edit updates movement and toggles immediate payment upsert vs reverse`() {
        val orig = PurchaseRecord(
            id = "pur_1", businessId = "biz_1", supplierId = supplier.id, supplierName = supplier.name,
            dateMillis = baseTime, grossGrams = 100_000L, acceptedGrams = 100_000L,
            ratePerKgPaise = 80_00L, finalAmountPaise = 8_000_00L, landedCostPaise = 8_000_00L,
            paidNowPaise = 2_000_00L, correctionVersion = 0L
        )
        // Edit 1: remove immediate payment (paidNowPaise -> 0) and change rate to ₹90/kg
        val calc1 = AccountingEngine.calculatePurchase(100_000L, 0L, 90_00L, RateBasis.PER_KG, 0L, 0L, 0L)
        val plan1 = TransactionCorrectionAdapters.buildPurchaseCorrection(
            orig, supplier, baseTime, "BILL-1", WeightUnit.KG, RateBasis.PER_KG, 90_00L,
            2L, calc1, 0L, PaymentMode.CASH, "edited", "Rate corrected to 90", "cor_1"
        )
        CorrectionPlanner.validate(plan1)
        assertEquals(0L, plan1.expectedVersion)
        assertEquals(1L, plan1.nextVersion)
        val mov1 = plan1.linkedEffects.first { it.documentId == "mov_pur_pur_1" }
        assertEquals(CorrectionEffectOperation.UPSERT, mov1.operation)
        assertEquals(9_000_00L, mov1.replacement["costPaise"])
        val pay1 = plan1.linkedEffects.first { it.documentId == "pay_pur_pur_1" }
        assertEquals(CorrectionEffectOperation.REVERSE, pay1.operation)

        // Edit 2 (repeated edit on v1): restore immediate payment of ₹4,000 via UPI
        val calc2 = AccountingEngine.calculatePurchase(100_000L, 0L, 90_00L, RateBasis.PER_KG, 0L, 0L, 4_000_00L)
        val plan2 = TransactionCorrectionAdapters.buildPurchaseCorrection(
            orig.copy(correctionVersion = 1L), supplier, baseTime, "BILL-1", WeightUnit.KG, RateBasis.PER_KG, 90_00L,
            2L, calc2, 4_000_00L, PaymentMode.UPI, "edited again", "Paid 4000 via UPI", "cor_2"
        )
        CorrectionPlanner.validate(plan2)
        assertEquals(1L, plan2.expectedVersion)
        assertNotEquals(plan1.requestHash, plan2.requestHash)
        val pay2 = plan2.linkedEffects.first { it.documentId == "pay_pur_pur_1" }
        assertEquals(CorrectionEffectOperation.UPSERT, pay2.operation)
        assertEquals("BANK", pay2.replacement["account"])
        assertEquals(4_000_00L, pay2.replacement["amountPaise"])
    }

    @Test
    fun `packed sale edit reverses removed line movements and updates retained movements`() {
        val orig = SaleRecord(
            id = "sal_1", saleType = SaleType.PACKED.name, invoiceNumber = "INV-1",
            retailerId = retailer.id, retailerName = retailer.name, dateMillis = baseTime,
            items = listOf(
                SaleLineItem(prod500g.id, prod500g.name, 500L, 10L, 70_00L, 700_00L, 500_00L),
                SaleLineItem(prod1kg.id, prod1kg.name, 1000L, 5L, 135_00L, 675_00L, 450_00L)
            ),
            totalPackets = 15L, totalWeightGrams = 10_000L, grandTotalPaise = 1_375_00L,
            receivedNowPaise = 500_00L, correctionVersion = 0L
        )
        val existingMovs = listOf(
            InventoryMovementRecord(id = "mov_sal_sal_1_0", linkedRecordId = "sal_1", status = EntryStatus.POSTED.name),
            InventoryMovementRecord(id = "mov_sal_sal_1_1", linkedRecordId = "sal_1", status = EntryStatus.POSTED.name)
        )
        val newItems = listOf(SaleLineItem(prod500g.id, prod500g.name, 500L, 20L, 70_00L, 1_400_00L, 1_000_00L))
        val calc = AccountingEngine.calculateSale(newItems, 0L, 0L, false, 0L, 0L)
        val plan = TransactionCorrectionAdapters.buildPackedSaleCorrection(
            orig, retailer, baseTime, newItems, calc, PaymentMode.CASH, false, "updated", existingMovs, "Removed 1kg line", "cor_s1"
        )
        CorrectionPlanner.validate(plan)
        assertEquals(CorrectionEffectOperation.UPSERT, plan.linkedEffects.first { it.documentId == "mov_sal_sal_1_0" }.operation)
        assertEquals(CorrectionEffectOperation.REVERSE, plan.linkedEffects.first { it.documentId == "mov_sal_sal_1_1" }.operation)
        assertEquals(CorrectionEffectOperation.REVERSE, plan.linkedEffects.first { it.documentId == "pay_sal_sal_1" }.operation)
    }

    @Test
    fun `raw sale edit updates raw movement and receipt`() {
        val orig = SaleRecord(
            id = "rsal_1", saleType = SaleType.RAW.name, invoiceNumber = "INV-R1",
            retailerId = retailer.id, retailerName = retailer.name, dateMillis = baseTime,
            rawQuantityGrams = 50_000L, rawRatePerKgPaise = 100_00L, grandTotalPaise = 5_000_00L
        )
        val calc = AccountingEngine.calculateRawSale(60_000L, 105_00L, RateBasis.PER_KG, 0L, 0L, false, 0L, 2_000_00L)
        val plan = TransactionCorrectionAdapters.buildRawSaleCorrection(
            orig, retailer, baseTime, RateBasis.PER_KG, 105_00L, calc, 4_800_00L, PaymentMode.UPI, false, "raw edit", "Qty 60kg", "cor_rs1"
        )
        CorrectionPlanner.validate(plan)
        val mov = plan.linkedEffects.first { it.documentId == "mov_rsal_rsal_1" }
        assertEquals(-60_000L, mov.replacement["quantityGramsDelta"])
        assertEquals(-4_800_00L, mov.replacement["costPaise"])
        val pay = plan.linkedEffects.first { it.documentId == "pay_sal_rsal_1" }
        assertEquals(CorrectionEffectOperation.UPSERT, pay.operation)
        assertEquals(2_000_00L, pay.replacement["amountPaise"])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `expense edit rejects amount lower than existing multiple payments`() {
        val orig = ExpenseRecord(id = "exp_1", amountPaise = 1_000_00L, paidAmountPaise = 800_00L, paymentStatus = ExpensePaymentStatus.PARTIALLY_PAID.name)
        val payments = listOf(
            ExpensePaymentRecord(id = "epay_init_exp_1", expenseId = "exp_1", amountPaise = 500_00L, status = EntryStatus.POSTED.name),
            ExpensePaymentRecord(id = "epay_2", expenseId = "exp_1", amountPaise = 300_00L, status = EntryStatus.POSTED.name)
        )
        TransactionCorrectionAdapters.buildExpenseCorrection(
            orig, baseTime, "Electricity", ExpenseBucket.OPERATING, 700_00L, PaymentMode.CASH,
            "bill", "", "", false, payments, null, baseTime, "", "Try lower than paid", "cor_e1"
        )
    }

    @Test
    fun `expense payment edit recalculates parent expense paidAmount and status`() {
        val parent = ExpenseRecord(id = "exp_1", category = "Transport", amountPaise = 1_000_00L, paidAmountPaise = 500_00L, paymentStatus = ExpensePaymentStatus.PARTIALLY_PAID.name)
        val epay1 = ExpensePaymentRecord(id = "epay_1", expenseId = "exp_1", amountPaise = 500_00L, status = EntryStatus.POSTED.name)
        val plan = TransactionCorrectionAdapters.buildExpensePaymentCorrection(
            epay1, parent, listOf(epay1), 1_000_00L, baseTime, PaymentMode.BANK_TRANSFER, "UTR1", "Full paid", "Paid balance", "cor_ep1"
        )
        CorrectionPlanner.validate(plan)
        val parentEff = plan.linkedEffects.single()
        assertEquals(CorrectionEffectOperation.UPDATE_EXISTING, parentEff.operation)
        assertEquals(ExpensePaymentStatus.PAID.name, parentEff.replacement["paymentStatus"])
        assertEquals(1_000_00L, parentEff.replacement["paidAmountPaise"])
    }

    @Test
    fun `payment, return, stock adjustment, and cash flow adapters build valid plans`() {
        val pay = PaymentRecord(id = "pay_1", direction = PaymentDirection.SUPPLIER_PAYMENT.name, partyId = supplier.id, partyName = supplier.name, amountPaise = 1_000_00L)
        val payPlan = TransactionCorrectionAdapters.buildPaymentCorrection(pay, supplier, baseTime, 1_500_00L, PaymentMode.CASH, "R1", "", 0L, "n", "Amt fix", "cor_p1")
        CorrectionPlanner.validate(payPlan)

        val ret = ReturnRecord(id = "rtn_1", returnType = ReturnType.SALE_RETURN.name, partyId = retailer.id, partyName = retailer.name, amountPaise = 700_00L)
        val retPlan = TransactionCorrectionAdapters.buildReturnCorrection(ret, retailer, "", prod500g, baseTime, 5_000L, 10L, 700_00L, "Damaged", "Corrected packets", "cor_r1")
        CorrectionPlanner.validate(retPlan)
        assertEquals(10L, retPlan.linkedEffects.single().replacement["packetsDelta"])

        val adj = InventoryMovementRecord(id = "adj_1", movementType = MovementType.STOCK_ADJUSTMENT.name, stockType = StockType.RAW.name, quantityGramsDelta = 1_000L)
        val adjPlan = TransactionCorrectionAdapters.buildStockAdjustmentCorrection(adj, StockType.RAW, null, baseTime, -2_000L, 0L, -180_00L, "Moisture", "Corrected sign", "cor_a1")
        CorrectionPlanner.validate(adjPlan)

        val cf = CashFlowRecord(id = "cf_1", flowType = CashFlowType.CASH_TO_BANK.name, account = "CASH", amountPaise = 5_000_00L)
        val cfPlan = TransactionCorrectionAdapters.buildCashFlowCorrection(cf, CashFlowType.CASH_TO_BANK, "CASH", baseTime, 8_000_00L, "Deposit", "Updated deposit", "cor_c1")
        CorrectionPlanner.validate(cfPlan)
    }

    @Test
    fun `new packing supports per-variant packaging and labour rates, manual raw, and no defectives`() {
        val purchase = PurchaseRecord(
            id = "pur_1", supplierId = supplier.id, dateMillis = baseTime,
            acceptedGrams = 500_000L, ratePerKgPaise = 100_00L, finalAmountPaise = 50_000_00L,
            landedCostPaise = 50_000_00L, status = EntryStatus.POSTED.name
        )
        // Variant 1: 100 pkts of 500g (50kg expected), pkg ₹2/pkt, labour ₹3/pkt -> ₹500
        // Variant 2: 50 pkts of 1kg (50kg expected), pkg ₹4/pkt, labour ₹5/pkt -> ₹450
        // Manual raw consumed: 105 kg @ ₹100/kg = ₹10,500
        val calc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = listOf(purchase),
            packingBatches = emptyList(),
            sales = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            grossIssuedRawGrams = 105_000L,
            recoverableUnusedRawGrams = 0L,
            spillageLossGrams = 0L,
            otherLossGrams = 0L,
            variantInputs = listOf(
                PackingVariantInput(prod500g, packetsProduced = 100L, defectivePackets = 99L, packagingCostPerPacketPaise = 200L, labourCostPerPacketPaise = 300L),
                PackingVariantInput(prod1kg, packetsProduced = 50L, defectivePackets = 0L, packagingCostPerPacketPaise = 400L, labourCostPerPacketPaise = 500L)
            ),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L
        )
        assertEquals(0L, calc.defectivePacketsTotal)
        assertEquals(100_000L, calc.expectedRawGrams)
        assertEquals(105_000L, calc.rawConsumedGrams)
        assertEquals(10_500_00L, calc.rawMaterialCostPaise)
        assertEquals(400_00L, calc.packagingCostPaise) // 100*2 + 50*4
        assertEquals(550_00L, calc.labourCostPaise)    // 100*3 + 50*5
        assertEquals(11_450_00L, calc.totalBatchCostPaise)

        val v1 = calc.variants[0]
        val v2 = calc.variants[1]
        assertEquals(0L, v1.defectivePackets)
        // Raw cost split 50/50 (5250 each). v1 = 5250 + 200 + 300 = 5750 -> 57.50/pkt
        assertEquals(5_750_00L, v1.allocatedTotalCostPaise)
        assertEquals(5_750L, v1.costPerPacketPaise)
        // v2 = 5250 + 200 + 250 = 5700 -> 114.00/pkt
        assertEquals(5_700_00L, v2.allocatedTotalCostPaise)
        assertEquals(11_400L, v2.costPerPacketPaise)

        val origBatch = PackingBatchRecord(id = "pck_1", batchCode = "PCK-1", correctionVersion = 0L)
        val packPlan = TransactionCorrectionAdapters.buildPackingCorrection(
            origBatch, baseTime, "", calc, "Roasting loss", "Updated batch", emptyList(), "Edited variant counts", "cor_pk1"
        )
        CorrectionPlanner.validate(packPlan)
        assertEquals(-105_000L, packPlan.linkedEffects.first { it.documentId == "mov_raw_pck_1" }.replacement["quantityGramsDelta"])
        assertEquals(100L, packPlan.linkedEffects.first { it.documentId == "mov_fin_pck_1_0" }.replacement["packetsDelta"])
        assertEquals(50L, packPlan.linkedEffects.first { it.documentId == "mov_fin_pck_1_1" }.replacement["packetsDelta"])
        assertEquals(CorrectionEffectOperation.REVERSE, packPlan.linkedEffects.first { it.documentId == "mov_def_pck_1" }.operation)
    }

    @Test
    fun `transfers, capital, withdrawals, delete and restore keep P&L and cash bank exact`() {
        val transfer = CashFlowRecord(
            id = "cf_t1", flowType = CashFlowType.CASH_TO_BANK.name, account = "CASH",
            dateMillis = baseTime, amountPaise = 20_000_00L, status = EntryStatus.POSTED.name
        )
        val cap = CashFlowRecord(
            id = "cf_c1", flowType = CashFlowType.CAPITAL_IN.name, account = "BANK",
            dateMillis = baseTime, amountPaise = 10_000_00L, status = EntryStatus.POSTED.name
        )
        val est1 = AccountingEngine.computeCashBankEstimate(biz, emptyList(), emptyList(), listOf(transfer, cap))
        assertEquals(80_000_00L, est1.cashBalancePaise) // 100k - 20k
        assertEquals(80_000_00L, est1.bankBalancePaise) // 50k + 20k + 10k

        // Logical delete of transfer
        val estReversed = AccountingEngine.computeCashBankEstimate(
            biz, emptyList(), emptyList(),
            listOf(transfer.copy(status = EntryStatus.REVERSED.name), cap)
        )
        assertEquals(100_000_00L, estReversed.cashBalancePaise)
        assertEquals(60_000_00L, estReversed.bankBalancePaise)

        // Restore transfer
        val estRestored = AccountingEngine.computeCashBankEstimate(
            biz, emptyList(), emptyList(),
            listOf(transfer.copy(status = EntryStatus.POSTED.name, correctionVersion = 1L), cap)
        )
        assertEquals(80_000_00L, estRestored.cashBalancePaise)
        assertEquals(80_000_00L, estRestored.bankBalancePaise)

        // P&L unaffected by transfers or capital
        val pnl = AccountingEngine.generateSeasonReport(
            biz, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), emptyList(), emptyList(), listOf(transfer, cap), 0L, Long.MAX_VALUE
        )
        assertEquals(0L, pnl.totalNetSalesPaise)
        assertEquals(0L, pnl.totalRelevantExpensesPaise)
        assertEquals(0L, pnl.netProfitBeforeTaxPaise)
    }

    @Test
    fun `fifo costing handles purchase packing raw sale and finished sale across multiple lots`() {
        // Legacy WEIGHTED_AVG string falls back cleanly to FIFO
        assertEquals(CostingMethod.FIFO, CostingMethod.fromRaw("WEIGHTED_AVG"))

        // Lot 1: 100 kg @ ₹80/kg; Lot 2: 100 kg @ ₹100/kg
        val p1 = PurchaseRecord(
            id = "pur_1", supplierId = supplier.id, dateMillis = baseTime,
            acceptedGrams = 100_000L, ratePerKgPaise = 80_00L, finalAmountPaise = 8_000_00L,
            landedCostPaise = 8_000_00L, status = EntryStatus.POSTED.name
        )
        val p2 = PurchaseRecord(
            id = "pur_2", supplierId = supplier.id, dateMillis = baseTime + 1_000L,
            acceptedGrams = 100_000L, ratePerKgPaise = 100_00L, finalAmountPaise = 10_000_00L,
            landedCostPaise = 10_000_00L, status = EntryStatus.POSTED.name
        )

        // Packing consumes 60 kg from Lot 1 @ ₹80/kg = ₹4,800 -> produces 120 pkts of 500g (no extra pkg/labour)
        val packCalc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = listOf(p1, p2),
            packingBatches = emptyList(),
            sales = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            grossIssuedRawGrams = 60_000L,
            recoverableUnusedRawGrams = 0L,
            spillageLossGrams = 0L,
            otherLossGrams = 0L,
            variantInputs = listOf(PackingVariantInput(prod500g, packetsProduced = 120L, packagingCostPerPacketPaise = 0L, labourCostPerPacketPaise = 0L)),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L
        )
        assertEquals(4_800_00L, packCalc.rawMaterialCostPaise)
        assertEquals(40_00L, packCalc.costPerPacketPaise) // ₹40/pkt

        val batch = PackingBatchRecord(
            id = "pck_1", dateMillis = baseTime + 2_000L,
            rawConsumedGrams = 60_000L, productId = prod500g.id, productName = prod500g.name,
            packetWeightGrams = 500L, packetsProduced = 120L, finishedNetGrams = 60_000L,
            rawMaterialCostPaise = packCalc.rawMaterialCostPaise, totalBatchCostPaise = packCalc.totalBatchCostPaise,
            costPerPacketPaise = packCalc.costPerPacketPaise, variants = packCalc.variants, status = EntryStatus.POSTED.name
        )

        // Raw sale of 50 kg: consumes remaining 40 kg of Lot 1 (@ ₹80 = ₹3,200) + 10 kg of Lot 2 (@ ₹100 = ₹1,000) = ₹4,200
        val rawCogs = AccountingEngine.estimateRawSaleCogs(
            biz, listOf(p1, p2), listOf(batch), emptyList(), emptyList(), emptyList(), 50_000L
        )
        assertEquals(4_200_00L, rawCogs)

        // Finished sale of 50 pkts: consumes from batch @ ₹40/pkt = ₹2,000
        val packedItems = AccountingEngine.estimateSaleCogs(
            biz, listOf(prod500g), listOf(batch), emptyList(), emptyList(), emptyList(),
            listOf(SaleLineItem(prod500g.id, prod500g.name, 500L, 50L, 70_00L, 3_500_00L))
        )
        assertEquals(2_000_00L, packedItems.single().lineCogsPaise)
    }

    @Test
    fun `editing old purchase preserves historical packing and sale costs while future transactions use updated FIFO cost`() {
        val oldPurchase = PurchaseRecord(
            id = "pur_old", supplierId = supplier.id, supplierName = supplier.name,
            dateMillis = baseTime, grossGrams = 100_000L, acceptedGrams = 100_000L,
            rateBasis = RateBasis.PER_KG.name, rateInputPaise = 80_00L, ratePerKgPaise = 80_00L,
            basicAmountPaise = 8_000_00L, finalAmountPaise = 8_000_00L, landedCostPaise = 8_000_00L,
            status = EntryStatus.POSTED.name, correctionVersion = 0L
        )
        // Historical packing batch recorded at original ₹80/kg -> raw cost ₹4,000 for 50 kg (100 pkts @ ₹40/pkt)
        val historicalBatch = PackingBatchRecord(
            id = "pck_hist", dateMillis = baseTime + 1_000L,
            rawConsumedGrams = 50_000L, productId = prod500g.id, productName = prod500g.name,
            packetWeightGrams = 500L, packetsProduced = 100L, finishedNetGrams = 50_000L,
            rawMaterialCostPaise = 4_000_00L, totalBatchCostPaise = 4_000_00L, costPerPacketPaise = 40_00L,
            status = EntryStatus.POSTED.name
        )
        // Historical sale recorded at ₹40/pkt COGS for 20 pkts = ₹800
        val historicalSale = SaleRecord(
            id = "sal_hist", saleType = SaleType.PACKED.name, invoiceNumber = "INV-H1",
            retailerId = retailer.id, retailerName = retailer.name, dateMillis = baseTime + 2_000L,
            items = listOf(SaleLineItem(prod500g.id, prod500g.name, 500L, 20L, 70_00L, 1_400_00L, 800_00L)),
            totalPackets = 20L, totalWeightGrams = 10_000L, netSaleAmountPaise = 1_400_00L,
            grandTotalPaise = 1_400_00L, cogsPaise = 800_00L, status = EntryStatus.POSTED.name
        )

        // Edit old purchase: keep original rate (80/kg) when unchanged, or manually update rate to ₹110/kg
        val unchangedCalc = AccountingEngine.calculatePurchase(100_000L, 0L, oldPurchase.rateInputPaise, RateBasis.fromRaw(oldPurchase.rateBasis), 0L, 0L, 0L)
        assertEquals(80_00L, unchangedCalc.ratePerKgPaise)

        val editedCalc = AccountingEngine.calculatePurchase(100_000L, 0L, 110_00L, RateBasis.PER_KG, 0L, 0L, 0L)
        val plan = TransactionCorrectionAdapters.buildPurchaseCorrection(
            oldPurchase, supplier, baseTime, "", WeightUnit.KG, RateBasis.PER_KG, 110_00L,
            0L, editedCalc, 0L, PaymentMode.CASH, "", "Manual rate correction", "cor_hist_1"
        )
        CorrectionPlanner.validate(plan)
        // Only the purchase and its linked effects are touched; historical batch/sale are NOT in linkedEffects
        assertTrue(plan.linkedEffects.none { it.collection == "packingBatches" || it.collection == "sales" })
        assertEquals(4_000_00L, historicalBatch.rawMaterialCostPaise)
        assertEquals(800_00L, historicalSale.cogsPaise)

        val updatedPurchase = oldPurchase.copy(
            rateInputPaise = 110_00L, ratePerKgPaise = 110_00L,
            basicAmountPaise = 11_000_00L, finalAmountPaise = 11_000_00L, landedCostPaise = 11_000_00L,
            correctionVersion = 1L
        )

        // Future raw sale uses the updated FIFO purchase cost (₹110/kg for 10 kg = ₹1,100)
        val futureRawCogs = AccountingEngine.estimateRawSaleCogs(
            biz, listOf(updatedPurchase), listOf(historicalBatch), listOf(historicalSale), emptyList(), emptyList(), 10_000L
        )
        assertEquals(1_100_00L, futureRawCogs)
    }
}
