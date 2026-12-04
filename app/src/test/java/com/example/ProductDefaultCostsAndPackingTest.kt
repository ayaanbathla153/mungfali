package com.example

import com.example.domain.*
import com.example.model.*
import org.junit.Assert.*
import org.junit.Test

class ProductDefaultCostsAndPackingTest {

    private val baseTime = 1760000000000L
    private val biz = Business(
        id = "biz_1",
        name = "Test Mungfali",
        ownerUid = "uid_1",
        memberUids = listOf("uid_1"),
        adminUids = listOf("uid_1"),
        costingMethod = CostingMethod.FIFO.name
    )

    @Test
    fun `product default costs prefill packing when no FIFO stock exists and do not double count`() {
        val product = ProductRecord(
            id = "prd_1",
            businessId = "biz_1",
            name = "Mungfali 500g",
            packetWeightGrams = 500L,
            defaultRawMaterialCostPerPacketPaise = 4_500L, // ₹45/pkt
            packagingCostPerPacketPaise = 300L,           // ₹3/pkt
            defaultLabourCostPerPacketPaise = 200L        // ₹2/pkt
        )

        val calc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = emptyList(),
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
                    product = product,
                    packetsProduced = 10L,
                    rawMaterialCostPerPacketPaise = product.defaultRawMaterialCostPerPacketPaise,
                    packagingCostPerPacketPaise = product.packagingCostPerPacketPaise,
                    labourCostPerPacketPaise = product.defaultLabourCostPerPacketPaise
                )
            ),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L
        )

        assertEquals(45_000L, calc.rawMaterialCostPaise)
        assertEquals(3_000L, calc.packagingCostPaise)
        assertEquals(2_000L, calc.labourCostPaise)
        assertEquals(50_000L, calc.totalBatchCostPaise)
        assertEquals(5_000L, calc.costPerPacketPaise)
    }

    @Test
    fun `FIFO raw stock cost is preserved without double counting product default raw cost`() {
        val product = ProductRecord(
            id = "prd_1",
            businessId = "biz_1",
            name = "Mungfali 500g",
            packetWeightGrams = 500L,
            defaultRawMaterialCostPerPacketPaise = 4_500L,
            packagingCostPerPacketPaise = 300L,
            defaultLabourCostPerPacketPaise = 200L
        )
        // Actual FIFO purchase at ₹100/kg => 5kg = ₹500 (50,000 paise), NOT 50,000 + 45,000
        val purchase = PurchaseRecord(
            id = "pur_1",
            businessId = "biz_1",
            dateMillis = baseTime,
            acceptedGrams = 10_000L,
            landedCostPaise = 100_000L,
            status = EntryStatus.POSTED.name
        )

        val calc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = listOf(purchase),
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
                    product = product,
                    packetsProduced = 10L,
                    rawMaterialCostPerPacketPaise = product.defaultRawMaterialCostPerPacketPaise,
                    packagingCostPerPacketPaise = product.packagingCostPerPacketPaise,
                    labourCostPerPacketPaise = product.defaultLabourCostPerPacketPaise
                )
            ),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L,
            useBatchRawCostOverride = false
        )

        assertEquals(50_000L, calc.rawMaterialCostPaise)
        assertEquals(3_000L, calc.packagingCostPaise)
        assertEquals(2_000L, calc.labourCostPaise)
        assertEquals(55_000L, calc.totalBatchCostPaise)
        assertEquals(5_500L, calc.costPerPacketPaise)
    }

    @Test
    fun `batch level overrides replace defaults for that batch only and historical batches stay intact`() {
        val originalProduct = ProductRecord(
            id = "prd_1",
            businessId = "biz_1",
            name = "Mungfali 500g",
            packetWeightGrams = 500L,
            defaultRawMaterialCostPerPacketPaise = 4_500L,
            packagingCostPerPacketPaise = 300L,
            defaultLabourCostPerPacketPaise = 200L
        )
        val purchase = PurchaseRecord(
            id = "pur_1",
            businessId = "biz_1",
            dateMillis = baseTime,
            acceptedGrams = 10_000L,
            landedCostPaise = 100_000L,
            status = EntryStatus.POSTED.name
        )

        val batchCalc = AccountingEngine.estimateSmartPackingBatch(
            business = biz,
            purchases = listOf(purchase),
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
                    product = originalProduct,
                    packetsProduced = 10L,
                    rawMaterialCostPerPacketPaise = 4_800L, // overridden for this batch
                    packagingCostPerPacketPaise = 350L,
                    labourCostPerPacketPaise = 250L
                )
            ),
            labourCostPaise = 0L,
            otherPackingCostPaise = 0L,
            useBatchRawCostOverride = true
        )

        assertTrue(batchCalc.rawCostOverridden)
        assertEquals(48_000L, batchCalc.rawMaterialCostPaise)
        assertEquals(3_500L, batchCalc.packagingCostPaise)
        assertEquals(2_500L, batchCalc.labourCostPaise)
        assertEquals(54_000L, batchCalc.totalBatchCostPaise)

        // Recorded snapshot batch
        val savedBatch = PackingBatchRecord(
            id = "pck_1",
            businessId = "biz_1",
            dateMillis = baseTime + 1000L,
            rawConsumedGrams = batchCalc.rawConsumedGrams,
            productId = originalProduct.id,
            productName = originalProduct.name,
            packetWeightGrams = originalProduct.packetWeightGrams,
            packetsProduced = 10L,
            finishedNetGrams = batchCalc.finishedNetGrams,
            rawMaterialCostPaise = batchCalc.rawMaterialCostPaise,
            packagingCostPaise = batchCalc.packagingCostPaise,
            labourCostPaise = batchCalc.labourCostPaise,
            totalBatchCostPaise = batchCalc.totalBatchCostPaise,
            costPerPacketPaise = batchCalc.costPerPacketPaise,
            variants = batchCalc.variants,
            rawCostOverridden = batchCalc.rawCostOverridden,
            status = EntryStatus.POSTED.name
        )

        // Later, product defaults are edited to completely different numbers
        val updatedProduct = originalProduct.copy(
            defaultRawMaterialCostPerPacketPaise = 9_900L,
            packagingCostPerPacketPaise = 900L,
            defaultLabourCostPerPacketPaise = 900L
        )

        // Finished stock valuation and COGS must still use the historical batch snapshot!
        val stockList = AccountingEngine.computeFinishedStockList(
            products = listOf(updatedProduct),
            packingBatches = listOf(savedBatch),
            sales = emptyList(),
            returns = emptyList(),
            movements = emptyList(),
            upToMillis = Long.MAX_VALUE,
            costingMethod = CostingMethod.FIFO
        )
        val stock = stockList.single { it.product.id == updatedProduct.id }
        assertEquals(10L, stock.availablePackets)
        assertEquals(54_000L, stock.valuationPaise)
        assertEquals(5_400L, stock.avgCostPerPacketPaise)
    }
}
