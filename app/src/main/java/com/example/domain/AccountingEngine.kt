package com.example.domain

import com.example.model.*
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

data class PurchaseCalcResult(
    val grossGrams: Long,
    val deductionGrams: Long,
    val acceptedGrams: Long,
    val ratePerKgPaise: Long,
    val basicAmountPaise: Long,
    val additionalCostPaise: Long,
    val discountPaise: Long,
    val finalAmountPaise: Long,
    val landedCostPaise: Long,
    val landedCostPerKgPaise: Long,
    val outstandingPaise: Long
)

data class PackingCalcResult(
    val rawConsumedGrams: Long,
    val expectedFinishedGrams: Long,
    val finishedNetGrams: Long,
    val wastageGrams: Long,
    val yieldPercent: Double,
    val rawMaterialCostPaise: Long,
    val packagingCostPaise: Long,
    val labourCostPaise: Long,
    val otherPackingCostPaise: Long,
    val totalBatchCostPaise: Long,
    val costPerPacketPaise: Long,
    val wastageWarning: String?
)

data class SaleCalcResult(
    val totalPackets: Long,
    val totalWeightGrams: Long,
    val grossAmountPaise: Long,
    val discountPaise: Long,
    val deliveryChargePaise: Long,
    val netSaleAmountPaise: Long,
    val taxPaise: Long,
    val grandTotalPaise: Long,
    val receivedNowPaise: Long,
    val outstandingPaise: Long
)

data class LedgerRow(
    val id: String,
    val dateMillis: Long,
    val particulars: String,
    val debitPaise: Long,   // Purchase (for Supplier) or Sale (for Retailer)
    val creditPaise: Long,  // Payment or Return
    val runningBalancePaise: Long,
    val entryType: String,
    val linkedRecordId: String
)

data class SupplierSummary(
    val supplier: PartyRecord,
    val purchaseCount: Int,
    val totalPurchasedGrams: Long,
    val totalPurchaseValuePaise: Long,
    val avgRatePerKgPaise: Long,
    val additionalExpensesPaise: Long,
    val totalPaidPaise: Long,
    val totalReturnsPaise: Long,
    val currentPayablePaise: Long,
    val oldestPendingDateMillis: Long?,
    val lastPaymentDateMillis: Long?,
    val ledgerRows: List<LedgerRow>
)

data class RetailerSummary(
    val retailer: PartyRecord,
    val saleCount: Int,
    val totalPacketsSold: Long,
    val totalWeightSoldGrams: Long,
    val totalSalesValuePaise: Long,
    val totalDiscountsPaise: Long,
    val totalReturnsPaise: Long,
    val avgSellingRatePerKgPaise: Long,
    val totalReceivedPaise: Long,
    val currentReceivablePaise: Long,
    val grossProfitContributionPaise: Long,
    val oldestPendingDateMillis: Long?,
    val lastReceiptDateMillis: Long?,
    val ledgerRows: List<LedgerRow>
)

data class RawStockSummary(
    val openingGrams: Long,
    val purchasedGrams: Long,
    val consumedInPackingGrams: Long,
    val purchaseReturnsGrams: Long,
    val adjustmentsGrams: Long,
    val availableGrams: Long,
    val valuationPaise: Long,
    val avgCostPerKgPaise: Long
)

data class FinishedProductStock(
    val product: ProductRecord,
    val openingPackets: Long,
    val producedPackets: Long,
    val soldPackets: Long,
    val salesReturnPackets: Long,
    val adjustmentPackets: Long,
    val availablePackets: Long,
    val availableWeightGrams: Long,
    val valuationPaise: Long,
    val avgCostPerPacketPaise: Long
)

data class CashBankEstimate(
    val cashBalancePaise: Long,
    val bankBalancePaise: Long,
    val cashReceivedPaise: Long,
    val cashPaidPaise: Long,
    val bankReceivedPaise: Long,
    val bankPaidPaise: Long,
    val ownerCapitalInPaise: Long,
    val ownerWithdrawalsPaise: Long
)

data class HomeDashboardMetrics(
    val todaySalesPaise: Long,
    val todayPurchasesPaise: Long,
    val totalReceivableFromRetailersPaise: Long,
    val totalPayableToSuppliersPaise: Long,
    val availableRawGrams: Long,
    val availableFinishedPackets: Long,
    val availableFinishedGrams: Long,
    val todayProfitEstimatePaise: Long,
    val todayCogsPaise: Long,
    val todayExpensesPaise: Long
)

data class MonthlyBreakdown(
    val monthLabel: String,
    val quantityGrams: Long,
    val packets: Long,
    val valuePaise: Long
)

data class ProductSalesBreakdown(
    val productId: String,
    val productName: String,
    val packetWeightGrams: Long,
    val packetsSold: Long,
    val weightSoldGrams: Long,
    val salesValuePaise: Long,
    val cogsPaise: Long,
    val grossMarginPaise: Long,
    val marginPercent: Double
)

data class PackingProductBreakdown(
    val productId: String,
    val productName: String,
    val packetWeightGrams: Long,
    val packetsProduced: Long,
    val finishedGrams: Long,
    val totalCostPaise: Long
)

data class ExpenseCategoryBreakdown(
    val category: String,
    val bucket: ExpenseBucket,
    val amountPaise: Long,
    val percentOfRelevant: Double,
    val excludedAlreadyInCost: Boolean
)

data class ReportWarning(
    val severity: String, // "HIGH", "MEDIUM", "INFO"
    val code: String,
    val title: String,
    val detail: String
)

data class SeasonFinalReport(
    val startDateMillis: Long,
    val endDateMillis: Long,
    val costingMethod: CostingMethod,
    // Section A - Business Summary
    val totalSuppliers: Int,
    val totalRetailers: Int,
    val totalRawPurchasedGrams: Long,
    val totalRawPackedGrams: Long,
    val totalFinishedWeightSoldGrams: Long,
    val totalGrossSalesPaise: Long,
    val totalSalesReturnsPaise: Long,
    val totalSalesDiscountsPaise: Long,
    val totalSalesTaxPaise: Long,
    val totalNetSalesPaise: Long,
    val totalPurchaseValuePaise: Long,
    val totalLandedPurchaseCostPaise: Long,
    val totalRetailerReceiptsPaise: Long,
    val totalSupplierPaymentsPaise: Long,
    val totalOutstandingReceivablesPaise: Long,
    val totalOutstandingPayablesPaise: Long,
    val closingRawStock: RawStockSummary,
    val closingFinishedStock: List<FinishedProductStock>,
    val totalClosingFinishedPackets: Long,
    val totalClosingFinishedValuePaise: Long,
    // Section B & C - Party Analysis
    val supplierSummaries: List<SupplierSummary>,
    val retailerSummaries: List<RetailerSummary>,
    // Section D - Purchase Analysis
    val avgPurchaseRatePerKgPaise: Long,
    val minPurchaseRatePerKgPaise: Long,
    val maxPurchaseRatePerKgPaise: Long,
    val totalPurchaseAdditionalCostsPaise: Long,
    val totalPurchaseReturnsPaise: Long,
    val purchasesByMonth: List<MonthlyBreakdown>,
    // Section E - Packing Analysis
    val totalPacketsProduced: Long,
    val totalFinishedProducedGrams: Long,
    val totalPackagingCostPaise: Long,
    val totalLabourPackingCostPaise: Long,
    val avgPackingCostPerPacketPaise: Long,
    val totalProcessLossGrams: Long,
    val packingYieldPercent: Double,
    val packingByProduct: List<PackingProductBreakdown>,
    // Section F - Sales Analysis
    val totalPacketsSold: Long,
    val avgSellingRatePerKgPaise: Long,
    val salesByProduct: List<ProductSalesBreakdown>,
    val salesByMonth: List<MonthlyBreakdown>,
    // Section H - Expense Analysis
    val expenseBreakdowns: List<ExpenseCategoryBreakdown>,
    val directPurchaseExpensesPaise: Long,
    val packingExpensesPaise: Long,
    val sellingDistributionExpensesPaise: Long,
    val operatingExpensesPaise: Long,
    val otherExpensesPaise: Long,
    val totalRelevantExpensesPaise: Long,
    // Section I - Profitability
    val cogsPaise: Long,
    val grossProfitPaise: Long,
    val grossMarginPercent: Double,
    val netProfitBeforeTaxPaise: Long,
    val netMarginPercent: Double,
    val cashCollectedInPeriodPaise: Long,
    val cashBankEstimate: CashBankEstimate,
    // Section J - Pending Amounts
    val pendingSuppliers: List<SupplierSummary>,
    val pendingRetailers: List<RetailerSummary>,
    val overdueDaysThreshold: Long,
    // Section K - Warnings & Insights
    val warnings: List<ReportWarning>
)

private data class RawLotLayer(
    val lotId: String,
    val dateMillis: Long,
    var remainingGrams: Long,
    val costPerGramPaise: BigDecimal
)

private data class FinishedLotLayer(
    val batchId: String,
    val productId: String,
    val dateMillis: Long,
    var remainingPackets: Long,
    val costPerPacketPaise: BigDecimal
)

/**
 * Deterministic, paise-exact and gram-exact financial accounting engine for Mungfali Khata.
 * Never double-counts inventory purchases or batch-embedded costs as operating expenses.
 */
object AccountingEngine {

    fun calculatePurchase(
        grossGrams: Long,
        deductionGrams: Long,
        rateInputPaise: Long,
        rateBasis: RateBasis,
        additionalCostPaise: Long,
        discountPaise: Long,
        paidNowPaise: Long
    ): PurchaseCalcResult {
        val safeGross = maxOf(0L, grossGrams)
        val safeDeduction = deductionGrams.coerceIn(0L, safeGross)
        val acceptedGrams = safeGross - safeDeduction
        val ratePerKgPaise = when (rateBasis) {
            RateBasis.PER_KG -> maxOf(0L, rateInputPaise)
            RateBasis.PER_QUINTAL -> BigDecimal(maxOf(0L, rateInputPaise))
                .divide(BigDecimal(100), 0, RoundingMode.HALF_UP)
                .longValueExact()
        }
        val basicAmountPaise = BigDecimal(acceptedGrams)
            .multiply(BigDecimal(ratePerKgPaise))
            .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP)
            .longValueExact()
        val safeAdditional = maxOf(0L, additionalCostPaise)
        val safeDiscount = maxOf(0L, discountPaise)
        val finalAmountPaise = maxOf(0L, basicAmountPaise + safeAdditional - safeDiscount)
        val landedCostPaise = finalAmountPaise
        val landedPerKg = if (acceptedGrams > 0L) {
            BigDecimal(landedCostPaise).multiply(BigDecimal(1000))
                .divide(BigDecimal(acceptedGrams), 0, RoundingMode.HALF_UP)
                .longValueExact()
        } else 0L
        val outstanding = maxOf(0L, finalAmountPaise - maxOf(0L, paidNowPaise))
        return PurchaseCalcResult(
            grossGrams = safeGross,
            deductionGrams = safeDeduction,
            acceptedGrams = acceptedGrams,
            ratePerKgPaise = ratePerKgPaise,
            basicAmountPaise = basicAmountPaise,
            additionalCostPaise = safeAdditional,
            discountPaise = safeDiscount,
            finalAmountPaise = finalAmountPaise,
            landedCostPaise = landedCostPaise,
            landedCostPerKgPaise = landedPerKg,
            outstandingPaise = outstanding
        )
    }

    fun calculateSale(
        items: List<SaleLineItem>,
        discountPaise: Long,
        deliveryChargePaise: Long,
        gstEnabled: Boolean,
        gstBasisPoints: Long,
        receivedNowPaise: Long
    ): SaleCalcResult {
        val totalPackets = items.sumOf { maxOf(0L, it.packets) }
        val totalWeightGrams = items.sumOf { maxOf(0L, it.packets) * maxOf(0L, it.packetWeightGrams) }
        val grossAmountPaise = items.sumOf { maxOf(0L, it.packets) * maxOf(0L, it.ratePerPacketPaise) }
        val safeDiscount = discountPaise.coerceIn(0L, grossAmountPaise)
        val safeDelivery = maxOf(0L, deliveryChargePaise)
        val taxableBase = maxOf(0L, grossAmountPaise - safeDiscount)
        val taxPaise = if (gstEnabled && gstBasisPoints > 0L) {
            BigDecimal(taxableBase)
                .multiply(BigDecimal(gstBasisPoints))
                .divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP)
                .longValueExact()
        } else 0L
        val netSaleAmountPaise = taxableBase + safeDelivery
        val grandTotalPaise = netSaleAmountPaise + taxPaise
        val safeReceived = maxOf(0L, receivedNowPaise)
        val outstanding = maxOf(0L, grandTotalPaise - safeReceived)
        return SaleCalcResult(
            totalPackets = totalPackets,
            totalWeightGrams = totalWeightGrams,
            grossAmountPaise = grossAmountPaise,
            discountPaise = safeDiscount,
            deliveryChargePaise = safeDelivery,
            netSaleAmountPaise = netSaleAmountPaise,
            taxPaise = taxPaise,
            grandTotalPaise = grandTotalPaise,
            receivedNowPaise = safeReceived,
            outstandingPaise = outstanding
        )
    }

    /**
     * Estimates raw material FIFO/Weighted-Average cost for a proposed packing batch.
     */
    fun estimatePackingBatch(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        rawConsumedGrams: Long,
        product: ProductRecord,
        packetsProduced: Long,
        actualFinishedGrams: Long?,
        packagingCostPaise: Long,
        labourCostPaise: Long,
        otherPackingCostPaise: Long,
        selectedLotPurchaseId: String? = null
    ): PackingCalcResult {
        val expectedFinished = maxOf(0L, packetsProduced) * maxOf(0L, product.packetWeightGrams)
        val finishedNet = actualFinishedGrams?.takeIf { it > 0L } ?: expectedFinished
        val wastage = rawConsumedGrams - finishedNet
        val yieldPct = if (rawConsumedGrams > 0L) (finishedNet.toDouble() * 100.0) / rawConsumedGrams.toDouble() else 0.0

        val rawLayers = buildRemainingRawLayers(business, purchases, packingBatches, returns, movements)
        val method = CostingMethod.fromRaw(business.costingMethod)

        val rawMaterialCostPaise = consumeRawCost(
            layers = rawLayers,
            consumeGrams = rawConsumedGrams,
            method = method,
            preferredLotId = selectedLotPurchaseId
        )

        val totalBatchCost = rawMaterialCostPaise + maxOf(0L, packagingCostPaise) +
            maxOf(0L, labourCostPaise) + maxOf(0L, otherPackingCostPaise)
        val costPerPacket = if (packetsProduced > 0L) {
            BigDecimal(totalBatchCost).divide(BigDecimal(packetsProduced), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        val warning = when {
            wastage < 0L -> "Output weight (${Formatters.formatWeight(finishedNet)}) exceeds raw consumed (${Formatters.formatWeight(rawConsumedGrams)}). Verify weights before saving."
            rawConsumedGrams > 0L && (wastage.toDouble() / rawConsumedGrams.toDouble()) > 0.15 ->
                "High process loss (${Formatters.formatPercent((wastage.toDouble() * 100.0) / rawConsumedGrams)}). Confirm before saving."
            else -> null
        }

        return PackingCalcResult(
            rawConsumedGrams = rawConsumedGrams,
            expectedFinishedGrams = expectedFinished,
            finishedNetGrams = finishedNet,
            wastageGrams = wastage,
            yieldPercent = yieldPct,
            rawMaterialCostPaise = rawMaterialCostPaise,
            packagingCostPaise = maxOf(0L, packagingCostPaise),
            labourCostPaise = maxOf(0L, labourCostPaise),
            otherPackingCostPaise = maxOf(0L, otherPackingCostPaise),
            totalBatchCostPaise = totalBatchCost,
            costPerPacketPaise = costPerPacket,
            wastageWarning = warning
        )
    }

    /**
     * Estimates FIFO / Weighted-Average COGS for proposed sale line items.
     */
    fun estimateSaleCogs(
        business: Business,
        products: List<ProductRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        proposedItems: List<SaleLineItem>
    ): List<SaleLineItem> {
        val method = CostingMethod.fromRaw(business.costingMethod)
        val layersByProduct = buildRemainingFinishedLayers(products, packingBatches, sales, returns, movements)
        return proposedItems.map { item ->
            val layers = layersByProduct[item.productId]?.map { it.copy() }?.toMutableList() ?: mutableListOf()
            val cogs = consumeFinishedCost(layers, item.packets, method)
            item.copy(
                lineTotalPaise = item.packets * item.ratePerPacketPaise,
                lineCogsPaise = cogs
            )
        }
    }

    private fun buildRemainingRawLayers(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>
    ): MutableList<RawLotLayer> {
        val layers = mutableListOf<RawLotLayer>()
        if (business.openingRawStockGrams > 0L) {
            val unitCost = BigDecimal(business.openingRawStockValuePaise)
                .divide(BigDecimal(business.openingRawStockGrams), 6, RoundingMode.HALF_UP)
            layers.add(RawLotLayer("OPENING_RAW", 0L, business.openingRawStockGrams, unitCost))
        }
        val activePurchases = purchases
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.acceptedGrams > 0L }
            .sortedBy { it.dateMillis }
        for (p in activePurchases) {
            val unitCost = BigDecimal(p.landedCostPaise)
                .divide(BigDecimal(p.acceptedGrams), 6, RoundingMode.HALF_UP)
            layers.add(RawLotLayer(p.id, p.dateMillis, p.acceptedGrams, unitCost))
        }
        // Apply stock adjustments (+ or -)
        val manualAdjustments = movements
            .filter { StockType.fromRaw(it.stockType) == StockType.RAW && MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT }
            .sortedBy { it.dateMillis }
        for (adj in manualAdjustments) {
            if (adj.quantityGramsDelta > 0L) {
                val unitCost = if (adj.costPaise > 0L) {
                    BigDecimal(adj.costPaise).divide(BigDecimal(adj.quantityGramsDelta), 6, RoundingMode.HALF_UP)
                } else weightedAvgRawCostPerGram(layers)
                layers.add(RawLotLayer(adj.id, adj.dateMillis, adj.quantityGramsDelta, unitCost))
            } else if (adj.quantityGramsDelta < 0L) {
                consumeRawFromLayersMutating(layers, abs(adj.quantityGramsDelta), null)
            }
        }
        // Apply purchase returns
        val activePurchaseReturns = returns
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && ReturnType.fromRaw(it.returnType) == ReturnType.PURCHASE_RETURN }
            .sortedBy { it.dateMillis }
        for (ret in activePurchaseReturns) {
            if (ret.quantityGrams > 0L) {
                consumeRawFromLayersMutating(layers, ret.quantityGrams, ret.linkedRecordId.ifBlank { null })
            }
        }
        // Apply existing packing batches
        val activeBatches = packingBatches
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.rawConsumedGrams > 0L }
            .sortedBy { it.dateMillis }
        for (b in activeBatches) {
            consumeRawFromLayersMutating(layers, b.rawConsumedGrams, b.rawLotPurchaseId.ifBlank { null })
        }
        return layers
    }

    private fun weightedAvgRawCostPerGram(layers: List<RawLotLayer>): BigDecimal {
        val totalGrams = layers.sumOf { maxOf(0L, it.remainingGrams) }
        if (totalGrams <= 0L) return BigDecimal.ZERO
        var totalCost = BigDecimal.ZERO
        for (l in layers) {
            if (l.remainingGrams > 0L) {
                totalCost = totalCost.add(l.costPerGramPaise.multiply(BigDecimal(l.remainingGrams)))
            }
        }
        return totalCost.divide(BigDecimal(totalGrams), 6, RoundingMode.HALF_UP)
    }

    private fun consumeRawCost(
        layers: MutableList<RawLotLayer>,
        consumeGrams: Long,
        method: CostingMethod,
        preferredLotId: String?
    ): Long {
        if (consumeGrams <= 0L || layers.isEmpty()) return 0L
        return if (method == CostingMethod.WEIGHTED_AVG && preferredLotId.isNullOrBlank()) {
            val avg = weightedAvgRawCostPerGram(layers)
            avg.multiply(BigDecimal(consumeGrams)).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } else {
            consumeRawFromLayersMutating(layers, consumeGrams, preferredLotId)
        }
    }

    private fun consumeRawFromLayersMutating(
        layers: MutableList<RawLotLayer>,
        consumeGrams: Long,
        preferredLotId: String?
    ): Long {
        var remaining = consumeGrams
        var totalCost = BigDecimal.ZERO
        val fallbackAvg = weightedAvgRawCostPerGram(layers)

        if (!preferredLotId.isNullOrBlank()) {
            val lot = layers.firstOrNull { it.lotId == preferredLotId && it.remainingGrams > 0L }
            if (lot != null) {
                val take = minOf(remaining, lot.remainingGrams)
                lot.remainingGrams -= take
                remaining -= take
                totalCost = totalCost.add(lot.costPerGramPaise.multiply(BigDecimal(take)))
            }
        }
        for (layer in layers) {
            if (remaining <= 0L) break
            if (layer.remainingGrams <= 0L) continue
            val take = minOf(remaining, layer.remainingGrams)
            layer.remainingGrams -= take
            remaining -= take
            totalCost = totalCost.add(layer.costPerGramPaise.multiply(BigDecimal(take)))
        }
        if (remaining > 0L && fallbackAvg > BigDecimal.ZERO) {
            totalCost = totalCost.add(fallbackAvg.multiply(BigDecimal(remaining)))
        }
        return totalCost.setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    private fun buildRemainingFinishedLayers(
        products: List<ProductRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>
    ): Map<String, MutableList<FinishedLotLayer>> {
        val map = mutableMapOf<String, MutableList<FinishedLotLayer>>()
        for (p in products) {
            val list = map.getOrPut(p.id) { mutableListOf() }
            if (p.openingPackets > 0L) {
                list.add(
                    FinishedLotLayer(
                        batchId = "OPENING_${p.id}",
                        productId = p.id,
                        dateMillis = 0L,
                        remainingPackets = p.openingPackets,
                        costPerPacketPaise = BigDecimal(p.openingCostPerPacketPaise)
                    )
                )
            }
        }
        val activeBatches = packingBatches
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.packetsProduced > 0L }
            .sortedBy { it.dateMillis }
        for (b in activeBatches) {
            val list = map.getOrPut(b.productId) { mutableListOf() }
            val unitCost = BigDecimal(b.totalBatchCostPaise)
                .divide(BigDecimal(b.packetsProduced), 4, RoundingMode.HALF_UP)
            list.add(FinishedLotLayer(b.id, b.productId, b.dateMillis, b.packetsProduced, unitCost))
        }
        // Sales returns restore packets
        val activeSaleReturns = returns
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN && it.packets > 0L }
            .sortedBy { it.dateMillis }
        for (ret in activeSaleReturns) {
            val list = map.getOrPut(ret.productId) { mutableListOf() }
            val avg = weightedAvgFinishedCostPerPacket(list)
            list.add(FinishedLotLayer(ret.id, ret.productId, ret.dateMillis, ret.packets, avg))
        }
        // Manual finished stock adjustments
        val adjustments = movements
            .filter { StockType.fromRaw(it.stockType) == StockType.FINISHED && MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT }
            .sortedBy { it.dateMillis }
        for (adj in adjustments) {
            val list = map.getOrPut(adj.productId) { mutableListOf() }
            if (adj.packetsDelta > 0L) {
                val unitCost = if (adj.costPaise > 0L) {
                    BigDecimal(adj.costPaise).divide(BigDecimal(adj.packetsDelta), 4, RoundingMode.HALF_UP)
                } else weightedAvgFinishedCostPerPacket(list)
                list.add(FinishedLotLayer(adj.id, adj.productId, adj.dateMillis, adj.packetsDelta, unitCost))
            } else if (adj.packetsDelta < 0L) {
                consumeFinishedCost(list, abs(adj.packetsDelta), CostingMethod.FIFO)
            }
        }
        // Consume existing sales
        val activeSales = sales
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED }
            .sortedBy { it.dateMillis }
        for (s in activeSales) {
            for (item in s.items) {
                val list = map.getOrPut(item.productId) { mutableListOf() }
                consumeFinishedCost(list, item.packets, CostingMethod.FIFO)
            }
        }
        return map
    }

    private fun weightedAvgFinishedCostPerPacket(layers: List<FinishedLotLayer>): BigDecimal {
        val totalPackets = layers.sumOf { maxOf(0L, it.remainingPackets) }
        if (totalPackets <= 0L) return BigDecimal.ZERO
        var totalCost = BigDecimal.ZERO
        for (l in layers) {
            if (l.remainingPackets > 0L) {
                totalCost = totalCost.add(l.costPerPacketPaise.multiply(BigDecimal(l.remainingPackets)))
            }
        }
        return totalCost.divide(BigDecimal(totalPackets), 4, RoundingMode.HALF_UP)
    }

    private fun consumeFinishedCost(
        layers: MutableList<FinishedLotLayer>,
        packets: Long,
        method: CostingMethod
    ): Long {
        if (packets <= 0L || layers.isEmpty()) return 0L
        if (method == CostingMethod.WEIGHTED_AVG) {
            val avg = weightedAvgFinishedCostPerPacket(layers)
            var rem = packets
            for (l in layers) {
                if (rem <= 0L) break
                val take = minOf(rem, l.remainingPackets)
                l.remainingPackets -= take
                rem -= take
            }
            return avg.multiply(BigDecimal(packets)).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }
        var rem = packets
        var totalCost = BigDecimal.ZERO
        val fallbackAvg = weightedAvgFinishedCostPerPacket(layers)
        for (l in layers) {
            if (rem <= 0L) break
            if (l.remainingPackets <= 0L) continue
            val take = minOf(rem, l.remainingPackets)
            l.remainingPackets -= take
            rem -= take
            totalCost = totalCost.add(l.costPerPacketPaise.multiply(BigDecimal(take)))
        }
        if (rem > 0L && fallbackAvg > BigDecimal.ZERO) {
            totalCost = totalCost.add(fallbackAvg.multiply(BigDecimal(rem)))
        }
        return totalCost.setScale(0, RoundingMode.HALF_UP).longValueExact()
    }

    fun computeRawStockSummary(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        upToMillis: Long = Long.MAX_VALUE
    ): RawStockSummary {
        val validPurchases = purchases.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
        val validBatches = packingBatches.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
        val validReturns = returns.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                ReturnType.fromRaw(it.returnType) == ReturnType.PURCHASE_RETURN &&
                it.dateMillis <= upToMillis
        }
        val validAdjustments = movements.filter {
            StockType.fromRaw(it.stockType) == StockType.RAW &&
                MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT &&
                it.dateMillis <= upToMillis
        }

        val purchased = validPurchases.sumOf { it.acceptedGrams }
        val consumed = validBatches.sumOf { it.rawConsumedGrams }
        val returned = validReturns.sumOf { it.quantityGrams }
        val adjusted = validAdjustments.sumOf { it.quantityGramsDelta }
        val available = business.openingRawStockGrams + purchased - consumed - returned + adjusted

        val layers = buildRemainingRawLayers(business, validPurchases, validBatches, validReturns, validAdjustments)
        val valuation = layers.fold(BigDecimal.ZERO) { acc, l ->
            if (l.remainingGrams > 0L) acc.add(l.costPerGramPaise.multiply(BigDecimal(l.remainingGrams))) else acc
        }.setScale(0, RoundingMode.HALF_UP).longValueExact()

        val avgCostPerKg = if (available > 0L) {
            BigDecimal(valuation).multiply(BigDecimal(1000))
                .divide(BigDecimal(available), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        return RawStockSummary(
            openingGrams = business.openingRawStockGrams,
            purchasedGrams = purchased,
            consumedInPackingGrams = consumed,
            purchaseReturnsGrams = returned,
            adjustmentsGrams = adjusted,
            availableGrams = available,
            valuationPaise = valuation,
            avgCostPerKgPaise = avgCostPerKg
        )
    }

    fun computeFinishedStockList(
        products: List<ProductRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        upToMillis: Long = Long.MAX_VALUE
    ): List<FinishedProductStock> {
        val validBatches = packingBatches.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
        val validSales = sales.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
        val validReturns = returns.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN &&
                it.dateMillis <= upToMillis
        }
        val validAdjustments = movements.filter {
            StockType.fromRaw(it.stockType) == StockType.FINISHED &&
                MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT &&
                it.dateMillis <= upToMillis
        }

        val layersMap = buildRemainingFinishedLayers(products, validBatches, validSales, validReturns, validAdjustments)

        return products.map { product ->
            val produced = validBatches.filter { it.productId == product.id }.sumOf { it.packetsProduced }
            val sold = validSales.flatMap { it.items }.filter { it.productId == product.id }.sumOf { it.packets }
            val returned = validReturns.filter { it.productId == product.id }.sumOf { it.packets }
            val adjusted = validAdjustments.filter { it.productId == product.id }.sumOf { it.packetsDelta }
            val available = product.openingPackets + produced - sold + returned + adjusted

            val layers = layersMap[product.id].orEmpty()
            val valuation = layers.fold(BigDecimal.ZERO) { acc, l ->
                if (l.remainingPackets > 0L) acc.add(l.costPerPacketPaise.multiply(BigDecimal(l.remainingPackets))) else acc
            }.setScale(0, RoundingMode.HALF_UP).longValueExact()

            val avgCost = if (available > 0L) {
                BigDecimal(valuation).divide(BigDecimal(available), 0, RoundingMode.HALF_UP).longValueExact()
            } else 0L

            FinishedProductStock(
                product = product,
                openingPackets = product.openingPackets,
                producedPackets = produced,
                soldPackets = sold,
                salesReturnPackets = returned,
                adjustmentPackets = adjusted,
                availablePackets = available,
                availableWeightGrams = available * product.packetWeightGrams,
                valuationPaise = valuation,
                avgCostPerPacketPaise = avgCost
            )
        }
    }

    fun computeSupplierSummary(
        supplier: PartyRecord,
        purchases: List<PurchaseRecord>,
        payments: List<PaymentRecord>,
        returns: List<ReturnRecord>,
        startMillis: Long = 0L,
        endMillis: Long = Long.MAX_VALUE
    ): SupplierSummary {
        val allPurchases = purchases.filter {
            it.supplierId == supplier.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }
        val allPayments = payments.filter {
            it.partyId == supplier.id &&
                PaymentDirection.fromRaw(it.direction) == PaymentDirection.SUPPLIER_PAYMENT &&
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }
        val allReturns = returns.filter {
            it.partyId == supplier.id &&
                ReturnType.fromRaw(it.returnType) == ReturnType.PURCHASE_RETURN &&
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }

        // Balance carried forward before startMillis
        val priorPurchases = allPurchases.filter { it.dateMillis < startMillis }.sumOf { it.finalAmountPaise }
        val priorPayments = allPayments.filter { it.dateMillis < startMillis }.sumOf { it.amountPaise }
        val priorReturns = allReturns.filter { it.dateMillis < startMillis }.sumOf { it.amountPaise }
        val openingForRange = supplier.openingBalancePaise + priorPurchases - priorPayments - priorReturns

        val rangePurchases = allPurchases.filter { it.dateMillis in startMillis..endMillis }
        val rangePayments = allPayments.filter { it.dateMillis in startMillis..endMillis }
        val rangeReturns = allReturns.filter { it.dateMillis in startMillis..endMillis }

        data class RawEvent(val id: String, val date: Long, val particulars: String, val debit: Long, val credit: Long, val type: String, val refId: String)
        val events = mutableListOf<RawEvent>()
        for (p in rangePurchases) {
            events.add(RawEvent(p.id, p.dateMillis, "Purchase ${Formatters.formatWeight(p.acceptedGrams)} @ ${Formatters.formatRupees(p.ratePerKgPaise)}/kg", p.finalAmountPaise, 0L, "PURCHASE", p.id))
        }
        for (pay in rangePayments) {
            events.add(RawEvent(pay.id, pay.dateMillis, "Payment (${pay.mode.replace('_', ' ')})", 0L, pay.amountPaise, "PAYMENT", pay.id))
        }
        for (ret in rangeReturns) {
            events.add(RawEvent(ret.id, ret.dateMillis, "Purchase Return (${ret.reason})", 0L, ret.amountPaise, "RETURN", ret.id))
        }
        events.sortBy { it.date }

        val rows = mutableListOf<LedgerRow>()
        var running = openingForRange
        rows.add(LedgerRow("opening", startMillis, "Opening Balance", 0L, 0L, running, "OPENING", ""))
        for (ev in events) {
            running = running + ev.debit - ev.credit
            rows.add(LedgerRow(ev.id, ev.date, ev.particulars, ev.debit, ev.credit, running, ev.type, ev.refId))
        }

        val totalQtyGrams = rangePurchases.sumOf { it.acceptedGrams }
        val totalVal = rangePurchases.sumOf { it.finalAmountPaise }
        val totalBasic = rangePurchases.sumOf { it.basicAmountPaise }
        val avgRate = if (totalQtyGrams > 0L) {
            BigDecimal(totalBasic).multiply(BigDecimal(1000))
                .divide(BigDecimal(totalQtyGrams), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L
        val addCosts = rangePurchases.sumOf { it.additionalCostPaise }
        val totalPaid = rangePayments.sumOf { it.amountPaise }
        val totalRet = rangeReturns.sumOf { it.amountPaise }

        val oldestPending = if (running > 0L) rangePurchases.minByOrNull { it.dateMillis }?.dateMillis else null
        val lastPayment = allPayments.filter { it.dateMillis <= endMillis }.maxByOrNull { it.dateMillis }?.dateMillis

        return SupplierSummary(
            supplier = supplier,
            purchaseCount = rangePurchases.size,
            totalPurchasedGrams = totalQtyGrams,
            totalPurchaseValuePaise = totalVal,
            avgRatePerKgPaise = avgRate,
            additionalExpensesPaise = addCosts,
            totalPaidPaise = totalPaid,
            totalReturnsPaise = totalRet,
            currentPayablePaise = running,
            oldestPendingDateMillis = oldestPending,
            lastPaymentDateMillis = lastPayment,
            ledgerRows = rows
        )
    }

    fun computeRetailerSummary(
        retailer: PartyRecord,
        sales: List<SaleRecord>,
        payments: List<PaymentRecord>,
        returns: List<ReturnRecord>,
        startMillis: Long = 0L,
        endMillis: Long = Long.MAX_VALUE
    ): RetailerSummary {
        val allSales = sales.filter {
            it.retailerId == retailer.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }
        val allReceipts = payments.filter {
            it.partyId == retailer.id &&
                PaymentDirection.fromRaw(it.direction) == PaymentDirection.RETAILER_RECEIPT &&
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }
        val allReturns = returns.filter {
            it.partyId == retailer.id &&
                ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN &&
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }

        val priorSales = allSales.filter { it.dateMillis < startMillis }.sumOf { it.grandTotalPaise }
        val priorReceipts = allReceipts.filter { it.dateMillis < startMillis }.sumOf { it.amountPaise }
        val priorReturns = allReturns.filter { it.dateMillis < startMillis }.sumOf { it.amountPaise }
        val openingForRange = retailer.openingBalancePaise + priorSales - priorReceipts - priorReturns

        val rangeSales = allSales.filter { it.dateMillis in startMillis..endMillis }
        val rangeReceipts = allReceipts.filter { it.dateMillis in startMillis..endMillis }
        val rangeReturns = allReturns.filter { it.dateMillis in startMillis..endMillis }

        data class RawEvent(val id: String, val date: Long, val particulars: String, val debit: Long, val credit: Long, val type: String, val refId: String)
        val events = mutableListOf<RawEvent>()
        for (s in rangeSales) {
            events.add(RawEvent(s.id, s.dateMillis, "Sale ${s.invoiceNumber} (${s.totalPackets} pkts)", s.grandTotalPaise, 0L, "SALE", s.id))
        }
        for (pay in rangeReceipts) {
            events.add(RawEvent(pay.id, pay.dateMillis, "Receipt (${pay.mode.replace('_', ' ')})", 0L, pay.amountPaise, "PAYMENT", pay.id))
        }
        for (ret in rangeReturns) {
            events.add(RawEvent(ret.id, ret.dateMillis, "Sale Return (${ret.reason})", 0L, ret.amountPaise, "RETURN", ret.id))
        }
        events.sortBy { it.date }

        val rows = mutableListOf<LedgerRow>()
        var running = openingForRange
        rows.add(LedgerRow("opening", startMillis, "Opening Balance", 0L, 0L, running, "OPENING", ""))
        for (ev in events) {
            running = running + ev.debit - ev.credit
            rows.add(LedgerRow(ev.id, ev.date, ev.particulars, ev.debit, ev.credit, running, ev.type, ev.refId))
        }

        val totalPackets = rangeSales.sumOf { it.totalPackets }
        val totalWeight = rangeSales.sumOf { it.totalWeightGrams }
        val totalSalesVal = rangeSales.sumOf { it.netSaleAmountPaise }
        val totalDiscounts = rangeSales.sumOf { it.discountPaise }
        val totalReturns = rangeReturns.sumOf { it.amountPaise }
        val totalCogs = rangeSales.sumOf { it.cogsPaise }
        val totalReceived = rangeReceipts.sumOf { it.amountPaise }
        val avgRatePerKg = if (totalWeight > 0L) {
            BigDecimal(totalSalesVal).multiply(BigDecimal(1000))
                .divide(BigDecimal(totalWeight), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L
        val grossProfitContrib = (totalSalesVal - totalReturns) - totalCogs

        val oldestPending = if (running > 0L) rangeSales.minByOrNull { it.dateMillis }?.dateMillis else null
        val lastReceipt = allReceipts.filter { it.dateMillis <= endMillis }.maxByOrNull { it.dateMillis }?.dateMillis

        return RetailerSummary(
            retailer = retailer,
            saleCount = rangeSales.size,
            totalPacketsSold = totalPackets,
            totalWeightSoldGrams = totalWeight,
            totalSalesValuePaise = totalSalesVal,
            totalDiscountsPaise = totalDiscounts,
            totalReturnsPaise = totalReturns,
            avgSellingRatePerKgPaise = avgRatePerKg,
            totalReceivedPaise = totalReceived,
            currentReceivablePaise = running,
            grossProfitContributionPaise = grossProfitContrib,
            oldestPendingDateMillis = oldestPending,
            lastReceiptDateMillis = lastReceipt,
            ledgerRows = rows
        )
    }

    fun computeCashBankEstimate(
        business: Business,
        payments: List<PaymentRecord>,
        expenses: List<ExpenseRecord>,
        cashFlows: List<CashFlowRecord>,
        upToMillis: Long = Long.MAX_VALUE
    ): CashBankEstimate {
        var cashReceived = 0L
        var cashPaid = 0L
        var bankReceived = 0L
        var bankPaid = 0L
        var capitalIn = 0L
        var withdrawals = 0L
        var cashBal = business.openingCashPaise
        var bankBal = business.openingBankPaise

        for (p in payments.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }) {
            val isCash = PaymentMode.fromRaw(p.mode) == PaymentMode.CASH
            if (PaymentDirection.fromRaw(p.direction) == PaymentDirection.RETAILER_RECEIPT) {
                if (isCash) { cashReceived += p.amountPaise; cashBal += p.amountPaise }
                else { bankReceived += p.amountPaise; bankBal += p.amountPaise }
            } else {
                if (isCash) { cashPaid += p.amountPaise; cashBal -= p.amountPaise }
                else { bankPaid += p.amountPaise; bankBal -= p.amountPaise }
            }
        }
        for (e in expenses.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis && !it.includedInBatchCost }) {
            val isCash = PaymentMode.fromRaw(e.mode) == PaymentMode.CASH
            if (isCash) { cashPaid += e.amountPaise; cashBal -= e.amountPaise }
            else { bankPaid += e.amountPaise; bankBal -= e.amountPaise }
        }
        for (cf in cashFlows.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }) {
            when (CashFlowType.fromRaw(cf.flowType)) {
                CashFlowType.CAPITAL_IN -> {
                    capitalIn += cf.amountPaise
                    if (cf.account == "CASH") cashBal += cf.amountPaise else bankBal += cf.amountPaise
                }
                CashFlowType.OWNER_WITHDRAWAL -> {
                    withdrawals += cf.amountPaise
                    if (cf.account == "CASH") cashBal -= cf.amountPaise else bankBal -= cf.amountPaise
                }
                CashFlowType.CASH_TO_BANK -> {
                    cashBal -= cf.amountPaise
                    bankBal += cf.amountPaise
                }
                CashFlowType.BANK_TO_CASH -> {
                    bankBal -= cf.amountPaise
                    cashBal += cf.amountPaise
                }
            }
        }

        return CashBankEstimate(
            cashBalancePaise = cashBal,
            bankBalancePaise = bankBal,
            cashReceivedPaise = cashReceived,
            cashPaidPaise = cashPaid,
            bankReceivedPaise = bankReceived,
            bankPaidPaise = bankPaid,
            ownerCapitalInPaise = capitalIn,
            ownerWithdrawalsPaise = withdrawals
        )
    }

    fun computeHomeDashboard(
        business: Business,
        suppliers: List<PartyRecord>,
        retailers: List<PartyRecord>,
        products: List<ProductRecord>,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        payments: List<PaymentRecord>,
        expenses: List<ExpenseRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): HomeDashboardMetrics {
        val todayStart = Formatters.startOfTodayMillis(nowMillis)
        val todayEnd = Formatters.endOfDayMillis(nowMillis)

        val todaySalesList = sales.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in todayStart..todayEnd }
        val todayPurchasesList = purchases.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in todayStart..todayEnd }
        val todayExpensesList = expenses.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                !it.includedInBatchCost &&
                it.dateMillis in todayStart..todayEnd
        }

        val todaySales = todaySalesList.sumOf { it.netSaleAmountPaise }
        val todayPurchases = todayPurchasesList.sumOf { it.finalAmountPaise }
        val todayCogs = todaySalesList.sumOf { it.cogsPaise }
        val todayExpenses = todayExpensesList.sumOf { it.amountPaise }

        val totalPayable = suppliers.sumOf {
            maxOf(0L, computeSupplierSummary(it, purchases, payments, returns).currentPayablePaise)
        }
        val totalReceivable = retailers.sumOf {
            maxOf(0L, computeRetailerSummary(it, sales, payments, returns).currentReceivablePaise)
        }

        val rawStock = computeRawStockSummary(business, purchases, packingBatches, returns, movements)
        val finishedStock = computeFinishedStockList(products, packingBatches, sales, returns, movements)

        return HomeDashboardMetrics(
            todaySalesPaise = todaySales,
            todayPurchasesPaise = todayPurchases,
            totalReceivableFromRetailersPaise = totalReceivable,
            totalPayableToSuppliersPaise = totalPayable,
            availableRawGrams = rawStock.availableGrams,
            availableFinishedPackets = finishedStock.sumOf { it.availablePackets },
            availableFinishedGrams = finishedStock.sumOf { it.availableWeightGrams },
            todayProfitEstimatePaise = todaySales - todayCogs - todayExpenses,
            todayCogsPaise = todayCogs,
            todayExpensesPaise = todayExpenses
        )
    }

    /**
     * Generates the complete Season-End Final Report (Sections A through K) for any date range.
     */
    fun generateSeasonReport(
        business: Business,
        suppliers: List<PartyRecord>,
        retailers: List<PartyRecord>,
        products: List<ProductRecord>,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        payments: List<PaymentRecord>,
        expenses: List<ExpenseRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        cashFlows: List<CashFlowRecord>,
        startDateMillis: Long,
        endDateMillis: Long
    ): SeasonFinalReport {
        val rangeStart = Formatters.startOfTodayMillis(startDateMillis)
        val rangeEnd = Formatters.endOfDayMillis(endDateMillis)

        val rangePurchases = purchases.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeBatches = packingBatches.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeSales = sales.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangePayments = payments.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeExpenses = expenses.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeReturns = returns.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }

        val supplierSummaries = suppliers.map { computeSupplierSummary(it, purchases, payments, returns, rangeStart, rangeEnd) }
        val retailerSummaries = retailers.map { computeRetailerSummary(it, sales, payments, returns, rangeStart, rangeEnd) }

        val closingRaw = computeRawStockSummary(business, purchases, packingBatches, returns, movements, rangeEnd)
        val closingFinished = computeFinishedStockList(products, packingBatches, sales, returns, movements, rangeEnd)

        // Purchase metrics (Section D)
        val totalRawPurchased = rangePurchases.sumOf { it.acceptedGrams }
        val totalPurchaseValue = rangePurchases.sumOf { it.finalAmountPaise }
        val totalPurchaseBasic = rangePurchases.sumOf { it.basicAmountPaise }
        val totalLandedPurchase = rangePurchases.sumOf { it.landedCostPaise }
        val totalPurchaseAddCosts = rangePurchases.sumOf { it.additionalCostPaise }
        val avgPurchaseRate = if (totalRawPurchased > 0L) {
            BigDecimal(totalPurchaseBasic).multiply(BigDecimal(1000))
                .divide(BigDecimal(totalRawPurchased), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L
        val nonZeroRates = rangePurchases.map { it.ratePerKgPaise }.filter { it > 0L }
        val minPurchaseRate = nonZeroRates.minOrNull() ?: 0L
        val maxPurchaseRate = nonZeroRates.maxOrNull() ?: 0L
        val totalPurchaseReturns = rangeReturns.filter { ReturnType.fromRaw(it.returnType) == ReturnType.PURCHASE_RETURN }.sumOf { it.amountPaise }
        val purchasesByMonth = rangePurchases.groupBy { Formatters.formatMonthKey(it.dateMillis) }.map { (month, list) ->
            MonthlyBreakdown(month, list.sumOf { it.acceptedGrams }, 0L, list.sumOf { it.finalAmountPaise })
        }

        // Packing metrics (Section E)
        val totalRawPacked = rangeBatches.sumOf { it.rawConsumedGrams }
        val totalPacketsProduced = rangeBatches.sumOf { it.packetsProduced }
        val totalFinishedProducedGrams = rangeBatches.sumOf { it.finishedNetGrams }
        val totalPackagingCost = rangeBatches.sumOf { it.packagingCostPaise }
        val totalLabourPackingCost = rangeBatches.sumOf { it.labourCostPaise + it.otherPackingCostPaise }
        val totalProcessLossGrams = rangeBatches.sumOf { maxOf(0L, it.wastageGrams) }
        val packingYield = if (totalRawPacked > 0L) (totalFinishedProducedGrams.toDouble() * 100.0) / totalRawPacked.toDouble() else 0.0
        val avgPackingCostPerPkt = if (totalPacketsProduced > 0L) {
            BigDecimal(totalPackagingCost + totalLabourPackingCost).divide(BigDecimal(totalPacketsProduced), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L
        val packingByProduct = rangeBatches.groupBy { it.productId }.map { (pid, list) ->
            val first = list.first()
            PackingProductBreakdown(
                productId = pid,
                productName = first.productName,
                packetWeightGrams = first.packetWeightGrams,
                packetsProduced = list.sumOf { it.packetsProduced },
                finishedGrams = list.sumOf { it.finishedNetGrams },
                totalCostPaise = list.sumOf { it.totalBatchCostPaise }
            )
        }.sortedByDescending { it.packetsProduced }

        // Sales metrics (Section F)
        val totalPacketsSold = rangeSales.sumOf { it.totalPackets }
        val totalWeightSold = rangeSales.sumOf { it.totalWeightGrams }
        val totalGrossSales = rangeSales.sumOf { it.grossAmountPaise }
        val totalSalesDiscounts = rangeSales.sumOf { it.discountPaise }
        val totalSalesTax = rangeSales.sumOf { it.taxPaise }
        val totalSalesReturns = rangeReturns.filter { ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN }.sumOf { it.amountPaise }
        val totalNetSales = rangeSales.sumOf { it.netSaleAmountPaise } - totalSalesReturns
        val avgSellingRatePerKg = if (totalWeightSold > 0L) {
            BigDecimal(maxOf(0L, totalNetSales)).multiply(BigDecimal(1000))
                .divide(BigDecimal(totalWeightSold), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        val allSaleItems = rangeSales.flatMap { it.items }
        val salesByProduct = allSaleItems.groupBy { it.productId }.map { (pid, list) ->
            val first = list.first()
            val pkts = list.sumOf { it.packets }
            val wt = list.sumOf { it.packets * it.packetWeightGrams }
            val salesVal = list.sumOf { it.lineTotalPaise }
            val cogs = list.sumOf { it.lineCogsPaise }
            val margin = salesVal - cogs
            val pct = if (salesVal > 0L) (margin.toDouble() * 100.0) / salesVal.toDouble() else 0.0
            ProductSalesBreakdown(pid, first.productName, first.packetWeightGrams, pkts, wt, salesVal, cogs, margin, pct)
        }.sortedByDescending { it.salesValuePaise }

        val salesByMonth = rangeSales.groupBy { Formatters.formatMonthKey(it.dateMillis) }.map { (month, list) ->
            MonthlyBreakdown(month, list.sumOf { it.totalWeightGrams }, list.sumOf { it.totalPackets }, list.sumOf { it.netSaleAmountPaise })
        }

        // Payments
        val totalRetailerReceipts = rangePayments
            .filter { PaymentDirection.fromRaw(it.direction) == PaymentDirection.RETAILER_RECEIPT }
            .sumOf { it.amountPaise }
        val totalSupplierPayments = rangePayments
            .filter { PaymentDirection.fromRaw(it.direction) == PaymentDirection.SUPPLIER_PAYMENT }
            .sumOf { it.amountPaise }

        // Expenses (Section H) - NEVER double-count expenses already embedded in purchase/packing batch costs!
        val relevantExpenses = rangeExpenses.filter { !it.includedInBatchCost }
        val directPurchaseExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.DIRECT_PURCHASE }.sumOf { it.amountPaise }
        val packingExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.PACKING }.sumOf { it.amountPaise }
        val sellingDistExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.SELLING_DISTRIBUTION }.sumOf { it.amountPaise }
        val operatingExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.OPERATING }.sumOf { it.amountPaise }
        val otherExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.OTHER }.sumOf { it.amountPaise }
        val totalRelevantExpenses = relevantExpenses.sumOf { it.amountPaise }

        val expenseBreakdowns = rangeExpenses.groupBy { Pair(it.category, it.includedInBatchCost) }.map { (key, list) ->
            val amt = list.sumOf { it.amountPaise }
            val pct = if (!key.second && totalRelevantExpenses > 0L) (amt.toDouble() * 100.0) / totalRelevantExpenses.toDouble() else 0.0
            ExpenseCategoryBreakdown(
                category = key.first,
                bucket = ExpenseBucket.fromRaw(list.first().costBucket),
                amountPaise = amt,
                percentOfRelevant = pct,
                excludedAlreadyInCost = key.second
            )
        }.sortedByDescending { it.amountPaise }

        // Profitability (Section I)
        val totalCogs = rangeSales.sumOf { it.cogsPaise }
        val grossProfit = totalNetSales - totalCogs
        val grossMarginPct = if (totalNetSales > 0L) (grossProfit.toDouble() * 100.0) / totalNetSales.toDouble() else 0.0
        val netProfit = grossProfit - totalRelevantExpenses
        val netMarginPct = if (totalNetSales > 0L) (netProfit.toDouble() * 100.0) / totalNetSales.toDouble() else 0.0
        val cashBank = computeCashBankEstimate(business, payments, expenses, cashFlows, rangeEnd)

        // Pending (Section J)
        val pendingSuppliers = supplierSummaries.filter { it.currentPayablePaise > 0L }.sortedByDescending { it.currentPayablePaise }
        val pendingRetailers = retailerSummaries.filter { it.currentReceivablePaise > 0L }.sortedByDescending { it.currentReceivablePaise }

        // Warnings & Factual Observations (Section K)
        val warnings = mutableListOf<ReportWarning>()
        val overdueCutoff = rangeEnd - (business.overdueDaysThreshold * 86_400_000L)

        pendingRetailers.filter { (it.oldestPendingDateMillis ?: Long.MAX_VALUE) < overdueCutoff }.forEach { r ->
            warnings.add(
                ReportWarning(
                    "HIGH",
                    "OVERDUE_RETAILER",
                    "Overdue collection: ${r.retailer.name}",
                    "Pending ${Formatters.formatRupees(r.currentReceivablePaise)} since ${Formatters.formatShortDate(r.oldestPendingDateMillis ?: 0L)}"
                )
            )
        }
        pendingSuppliers.filter { it.currentPayablePaise >= 5_000_000L }.forEach { s ->
            warnings.add(
                ReportWarning(
                    "MEDIUM",
                    "HIGH_SUPPLIER_PAYABLE",
                    "Large payable: ${s.supplier.name}",
                    "Outstanding ${Formatters.formatRupees(s.currentPayablePaise)}"
                )
            )
        }
        rangePurchases.filter { it.ratePerKgPaise <= 0L }.forEach { p ->
            warnings.add(ReportWarning("HIGH", "MISSING_RATE", "Zero purchase rate (${p.supplierName})", "Bill on ${Formatters.formatShortDate(p.dateMillis)} has ₹0 rate"))
        }
        rangeBatches.filter { it.wastageGrams < 0L || (it.rawConsumedGrams > 0L && (it.wastageGrams.toDouble() / it.rawConsumedGrams) > 0.15) }.forEach { b ->
            warnings.add(
                ReportWarning(
                    "MEDIUM",
                    "UNUSUAL_PACKING_LOSS",
                    "Unusual packing loss: ${b.batchCode.ifBlank { b.productName }}",
                    "Raw ${Formatters.formatWeight(b.rawConsumedGrams)} → Finished ${Formatters.formatWeight(b.finishedNetGrams)} (Diff ${Formatters.formatWeight(b.wastageGrams)})"
                )
            )
        }
        val negativeOverrides = rangeSales.filter { it.negativeStockOverride }
        if (negativeOverrides.isNotEmpty()) {
            warnings.add(
                ReportWarning(
                    "HIGH",
                    "NEGATIVE_STOCK_OVERRIDE",
                    "${negativeOverrides.size} sale(s) used negative stock override",
                    "Review finished stock counts and packing entries for reconciliation."
                )
            )
        }
        val unallocatedPayments = rangePayments.filter { it.amountPaise > it.allocatedAmountPaise }
        if (unallocatedPayments.isNotEmpty()) {
            val unallocSum = unallocatedPayments.sumOf { it.amountPaise - it.allocatedAmountPaise }
            warnings.add(
                ReportWarning(
                    "INFO",
                    "UNALLOCATED_PAYMENTS",
                    "${unallocatedPayments.size} payment(s) partially or fully unallocated",
                    "Total unallocated amount: ${Formatters.formatRupees(unallocSum)}"
                )
            )
        }
        salesByProduct.filter { it.salesValuePaise > 0L && it.marginPercent < 5.0 }.forEach { prod ->
            warnings.add(
                ReportWarning(
                    if (prod.grossMarginPaise < 0L) "HIGH" else "MEDIUM",
                    "LOW_MARGIN_PRODUCT",
                    "Low/Negative margin: ${prod.productName}",
                    "Margin ${Formatters.formatRupees(prod.grossMarginPaise)} (${Formatters.formatPercent(prod.marginPercent)})"
                )
            )
        }
        if (minPurchaseRate > 0L && maxPurchaseRate > 0L && maxPurchaseRate > minPurchaseRate * 1.25) {
            warnings.add(
                ReportWarning(
                    "INFO",
                    "PRICE_SWING",
                    "Wide purchase rate spread recorded",
                    "Rates ranged from ${Formatters.formatRupees(minPurchaseRate)}/kg to ${Formatters.formatRupees(maxPurchaseRate)}/kg."
                )
            )
        }

        return SeasonFinalReport(
            startDateMillis = rangeStart,
            endDateMillis = rangeEnd,
            costingMethod = CostingMethod.fromRaw(business.costingMethod),
            totalSuppliers = suppliers.count { it.active },
            totalRetailers = retailers.count { it.active },
            totalRawPurchasedGrams = totalRawPurchased,
            totalRawPackedGrams = totalRawPacked,
            totalFinishedWeightSoldGrams = totalWeightSold,
            totalGrossSalesPaise = totalGrossSales,
            totalSalesReturnsPaise = totalSalesReturns,
            totalSalesDiscountsPaise = totalSalesDiscounts,
            totalSalesTaxPaise = totalSalesTax,
            totalNetSalesPaise = totalNetSales,
            totalPurchaseValuePaise = totalPurchaseValue,
            totalLandedPurchaseCostPaise = totalLandedPurchase,
            totalRetailerReceiptsPaise = totalRetailerReceipts,
            totalSupplierPaymentsPaise = totalSupplierPayments,
            totalOutstandingReceivablesPaise = pendingRetailers.sumOf { it.currentReceivablePaise },
            totalOutstandingPayablesPaise = pendingSuppliers.sumOf { it.currentPayablePaise },
            closingRawStock = closingRaw,
            closingFinishedStock = closingFinished,
            totalClosingFinishedPackets = closingFinished.sumOf { it.availablePackets },
            totalClosingFinishedValuePaise = closingFinished.sumOf { it.valuationPaise },
            supplierSummaries = supplierSummaries,
            retailerSummaries = retailerSummaries,
            avgPurchaseRatePerKgPaise = avgPurchaseRate,
            minPurchaseRatePerKgPaise = minPurchaseRate,
            maxPurchaseRatePerKgPaise = maxPurchaseRate,
            totalPurchaseAdditionalCostsPaise = totalPurchaseAddCosts,
            totalPurchaseReturnsPaise = totalPurchaseReturns,
            purchasesByMonth = purchasesByMonth,
            totalPacketsProduced = totalPacketsProduced,
            totalFinishedProducedGrams = totalFinishedProducedGrams,
            totalPackagingCostPaise = totalPackagingCost,
            totalLabourPackingCostPaise = totalLabourPackingCost,
            avgPackingCostPerPacketPaise = avgPackingCostPerPkt,
            totalProcessLossGrams = totalProcessLossGrams,
            packingYieldPercent = packingYield,
            packingByProduct = packingByProduct,
            totalPacketsSold = totalPacketsSold,
            avgSellingRatePerKgPaise = avgSellingRatePerKg,
            salesByProduct = salesByProduct,
            salesByMonth = salesByMonth,
            expenseBreakdowns = expenseBreakdowns,
            directPurchaseExpensesPaise = directPurchaseExp,
            packingExpensesPaise = packingExp,
            sellingDistributionExpensesPaise = sellingDistExp,
            operatingExpensesPaise = operatingExp,
            otherExpensesPaise = otherExp,
            totalRelevantExpensesPaise = totalRelevantExpenses,
            cogsPaise = totalCogs,
            grossProfitPaise = grossProfit,
            grossMarginPercent = grossMarginPct,
            netProfitBeforeTaxPaise = netProfit,
            netMarginPercent = netMarginPct,
            cashCollectedInPeriodPaise = totalRetailerReceipts,
            cashBankEstimate = cashBank,
            pendingSuppliers = pendingSuppliers,
            pendingRetailers = pendingRetailers,
            overdueDaysThreshold = business.overdueDaysThreshold,
            warnings = warnings
        )
    }
}
