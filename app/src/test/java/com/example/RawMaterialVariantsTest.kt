package com.example

import com.example.domain.*
import com.example.model.*
import org.junit.Assert.*
import org.junit.Test

class RawMaterialVariantsTest {

    private val baseTime = 1760000000000L
    private val biz = Business(
        id = "biz_1",
        name = "Test Mungfali",
        ownerUid = "owner_1",
        costingMethod = CostingMethod.FIFO.name
    )

    private val boldVariant = RawMaterialVariantRecord(
        id = "raw_bold",
        businessId = "biz_1",
        name = "Bold / G20",
        defaultUnit = WeightUnit.KG.name
    )
    private val javaVariant = RawMaterialVariantRecord(
        id = "raw_java",
        businessId = "biz_1",
        name = "Java / Small",
        defaultUnit = WeightUnit.QUINTAL.name
    )
    private val product500g = ProductRecord(
        id = "prd_500",
        businessId = "biz_1",
        name = "Mungfali 500g",
        packetWeightGrams = 500L,
        defaultRawMaterialCostPerPacketPaise = 4_000L,
        packagingCostPerPacketPaise = 250L,
        defaultLabourCostPerPacketPaise = 150L
    )

    @Test
    fun `purchases and packing of two variants maintain isolated FIFO layers and stock reports`() {
        val purBold1 = PurchaseRecord(
            id = "pur_b1", businessId = "biz_1", rawVariantId = boldVariant.id, rawVariantName = boldVariant.name,
            dateMillis = baseTime, acceptedGrams = 10_000L, landedCostPaise = 120_000L, status = EntryStatus.POSTED.name // ₹120/kg
        )
        val purBold2 = PurchaseRecord(
            id = "pur_b2", businessId = "biz_1", rawVariantId = boldVariant.id, rawVariantName = boldVariant.name,
            dateMillis = baseTime + 10_000L, acceptedGrams = 10_000L, landedCostPaise = 140_000L, status = EntryStatus.POSTED.name // ₹140/kg
        )
        val purJava1 = PurchaseRecord(
            id = "pur_j1", businessId = "biz_1", rawVariantId = javaVariant.id, rawVariantName = javaVariant.name,
            dateMillis = baseTime + 5_000L, acceptedGrams = 10_000L, landedCostPaise = 80_000L, status = EntryStatus.POSTED.name // ₹80/kg
        )
        val purchases = listOf(purBold1, purBold2, purJava1)

        // Pack 5kg of Bold -> FIFO consumes 5kg from purBold1 @ ₹120/kg = ₹600 (60,000 paise)
        val packBoldCalc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = purchases,
            packingBatches = emptyList(),
            sales = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            grossIssuedRawGrams = 5_000L,
            recoverableUnusedRawGrams = 0L,
            spillageLossGrams = 0L,
            otherLossGrams = 0L,
            variantInputs = listOf(
                PackingVariantInput(
                    product = product500g,
                    packetsProduced = 10L,
                    rawMaterialCostPerPacketPaise = product500g.defaultRawMaterialCostPerPacketPaise,
                    packagingCostPerPacketPaise = product500g.packagingCostPerPacketPaise,
                    labourCostPerPacketPaise = product500g.defaultLabourCostPerPacketPaise
                )
            ),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L,
            rawVariantId = boldVariant.id,
            rawVariant = boldVariant
        )
        assertEquals(60_000L, packBoldCalc.rawMaterialCostPaise) // FIFO ₹120/kg, no double counting
        assertEquals(2_500L, packBoldCalc.packagingCostPaise)
        assertEquals(1_500L, packBoldCalc.labourCostPaise)
        assertEquals(64_000L, packBoldCalc.totalBatchCostPaise)

        val savedBoldBatch = PackingBatchRecord(
            id = "pck_b1", businessId = "biz_1", rawVariantId = boldVariant.id, rawVariantName = boldVariant.name,
            dateMillis = baseTime + 20_000L, rawConsumedGrams = 5_000L, productId = product500g.id,
            productName = product500g.name, packetWeightGrams = 500L, packetsProduced = 10L,
            finishedNetGrams = 5_000L, rawMaterialCostPaise = packBoldCalc.rawMaterialCostPaise,
            packagingCostPaise = packBoldCalc.packagingCostPaise, labourCostPaise = packBoldCalc.labourCostPaise,
            totalBatchCostPaise = packBoldCalc.totalBatchCostPaise, costPerPacketPaise = packBoldCalc.costPerPacketPaise,
            variants = packBoldCalc.variants, status = EntryStatus.POSTED.name
        )

        // Pack 4kg of Java -> FIFO consumes 4kg from purJava1 @ ₹80/kg = ₹320 (32,000 paise)
        val packJavaCalc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = purchases,
            packingBatches = listOf(savedBoldBatch),
            sales = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            grossIssuedRawGrams = 4_000L,
            recoverableUnusedRawGrams = 0L,
            spillageLossGrams = 0L,
            otherLossGrams = 0L,
            variantInputs = listOf(
                PackingVariantInput(
                    product = product500g,
                    packetsProduced = 8L,
                    rawMaterialCostPerPacketPaise = product500g.defaultRawMaterialCostPerPacketPaise,
                    packagingCostPerPacketPaise = product500g.packagingCostPerPacketPaise,
                    labourCostPerPacketPaise = product500g.defaultLabourCostPerPacketPaise
                )
            ),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L,
            rawVariantId = javaVariant.id,
            rawVariant = javaVariant
        )
        assertEquals(32_000L, packJavaCalc.rawMaterialCostPaise)

        val savedJavaBatch = PackingBatchRecord(
            id = "pck_j1", businessId = "biz_1", rawVariantId = javaVariant.id, rawVariantName = javaVariant.name,
            dateMillis = baseTime + 25_000L, rawConsumedGrams = 4_000L, productId = product500g.id,
            productName = product500g.name, packetWeightGrams = 500L, packetsProduced = 8L,
            finishedNetGrams = 4_000L, rawMaterialCostPaise = packJavaCalc.rawMaterialCostPaise,
            packagingCostPaise = packJavaCalc.packagingCostPaise, labourCostPaise = packJavaCalc.labourCostPaise,
            totalBatchCostPaise = packJavaCalc.totalBatchCostPaise, costPerPacketPaise = packJavaCalc.costPerPacketPaise,
            variants = packJavaCalc.variants, status = EntryStatus.POSTED.name
        )

        val variantStocks = AccountingEngine.computeRawVariantStockList(
            business = biz,
            rawVariants = listOf(boldVariant, javaVariant),
            purchases = purchases,
            packingBatches = listOf(savedBoldBatch, savedJavaBatch),
            returns = emptyList(),
            movements = emptyList()
        )
        val boldStock = variantStocks.first { it.variant.id == boldVariant.id }.summary
        val javaStock = variantStocks.first { it.variant.id == javaVariant.id }.summary

        // Bold: 20kg bought - 5kg packed = 15kg; valuation = 5kg*120 + 10kg*140 = 200,000 paise
        assertEquals(15_000L, boldStock.availableGrams)
        assertEquals(200_000L, boldStock.valuationPaise)

        // Java: 10kg bought - 4kg packed = 6kg; valuation = 6kg*80 = 48,000 paise
        assertEquals(6_000L, javaStock.availableGrams)
        assertEquals(48_000L, javaStock.valuationPaise)

        // Reversal of Java batch restores ONLY Java stock, Bold stays 15kg
        val reversedJava = savedJavaBatch.copy(status = EntryStatus.REVERSED.name)
        val afterReverse = AccountingEngine.computeRawVariantStockList(
            business = biz,
            rawVariants = listOf(boldVariant, javaVariant),
            purchases = purchases,
            packingBatches = listOf(savedBoldBatch, reversedJava),
            returns = emptyList(),
            movements = emptyList()
        )
        assertEquals(15_000L, afterReverse.first { it.variant.id == boldVariant.id }.summary.availableGrams)
        assertEquals(10_000L, afterReverse.first { it.variant.id == javaVariant.id }.summary.availableGrams)
    }

    @Test
    fun `legacy blank rawVariantId records map safely to default variant without duplicating stock`() {
        val legacyPurchase = PurchaseRecord(
            id = "pur_leg", businessId = "biz_1", rawVariantId = "", rawVariantName = "",
            dateMillis = baseTime, acceptedGrams = 10_000L, landedCostPaise = 90_000L, status = EntryStatus.POSTED.name
        )
        val list = AccountingEngine.computeRawVariantStockList(
            business = biz,
            rawVariants = listOf(boldVariant),
            purchases = listOf(legacyPurchase),
            packingBatches = emptyList(),
            returns = emptyList(),
            movements = emptyList()
        )
        val defaultStock = list.first { it.variant.isDefault }.summary
        val boldStock = list.first { it.variant.id == boldVariant.id }.summary
        assertEquals(10_000L, defaultStock.availableGrams)
        assertEquals(90_000L, defaultStock.valuationPaise)
        assertEquals(0L, boldStock.availableGrams)
    }

    @Test
    fun `purchase and packing correction adapters preserve and update rawVariantId cleanly`() {
        val supplier = PartyRecord(id = "sup_1", businessId = "biz_1", name = "Kisan")
        val orig = PurchaseRecord(
            id = "pur_1", businessId = "biz_1", supplierId = supplier.id, supplierName = supplier.name,
            rawVariantId = boldVariant.id, rawVariantName = boldVariant.name,
            dateMillis = baseTime, grossGrams = 10_000L, acceptedGrams = 10_000L,
            ratePerKgPaise = 100_00L, finalAmountPaise = 100_000L, landedCostPaise = 100_000L
        )
        val calc = AccountingEngine.calculatePurchase(10_000L, 0L, 110_00L, RateBasis.PER_KG, 0L, 0L, 0L)
        val plan = TransactionCorrectionAdapters.buildPurchaseCorrection(
            orig, supplier, baseTime, "B1", WeightUnit.KG, RateBasis.PER_KG, 110_00L,
            1L, calc, 0L, PaymentMode.CASH, "", "Switch to Java",
            rawVariantId = javaVariant.id, rawVariantName = javaVariant.name
        )
        CorrectionPlanner.validate(plan)
        assertEquals(javaVariant.id, plan.replacement["rawVariantId"])
        assertEquals(javaVariant.name, plan.replacement["rawVariantName"])
        val mov = plan.linkedEffects.first { it.collection == "inventoryMovements" }
        assertEquals(javaVariant.id, mov.replacement["productId"])
        assertEquals(javaVariant.name, mov.replacement["productName"])
    }
}
