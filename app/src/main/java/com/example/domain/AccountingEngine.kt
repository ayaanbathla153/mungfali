package com.example.domain

import com.example.model.*
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Deterministic, paise-exact and gram-exact financial accounting engine for Mungfali Khata.
 *
 * Key Accounting Invariants:
 * 1. P&L Expense Deduplication: Expenses marked includedInBatchCost=true are excluded from P&L
 *    operating expenses so costs embedded in purchases/packing are never double-counted.
 * 2. Cash/Bank Accuracy: Every actual posted PaymentRecord and ExpensePaymentRecord affects
 *    its explicit account (CASH, BANK, or OTHER) regardless of includedInBatchCost. Unpaid
 *    expenses never reduce cash/bank; partially paid expenses reduce cash/bank only by actual
 *    posted ExpensePaymentRecord outflows.
 * 3. Capital, Withdrawals & Cash<->Bank Transfers: Affect cash/bank balances with ZERO P&L effect.
 * 4. Dual Revenue Streams: Raw mungfali direct trading and packed product sales are tracked
 *    separately (revenue, returns, FIFO COGS, gross margin) and combined cleanly.
 */
object AccountingEngine {

    fun calculatePurchase(
        grossGrams: Long,
        deductionGrams: Long,
        rateInputPaise: Long,
        rateBasis: RateBasis,
        additionalCostPaise: Long,
        discountPaise: Long,
        paidNowPaise: Long,
        additionalCostPaidSeparately: Boolean = false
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
        // If transport/loading is paid separately (e.g., to a third-party transporter), supplier payable excludes it,
        // while landed inventory cost ALWAYS includes it for accurate raw stock valuation.
        val finalAmountPaise = if (additionalCostPaidSeparately) {
            maxOf(0L, basicAmountPaise - safeDiscount)
        } else {
            maxOf(0L, basicAmountPaise + safeAdditional - safeDiscount)
        }
        val landedCostPaise = maxOf(0L, basicAmountPaise + safeAdditional - safeDiscount)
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
            additionalCostPaidSeparately = additionalCostPaidSeparately,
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
            saleType = SaleType.PACKED,
            rawQuantityGrams = 0L,
            rawRatePerKgPaise = 0L,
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

    fun calculateRawSale(
        rawQuantityGrams: Long,
        rateInputPaise: Long,
        rateBasis: RateBasis,
        discountPaise: Long,
        deliveryChargePaise: Long,
        gstEnabled: Boolean,
        gstBasisPoints: Long,
        receivedNowPaise: Long
    ): SaleCalcResult {
        val safeGrams = maxOf(0L, rawQuantityGrams)
        val ratePerKgPaise = when (rateBasis) {
            RateBasis.PER_KG -> maxOf(0L, rateInputPaise)
            RateBasis.PER_QUINTAL -> BigDecimal(maxOf(0L, rateInputPaise))
                .divide(BigDecimal(100), 0, RoundingMode.HALF_UP)
                .longValueExact()
        }
        val grossAmountPaise = BigDecimal(safeGrams)
            .multiply(BigDecimal(ratePerKgPaise))
            .divide(BigDecimal(1000), 0, RoundingMode.HALF_UP)
            .longValueExact()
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
            saleType = SaleType.RAW,
            rawQuantityGrams = safeGrams,
            rawRatePerKgPaise = ratePerKgPaise,
            totalPackets = 0L,
            totalWeightGrams = safeGrams,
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
     * Backward-compatible single-variant packing estimation wrapper.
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
        selectedLotPurchaseId: String? = null,
        sales: List<SaleRecord> = emptyList()
    ): PackingCalcResult {
        return estimateSmartPackingBatch(
            business = business,
            purchases = purchases,
            packingBatches = packingBatches,
            sales = sales,
            returns = returns,
            movements = movements,
            grossIssuedRawGrams = rawConsumedGrams,
            recoverableUnusedRawGrams = 0L,
            spillageLossGrams = 0L,
            otherLossGrams = 0L,
            variantInputs = listOf(
                PackingVariantInput(
                    product = product,
                    packetsProduced = packetsProduced,
                    defectivePackets = 0L,
                    packagingCostOverridePaise = packagingCostPaise
                )
            ),
            actualFinishedGramsOverride = actualFinishedGrams,
            labourCostPaise = labourCostPaise,
            otherPackingCostPaise = otherPackingCostPaise,
            selectedLotPurchaseId = selectedLotPurchaseId
        )
    }

    /**
     * Smart Multi-Variant Packing Batch calculation:
     * - Deducts recoverable unused raw material returned to raw stock from gross issued raw.
     * - Auto-calculates expected raw grams across all output variants.
     * - Tracks spillage loss, other loss, defective packets, and unexplained variance.
     * - Allocates raw material + labour + other packing costs proportionally across output variants by finished weight,
     *   plus each variant's specific packaging material cost.
     */
    fun estimateSmartPackingBatch(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        grossIssuedRawGrams: Long,
        recoverableUnusedRawGrams: Long,
        spillageLossGrams: Long,
        otherLossGrams: Long,
        variantInputs: List<PackingVariantInput>,
        actualFinishedGramsOverride: Long? = null,
        labourCostPaise: Long,
        otherPackingCostPaise: Long,
        selectedLotPurchaseId: String? = null,
        useBatchRawCostOverride: Boolean = false,
        rawVariantId: String? = null,
        rawVariant: RawMaterialVariantRecord? = null
    ): PackingCalcResult {
        val validInputs = variantInputs.filter { it.packetsProduced > 0L || it.defectivePackets > 0L }
        val safeGrossIssued = maxOf(0L, grossIssuedRawGrams)
        val safeRecoverable = recoverableUnusedRawGrams.coerceIn(0L, safeGrossIssued)
        val netRawConsumed = maxOf(0L, safeGrossIssued - safeRecoverable)
        val safeSpillage = maxOf(0L, spillageLossGrams)
        val safeOtherLoss = maxOf(0L, otherLossGrams)

        val expectedRaw = validInputs.sumOf { maxOf(0L, it.packetsProduced) * maxOf(0L, it.product.packetWeightGrams) }
        val finishedNet = actualFinishedGramsOverride?.takeIf { it > 0L } ?: expectedRaw
        val totalGoodPackets = validInputs.sumOf { maxOf(0L, it.packetsProduced) }
        val totalDefectivePackets = validInputs.sumOf { maxOf(0L, it.defectivePackets) }

        val extraRawUsage = maxOf(0L, netRawConsumed - expectedRaw)
        val wastage = netRawConsumed - finishedNet
        val variance = netRawConsumed - finishedNet - safeSpillage - safeOtherLoss
        val yieldPct = if (netRawConsumed > 0L) (finishedNet.toDouble() * 100.0) / netRawConsumed.toDouble() else 0.0

        val rawLayers = InventoryCostingEngine.buildRemainingRawLayers(
            business = business,
            purchases = purchases,
            packingBatches = packingBatches,
            sales = sales,
            returns = returns,
            movements = movements,
            rawVariantId = rawVariantId,
            rawVariant = rawVariant
        )
        val method = CostingMethod.fromRaw(business.costingMethod)
        val fifoRawMaterialCostPaise = InventoryCostingEngine.consumeRawCost(
            layers = rawLayers,
            consumeGrams = netRawConsumed,
            method = method,
            preferredLotId = selectedLotPurchaseId
        )

        val variantRawRates = validInputs.map { inp ->
            maxOf(0L, inp.rawMaterialCostPerPacketPaise ?: inp.product.defaultRawMaterialCostPerPacketPaise)
        }
        val variantRawCosts = validInputs.mapIndexed { idx, inp ->
            maxOf(0L, inp.packetsProduced) * variantRawRates[idx]
        }
        val overrideRawTotal = variantRawCosts.sum()
        val effectiveRawOverride = useBatchRawCostOverride || (fifoRawMaterialCostPaise <= 0L && overrideRawTotal > 0L)
        val rawMaterialCostPaise = if (effectiveRawOverride) overrideRawTotal else fifoRawMaterialCostPaise

        val safeLabour = maxOf(0L, labourCostPaise)
        val safeOtherPack = maxOf(0L, otherPackingCostPaise)

        val variantPkgRates = validInputs.map { inp ->
            inp.packagingCostPerPacketPaise ?: maxOf(0L, inp.product.packagingCostPerPacketPaise)
        }
        val variantPackagingCosts = validInputs.mapIndexed { idx, inp ->
            inp.packagingCostOverridePaise ?: (maxOf(0L, inp.packetsProduced) * variantPkgRates[idx])
        }
        val variantLabourRates = validInputs.map { maxOf(0L, it.labourCostPerPacketPaise) }
        val variantLabourCosts = validInputs.mapIndexed { idx, inp ->
            maxOf(0L, inp.packetsProduced) * variantLabourRates[idx]
        }
        val totalPackagingCost = variantPackagingCosts.sum()
        val totalVariantLabour = variantLabourCosts.sum()
        val effectiveLabour = if (safeLabour > 0L) safeLabour else totalVariantLabour
        val totalSharedPool = rawMaterialCostPaise + (if (safeLabour > 0L) safeLabour else 0L) + safeOtherPack
        val totalBatchCost = totalSharedPool + totalPackagingCost + (if (safeLabour > 0L) 0L else totalVariantLabour)

        val totalVariantGoodWeight = validInputs.sumOf { maxOf(0L, it.packetsProduced) * maxOf(0L, it.product.packetWeightGrams) }
        var remainingRawCost = rawMaterialCostPaise
        var remainingSharedCost = totalSharedPool

        val variantLines = validInputs.mapIndexed { idx, inp ->
            val wt = maxOf(0L, inp.packetsProduced) * maxOf(0L, inp.product.packetWeightGrams)
            val pkgCost = variantPackagingCosts[idx]
            val vLabourCost = if (safeLabour > 0L) 0L else variantLabourCosts[idx]
            val isLast = idx == validInputs.lastIndex
            val allocRaw = if (effectiveRawOverride) {
                variantRawCosts[idx]
            } else if (totalVariantGoodWeight <= 0L) {
                0L
            } else if (isLast) {
                remainingRawCost
            } else {
                val share = BigDecimal(rawMaterialCostPaise).multiply(BigDecimal(wt))
                    .divide(BigDecimal(totalVariantGoodWeight), 0, RoundingMode.HALF_UP).longValueExact()
                remainingRawCost -= share
                share
            }
            val allocShared = if (effectiveRawOverride) {
                val nonRawShared = totalSharedPool - rawMaterialCostPaise
                val shareNonRaw = if (totalVariantGoodWeight <= 0L) 0L else BigDecimal(nonRawShared).multiply(BigDecimal(wt))
                    .divide(BigDecimal(totalVariantGoodWeight), 0, RoundingMode.HALF_UP).longValueExact()
                allocRaw + shareNonRaw
            } else if (totalVariantGoodWeight <= 0L) {
                0L
            } else if (isLast) {
                remainingSharedCost
            } else {
                val share = BigDecimal(totalSharedPool).multiply(BigDecimal(wt))
                    .divide(BigDecimal(totalVariantGoodWeight), 0, RoundingMode.HALF_UP).longValueExact()
                remainingSharedCost -= share
                share
            }
            val allocTotal = allocShared + pkgCost + vLabourCost
            val unitCost = if (inp.packetsProduced > 0L) {
                BigDecimal(allocTotal).divide(BigDecimal(inp.packetsProduced), 0, RoundingMode.HALF_UP).longValueExact()
            } else 0L
            PackingVariantLine(
                productId = inp.product.id,
                productName = inp.product.name,
                packetWeightGrams = inp.product.packetWeightGrams,
                packetsProduced = inp.packetsProduced,
                defectivePackets = 0L,
                expectedRawGrams = wt,
                rawMaterialCostPerPacketPaise = if (effectiveRawOverride) {
                    variantRawRates[idx]
                } else if (inp.packetsProduced > 0L) {
                    BigDecimal(allocRaw).divide(BigDecimal(inp.packetsProduced), 0, RoundingMode.HALF_UP).longValueExact()
                } else 0L,
                packagingCostPaise = pkgCost,
                packagingCostPerPacketPaise = variantPkgRates[idx],
                labourCostPerPacketPaise = if (safeLabour > 0L) 0L else variantLabourRates[idx],
                labourCostPaise = vLabourCost,
                allocatedRawCostPaise = allocRaw,
                allocatedTotalCostPaise = allocTotal,
                costPerPacketPaise = unitCost
            )
        }

        val avgCostPerPacket = if (totalGoodPackets > 0L) {
            BigDecimal(totalBatchCost).divide(BigDecimal(totalGoodPackets), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        val varianceThresholdGrams = maxOf(500L, (netRawConsumed * 2L) / 100L) // >2% or >500g unexplained variance
        val requiresReason = abs(variance) > varianceThresholdGrams

        val warning = when {
            wastage < 0L -> "Finished weight (${Formatters.formatWeight(finishedNet)}) exceeds net raw consumed (${Formatters.formatWeight(netRawConsumed)}). Verify weights."
            netRawConsumed > 0L && (wastage.toDouble() / netRawConsumed.toDouble()) > 0.15 ->
                "High process loss (${Formatters.formatPercent((wastage.toDouble() * 100.0) / netRawConsumed)}). Confirm before saving."
            requiresReason -> "Unexplained raw weight variance of ${Formatters.formatWeight(variance)}. Please enter a variance reason."
            else -> null
        }

        return PackingCalcResult(
            grossIssuedRawGrams = safeGrossIssued,
            recoverableUnusedRawGrams = safeRecoverable,
            rawConsumedGrams = netRawConsumed,
            expectedRawGrams = expectedRaw,
            extraRawUsageGrams = extraRawUsage,
            expectedFinishedGrams = expectedRaw,
            finishedNetGrams = finishedNet,
            spillageLossGrams = safeSpillage,
            otherLossGrams = safeOtherLoss,
            wastageGrams = wastage,
            varianceGrams = variance,
            defectivePacketsTotal = 0L,
            yieldPercent = yieldPct,
            rawMaterialCostPaise = rawMaterialCostPaise,
            packagingCostPaise = totalPackagingCost,
            labourCostPaise = effectiveLabour,
            otherPackingCostPaise = safeOtherPack,
            totalBatchCostPaise = totalBatchCost,
            costPerPacketPaise = avgCostPerPacket,
            variants = variantLines,
            rawCostOverridden = useBatchRawCostOverride,
            wastageWarning = warning,
            requiresVarianceReason = requiresReason
        )
    }

    /**
     * Estimates FIFO COGS for proposed packed sale line items.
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
        val layersByProduct = InventoryCostingEngine.buildRemainingFinishedLayers(
            products = products,
            packingBatches = packingBatches,
            sales = sales,
            returns = returns,
            movements = movements,
            costingMethod = method
        )
        return proposedItems.map { item ->
            val layers = layersByProduct[item.productId]?.map { it.copy() }?.toMutableList() ?: mutableListOf()
            val cogs = InventoryCostingEngine.consumeFinishedCost(layers, item.packets, method)
            item.copy(
                lineTotalPaise = item.packets * item.ratePerPacketPaise,
                lineCogsPaise = cogs
            )
        }
    }

    /**
     * Estimates FIFO COGS for a proposed direct Raw Mungfali sale.
     */
    fun estimateRawSaleCogs(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        rawQuantityGrams: Long,
        rawVariantId: String? = null,
        rawVariant: RawMaterialVariantRecord? = null
    ): Long {
        if (rawQuantityGrams <= 0L) return 0L
        val method = CostingMethod.fromRaw(business.costingMethod)
        val layers = InventoryCostingEngine.buildRemainingRawLayers(
            business = business,
            purchases = purchases,
            packingBatches = packingBatches,
            sales = sales,
            returns = returns,
            movements = movements,
            rawVariantId = rawVariantId,
            rawVariant = rawVariant
        )
        return InventoryCostingEngine.consumeRawCost(layers, rawQuantityGrams, method, null)
    }

    fun resolveRawVariants(
        business: Business,
        rawVariants: List<RawMaterialVariantRecord>
    ): List<RawMaterialVariantRecord> {
        val hasDefault = rawVariants.any { it.isDefault || it.id == RawMaterialVariantRecord.DEFAULT_VARIANT_ID }
        return if (hasDefault) {
            rawVariants
        } else {
            val defaultVariant = RawMaterialVariantRecord(
                id = RawMaterialVariantRecord.DEFAULT_VARIANT_ID,
                businessId = business.id,
                memberUids = business.memberUids,
                name = "Raw Mungfali (Default)",
                defaultUnit = business.defaultWeightUnit,
                openingStockGrams = business.openingRawStockGrams,
                openingStockValuePaise = business.openingRawStockValuePaise,
                active = true,
                isDefault = true
            )
            listOf(defaultVariant) + rawVariants
        }
    }

    fun computeRawVariantStockList(
        business: Business,
        rawVariants: List<RawMaterialVariantRecord>,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        upToMillis: Long = Long.MAX_VALUE,
        sales: List<SaleRecord> = emptyList()
    ): List<RawVariantStockSummary> {
        return resolveRawVariants(business, rawVariants).map { variant ->
            RawVariantStockSummary(
                variant = variant,
                summary = computeRawStockSummary(
                    business = business,
                    purchases = purchases,
                    packingBatches = packingBatches,
                    returns = returns,
                    movements = movements,
                    upToMillis = upToMillis,
                    sales = sales,
                    rawVariantId = variant.id,
                    rawVariant = variant
                )
            )
        }
    }

    fun computeRawStockSummary(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        upToMillis: Long = Long.MAX_VALUE,
        sales: List<SaleRecord> = emptyList(),
        rawVariantId: String? = null,
        rawVariant: RawMaterialVariantRecord? = null
    ): RawStockSummary {
        val targetVariantId = rawVariantId?.let { RawMaterialVariantRecord.normalizeId(it) }
        val validPurchases = purchases.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                it.dateMillis <= upToMillis &&
                (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
        }
        val validBatches = packingBatches.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                it.dateMillis <= upToMillis &&
                (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
        }
        val validRawSales = sales.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                SaleType.fromRaw(it.saleType) == SaleType.RAW &&
                it.dateMillis <= upToMillis &&
                (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
        }
        val validPurchaseReturns = returns.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                ReturnType.fromRaw(it.returnType) == ReturnType.PURCHASE_RETURN &&
                it.dateMillis <= upToMillis &&
                (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
        }
        val validRawSaleReturns = returns.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                ReturnType.fromRaw(it.returnType) == ReturnType.RAW_SALE_RETURN &&
                it.dateMillis <= upToMillis &&
                (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
        }
        val validAdjustments = movements.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                StockType.fromRaw(it.stockType) == StockType.RAW &&
                MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT &&
                it.dateMillis <= upToMillis &&
                (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.productId) == targetVariantId)
        }

        val openingGrams = when {
            targetVariantId == null || targetVariantId == RawMaterialVariantRecord.DEFAULT_VARIANT_ID -> {
                if (rawVariant != null && rawVariant.openingStockGrams > 0L) rawVariant.openingStockGrams
                else business.openingRawStockGrams
            }
            else -> rawVariant?.openingStockGrams ?: 0L
        }

        val purchased = validPurchases.sumOf { it.acceptedGrams }
        val consumedInPacking = validBatches.sumOf { it.rawConsumedGrams }
        val recoverableReturned = validBatches.sumOf { it.recoverableUnusedRawGrams }
        val rawSold = validRawSales.sumOf { it.rawQuantityGrams }
        val rawSaleReturned = validRawSaleReturns.sumOf { it.quantityGrams }
        val purchaseReturned = validPurchaseReturns.sumOf { it.quantityGrams }
        val adjusted = validAdjustments.sumOf { it.quantityGramsDelta }
        val available = openingGrams + purchased - consumedInPacking - rawSold + rawSaleReturned - purchaseReturned + adjusted

        val layers = InventoryCostingEngine.buildRemainingRawLayers(
            business = business,
            purchases = validPurchases,
            packingBatches = validBatches,
            sales = validRawSales,
            returns = validPurchaseReturns + validRawSaleReturns,
            movements = validAdjustments,
            upToMillis = upToMillis,
            rawVariantId = rawVariantId,
            rawVariant = rawVariant
        )
        val valuation = layers.fold(BigDecimal.ZERO) { acc, l ->
            if (l.remainingGrams > 0L) acc.add(l.costPerGramPaise.multiply(BigDecimal(l.remainingGrams))) else acc
        }.setScale(0, RoundingMode.HALF_UP).longValueExact()

        val avgCostPerKg = if (available > 0L) {
            BigDecimal(valuation).multiply(BigDecimal(1000))
                .divide(BigDecimal(available), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        return RawStockSummary(
            openingGrams = openingGrams,
            purchasedGrams = purchased,
            consumedInPackingGrams = consumedInPacking,
            rawSoldGrams = rawSold,
            rawSalesReturnsGrams = rawSaleReturned,
            recoverableReturnedGrams = recoverableReturned,
            purchaseReturnsGrams = purchaseReturned,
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
        upToMillis: Long = Long.MAX_VALUE,
        costingMethod: CostingMethod = CostingMethod.FIFO
    ): List<FinishedProductStock> {
        val validBatches = packingBatches.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
        val validPackedSales = sales.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                SaleType.fromRaw(it.saleType) == SaleType.PACKED &&
                it.dateMillis <= upToMillis
        }
        val validReturns = returns.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN &&
                it.dateMillis <= upToMillis
        }
        val validAdjustments = movements.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                StockType.fromRaw(it.stockType) == StockType.FINISHED &&
                MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT &&
                it.dateMillis <= upToMillis
        }

        val layersMap = InventoryCostingEngine.buildRemainingFinishedLayers(
            products = products,
            packingBatches = validBatches,
            sales = validPackedSales,
            returns = validReturns,
            movements = validAdjustments,
            costingMethod = costingMethod,
            upToMillis = upToMillis
        )

        val producedByProduct = mutableMapOf<String, Long>()
        for (b in validBatches) {
            for (v in b.effectiveVariants()) {
                producedByProduct[v.productId] = (producedByProduct[v.productId] ?: 0L) + v.packetsProduced
            }
        }

        return products.map { product ->
            val produced = producedByProduct[product.id] ?: 0L
            val sold = validPackedSales.flatMap { it.items }.filter { it.productId == product.id }.sumOf { it.packets }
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

    /**
     * Resolves exact payment status, paid amount, and outstanding payable for every POSTED expense
     * using the dedicated ExpensePaymentRecord ledger.
     */
    fun computeExpenseSummaries(
        expenses: List<ExpenseRecord>,
        expensePayments: List<ExpensePaymentRecord>,
        upToMillis: Long = Long.MAX_VALUE
    ): List<ExpensePaymentSummary> {
        val postedPaymentsByExpense = expensePayments
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
            .groupBy { it.expenseId }

        return expenses
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
            .map { exp ->
                val linkedPayments = postedPaymentsByExpense[exp.id].orEmpty().sortedBy { it.dateMillis }
                val paidSum = linkedPayments.sumOf { it.amountPaise }
                val explicitStatus = ExpensePaymentStatus.fromRawOrNull(exp.paymentStatus)

                val resolvedStatus = when {
                    paidSum >= exp.amountPaise && exp.amountPaise > 0L -> ExpensePaymentStatus.PAID
                    paidSum > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
                    explicitStatus == ExpensePaymentStatus.UNPAID -> ExpensePaymentStatus.UNPAID
                    explicitStatus == ExpensePaymentStatus.LEGACY_REVIEW || exp.paymentStatus.isBlank() -> ExpensePaymentStatus.LEGACY_REVIEW
                    explicitStatus == ExpensePaymentStatus.PAID -> ExpensePaymentStatus.LEGACY_REVIEW // Marked PAID without ExpensePaymentRecord
                    else -> ExpensePaymentStatus.UNPAID
                }
                val outstanding = maxOf(0L, exp.amountPaise - paidSum)
                ExpensePaymentSummary(
                    expense = exp,
                    paidAmountPaise = paidSum,
                    outstandingAmountPaise = outstanding,
                    resolvedStatus = resolvedStatus,
                    payments = linkedPayments
                )
            }
            .sortedByDescending { it.expense.dateMillis }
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
                (ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN ||
                    ReturnType.fromRaw(it.returnType) == ReturnType.RAW_SALE_RETURN) &&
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
            val label = if (SaleType.fromRaw(s.saleType) == SaleType.RAW) {
                "Raw Sale ${s.invoiceNumber} (${Formatters.formatWeight(s.rawQuantityGrams)})"
            } else {
                "Sale ${s.invoiceNumber} (${s.totalPackets} pkts)"
            }
            events.add(RawEvent(s.id, s.dateMillis, label, s.grandTotalPaise, 0L, "SALE", s.id))
        }
        for (pay in rangeReceipts) {
            events.add(RawEvent(pay.id, pay.dateMillis, "Receipt (${pay.mode.replace('_', ' ')})", 0L, pay.amountPaise, "PAYMENT", pay.id))
        }
        for (ret in rangeReturns) {
            val label = if (ReturnType.fromRaw(ret.returnType) == ReturnType.RAW_SALE_RETURN) {
                "Raw Sale Return (${ret.reason})"
            } else {
                "Sale Return (${ret.reason})"
            }
            events.add(RawEvent(ret.id, ret.dateMillis, label, 0L, ret.amountPaise, "RETURN", ret.id))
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

    /**
     * Exact Cash & Bank Reconciliation:
     * Closing = Opening + actual receipts + capital introduced + transfers received
     *           - actual payments (suppliers + ALL posted expensePayments regardless of includedInBatchCost)
     *           - owner withdrawals - transfers sent.
     *
     * Rules enforced:
     * - Transactions strictly before business.openingBalancesAsOfMillis are excluded to prevent double-counting.
     * - Explicit PaymentAccount classification: CASH -> cash drawer, BANK (UPI/BANK_TRANSFER/CHEQUE) -> bank,
     *   OTHER -> tracked separately in otherAccountReceiptsPaise / otherAccountPaymentsPaise (never silently merged into Bank).
     * - Unpaid expenses have 0 ExpensePaymentRecord entries -> 0 cash/bank reduction.
     * - Partially paid expenses reduce cash/bank ONLY by actual ExpensePaymentRecord amounts.
     * - Legacy ExpenseRecords (blank paymentStatus and no ExpensePaymentRecord) are flagged for review
     *   in legacyUnreviewedExpensesPaise / legacyUnreviewedCount rather than silently guessed.
     */
    fun computeCashBankEstimate(
        business: Business,
        payments: List<PaymentRecord>,
        expenses: List<ExpenseRecord>,
        cashFlows: List<CashFlowRecord>,
        upToMillis: Long = Long.MAX_VALUE,
        expensePayments: List<ExpensePaymentRecord> = emptyList()
    ): CashBankEstimate {
        val cutoff = maxOf(0L, business.openingBalancesAsOfMillis)
        var cashReceived = 0L
        var cashPaid = 0L
        var bankReceived = 0L
        var bankPaid = 0L
        var otherReceived = 0L
        var otherPaid = 0L
        var cashToBank = 0L
        var bankToCash = 0L
        var capitalCash = 0L
        var capitalBank = 0L
        var withdrawalCash = 0L
        var withdrawalBank = 0L

        var cashBal = business.openingCashPaise
        var bankBal = business.openingBankPaise

        // 1. Supplier payments & retailer receipts (all actual party cash/bank movements)
        for (p in payments.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                it.dateMillis >= cutoff &&
                it.dateMillis <= upToMillis
        }) {
            val acc = p.resolvedAccount()
            if (PaymentDirection.fromRaw(p.direction) == PaymentDirection.RETAILER_RECEIPT) {
                when (acc) {
                    PaymentAccount.CASH -> { cashReceived += p.amountPaise; cashBal += p.amountPaise }
                    PaymentAccount.BANK -> { bankReceived += p.amountPaise; bankBal += p.amountPaise }
                    PaymentAccount.OTHER -> { otherReceived += p.amountPaise }
                }
            } else {
                when (acc) {
                    PaymentAccount.CASH -> { cashPaid += p.amountPaise; cashBal -= p.amountPaise }
                    PaymentAccount.BANK -> { bankPaid += p.amountPaise; bankBal -= p.amountPaise }
                    PaymentAccount.OTHER -> { otherPaid += p.amountPaise }
                }
            }
        }

        // 2. Actual Expense Payments (from dedicated ExpensePaymentRecord ledger)
        // CRITICAL FIX: Does NOT filter out includedInBatchCost! Every actual payment reduces cash/bank once.
        for (ep in expensePayments.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                it.dateMillis >= cutoff &&
                it.dateMillis <= upToMillis
        }) {
            when (ep.resolvedAccount()) {
                PaymentAccount.CASH -> { cashPaid += ep.amountPaise; cashBal -= ep.amountPaise }
                PaymentAccount.BANK -> { bankPaid += ep.amountPaise; bankBal -= ep.amountPaise }
                PaymentAccount.OTHER -> { otherPaid += ep.amountPaise }
            }
        }

        // 3. Owner Capital, Withdrawals & Cash <-> Bank Transfers (zero P&L effect)
        for (cf in cashFlows.filter {
            EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                it.dateMillis >= cutoff &&
                it.dateMillis <= upToMillis
        }) {
            when (CashFlowType.fromRaw(cf.flowType)) {
                CashFlowType.CAPITAL_IN -> {
                    if (cf.account == "CASH") {
                        capitalCash += cf.amountPaise
                        cashBal += cf.amountPaise
                    } else {
                        capitalBank += cf.amountPaise
                        bankBal += cf.amountPaise
                    }
                }
                CashFlowType.OWNER_WITHDRAWAL -> {
                    if (cf.account == "CASH") {
                        withdrawalCash += cf.amountPaise
                        cashBal -= cf.amountPaise
                    } else {
                        withdrawalBank += cf.amountPaise
                        bankBal -= cf.amountPaise
                    }
                }
                CashFlowType.CASH_TO_BANK -> {
                    cashToBank += cf.amountPaise
                    cashBal -= cf.amountPaise
                    bankBal += cf.amountPaise
                }
                CashFlowType.BANK_TO_CASH -> {
                    bankToCash += cf.amountPaise
                    bankBal -= cf.amountPaise
                    cashBal += cf.amountPaise
                }
            }
        }

        // 4. Unpaid & Legacy-review expense summaries (never reduce cash/bank until actually paid)
        val summaries = computeExpenseSummaries(expenses, expensePayments, upToMillis)
        val unpaidExpenses = summaries
            .filter { it.resolvedStatus == ExpensePaymentStatus.UNPAID || it.resolvedStatus == ExpensePaymentStatus.PARTIALLY_PAID }
            .sumOf { it.outstandingAmountPaise }
        val legacyItems = summaries.filter { it.resolvedStatus == ExpensePaymentStatus.LEGACY_REVIEW }
        val legacyAmount = legacyItems.sumOf { it.outstandingAmountPaise }

        return CashBankEstimate(
            openingCashPaise = business.openingCashPaise,
            openingBankPaise = business.openingBankPaise,
            cashBalancePaise = cashBal,
            bankBalancePaise = bankBal,
            cashReceivedPaise = cashReceived,
            cashPaidPaise = cashPaid,
            bankReceivedPaise = bankReceived,
            bankPaidPaise = bankPaid,
            otherAccountReceiptsPaise = otherReceived,
            otherAccountPaymentsPaise = otherPaid,
            cashToBankTransfersPaise = cashToBank,
            bankToCashTransfersPaise = bankToCash,
            ownerCapitalInCashPaise = capitalCash,
            ownerCapitalInBankPaise = capitalBank,
            ownerWithdrawalsCashPaise = withdrawalCash,
            ownerWithdrawalsBankPaise = withdrawalBank,
            ownerCapitalInPaise = capitalCash + capitalBank,
            ownerWithdrawalsPaise = withdrawalCash + withdrawalBank,
            unpaidExpensesPaise = unpaidExpenses,
            legacyUnreviewedExpensesPaise = legacyAmount,
            legacyUnreviewedCount = legacyItems.size,
            cutoffAppliedMillis = cutoff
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
        nowMillis: Long = System.currentTimeMillis(),
        expensePayments: List<ExpensePaymentRecord> = emptyList(),
        cashFlows: List<CashFlowRecord> = emptyList()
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

        val todayRawSales = todaySalesList.filter { SaleType.fromRaw(it.saleType) == SaleType.RAW }.sumOf { it.netSaleAmountPaise }
        val todayPackedSales = todaySalesList.filter { SaleType.fromRaw(it.saleType) == SaleType.PACKED }.sumOf { it.netSaleAmountPaise }
        val todaySales = todayRawSales + todayPackedSales
        val todayPurchases = todayPurchasesList.sumOf { it.finalAmountPaise }
        val todayCogs = todaySalesList.sumOf { it.cogsPaise }
        val todayExpenses = todayExpensesList.sumOf { it.amountPaise }

        val totalPayable = suppliers.sumOf {
            maxOf(0L, computeSupplierSummary(it, purchases, payments, returns).currentPayablePaise)
        }
        val totalReceivable = retailers.sumOf {
            maxOf(0L, computeRetailerSummary(it, sales, payments, returns).currentReceivablePaise)
        }

        val cashBank = computeCashBankEstimate(business, payments, expenses, cashFlows, Long.MAX_VALUE, expensePayments)
        val rawStock = computeRawStockSummary(business, purchases, packingBatches, returns, movements, Long.MAX_VALUE, sales)
        val finishedStock = computeFinishedStockList(
            products, packingBatches, sales, returns, movements, Long.MAX_VALUE, CostingMethod.fromRaw(business.costingMethod)
        )

        return HomeDashboardMetrics(
            todaySalesPaise = todaySales,
            todayRawSalesPaise = todayRawSales,
            todayPackedSalesPaise = todayPackedSales,
            todayPurchasesPaise = todayPurchases,
            totalReceivableFromRetailersPaise = totalReceivable,
            totalPayableToSuppliersPaise = totalPayable,
            totalUnpaidExpensesPaise = cashBank.unpaidExpensesPaise,
            cashBalancePaise = cashBank.cashBalancePaise,
            bankBalancePaise = cashBank.bankBalancePaise,
            availableRawGrams = rawStock.availableGrams,
            availableFinishedPackets = finishedStock.sumOf { it.availablePackets },
            availableFinishedGrams = finishedStock.sumOf { it.availableWeightGrams },
            todayProfitEstimatePaise = todaySales - todayCogs - todayExpenses,
            todayCogsPaise = todayCogs,
            todayExpensesPaise = todayExpenses,
            legacyUnreviewedExpenseCount = cashBank.legacyUnreviewedCount
        )
    }

    /**
     * Generates the complete Season-End Final Report (Sections A through K) with Dual-Stream
     * Profitability (Raw Trading vs Packed Products), Exact Cash/Bank Reconciliation,
     * Separate Expense Payment Tracking, and Smart Multi-Variant Packing Metrics.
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
        endDateMillis: Long,
        expensePayments: List<ExpensePaymentRecord> = emptyList()
    ): SeasonFinalReport {
        val rangeStart = Formatters.startOfTodayMillis(startDateMillis)
        val rangeEnd = Formatters.endOfDayMillis(endDateMillis)
        val costingMethod = CostingMethod.fromRaw(business.costingMethod)

        val rangePurchases = purchases.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeBatches = packingBatches.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeSales = sales.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangePayments = payments.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeExpenses = expenses.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeExpensePayments = expensePayments.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }
        val rangeReturns = returns.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis in rangeStart..rangeEnd }

        val supplierSummaries = suppliers.map { computeSupplierSummary(it, purchases, payments, returns, rangeStart, rangeEnd) }
        val retailerSummaries = retailers.map { computeRetailerSummary(it, sales, payments, returns, rangeStart, rangeEnd) }

        val closingRaw = computeRawStockSummary(business, purchases, packingBatches, returns, movements, rangeEnd, sales)
        val closingFinished = computeFinishedStockList(products, packingBatches, sales, returns, movements, rangeEnd, costingMethod)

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

        // Packing metrics (Section E — Multi-variant aware)
        val totalRawPacked = rangeBatches.sumOf { it.rawConsumedGrams }
        val totalPacketsProduced = rangeBatches.sumOf { it.packetsProduced }
        val totalFinishedProducedGrams = rangeBatches.sumOf { it.finishedNetGrams }
        val totalPackagingCost = rangeBatches.sumOf { it.packagingCostPaise }
        val totalLabourPackingCost = rangeBatches.sumOf { it.labourCostPaise + it.otherPackingCostPaise }
        val totalProcessLossGrams = rangeBatches.sumOf { maxOf(0L, it.wastageGrams) }
        val totalRecoverableRaw = rangeBatches.sumOf { it.recoverableUnusedRawGrams }
        val totalDefectivePackets = rangeBatches.sumOf { it.defectivePacketsTotal }
        val totalPackingVariance = rangeBatches.sumOf { it.varianceGrams }
        val packingYield = if (totalRawPacked > 0L) (totalFinishedProducedGrams.toDouble() * 100.0) / totalRawPacked.toDouble() else 0.0
        val avgPackingCostPerPkt = if (totalPacketsProduced > 0L) {
            BigDecimal(totalPackagingCost + totalLabourPackingCost).divide(BigDecimal(totalPacketsProduced), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        val allVariantsProduced = rangeBatches.flatMap { it.effectiveVariants() }
        val packingByProduct = allVariantsProduced.groupBy { it.productId }.map { (pid, list) ->
            val first = list.first()
            PackingProductBreakdown(
                productId = pid,
                productName = first.productName,
                packetWeightGrams = first.packetWeightGrams,
                packetsProduced = list.sumOf { it.packetsProduced },
                finishedGrams = list.sumOf { it.packetsProduced * it.packetWeightGrams },
                totalCostPaise = list.sumOf { it.allocatedTotalCostPaise }
            )
        }.sortedByDescending { it.packetsProduced }

        // Dual Revenue Stream Breakdown (Raw Mungfali Trading vs Packed Products)
        val rawSales = rangeSales.filter { SaleType.fromRaw(it.saleType) == SaleType.RAW }
        val packedSales = rangeSales.filter { SaleType.fromRaw(it.saleType) == SaleType.PACKED }

        val rawReturns = rangeReturns.filter { ReturnType.fromRaw(it.returnType) == ReturnType.RAW_SALE_RETURN }
        val packedReturns = rangeReturns.filter { ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN }

        val rawSalesReturnsVal = rawReturns.sumOf { it.amountPaise }
        val packedSalesReturnsVal = packedReturns.sumOf { it.amountPaise }

        val rawGross = rawSales.sumOf { it.grossAmountPaise }
        val rawDiscounts = rawSales.sumOf { it.discountPaise }
        val rawNet = rawSales.sumOf { it.netSaleAmountPaise } - rawSalesReturnsVal
        val rawWeight = rawSales.sumOf { it.rawQuantityGrams }
        val rawCogs = rawSales.sumOf { it.cogsPaise }
        val rawGp = rawNet - rawCogs
        val rawMarginPct = if (rawNet > 0L) (rawGp.toDouble() * 100.0) / rawNet.toDouble() else 0.0
        val rawStream = StreamProfitability(
            streamName = "Raw Mungfali Trading",
            weightSoldGrams = rawWeight,
            packetsSold = 0L,
            grossSalesPaise = rawGross,
            discountsPaise = rawDiscounts,
            returnsPaise = rawSalesReturnsVal,
            netSalesPaise = rawNet,
            cogsPaise = rawCogs,
            grossProfitPaise = rawGp,
            grossMarginPercent = rawMarginPct
        )

        val packedGross = packedSales.sumOf { it.grossAmountPaise }
        val packedDiscounts = packedSales.sumOf { it.discountPaise }
        val packedNet = packedSales.sumOf { it.netSaleAmountPaise } - packedSalesReturnsVal
        val packedPackets = packedSales.sumOf { it.totalPackets }
        val packedWeight = packedSales.sumOf { it.totalWeightGrams }
        val packedCogs = packedSales.sumOf { it.cogsPaise }
        val packedGp = packedNet - packedCogs
        val packedMarginPct = if (packedNet > 0L) (packedGp.toDouble() * 100.0) / packedNet.toDouble() else 0.0
        val packedStream = StreamProfitability(
            streamName = "Packed Product Sales",
            weightSoldGrams = packedWeight,
            packetsSold = packedPackets,
            grossSalesPaise = packedGross,
            discountsPaise = packedDiscounts,
            returnsPaise = packedSalesReturnsVal,
            netSalesPaise = packedNet,
            cogsPaise = packedCogs,
            grossProfitPaise = packedGp,
            grossMarginPercent = packedMarginPct
        )

        val totalGrossSales = rawGross + packedGross
        val totalSalesDiscounts = rawDiscounts + packedDiscounts
        val totalSalesTax = rangeSales.sumOf { it.taxPaise }
        val totalSalesReturns = rawSalesReturnsVal + packedSalesReturnsVal
        val totalNetSales = rawNet + packedNet
        val totalWeightSold = rawWeight + packedWeight
        val avgSellingRatePerKg = if (totalWeightSold > 0L) {
            BigDecimal(maxOf(0L, totalNetSales)).multiply(BigDecimal(1000))
                .divide(BigDecimal(totalWeightSold), 0, RoundingMode.HALF_UP).longValueExact()
        } else 0L

        val allSaleItems = packedSales.flatMap { it.items }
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
        val totalExpenseCashPaidInPeriod = rangeExpensePayments.sumOf { it.amountPaise }

        // Expenses (Section H)
        // P&L uses accrual amountPaise of expenses where !includedInBatchCost (never double-counted).
        // Payment tracking shows paid vs unpaid per category from ExpensePaymentRecord ledger!
        val allExpenseSummariesUpToEnd = computeExpenseSummaries(expenses, expensePayments, rangeEnd)
        val rangeExpenseSummaries = allExpenseSummariesUpToEnd.filter { it.expense.dateMillis in rangeStart..rangeEnd }
        val summaryByExpenseId = rangeExpenseSummaries.associateBy { it.expense.id }

        val relevantExpenses = rangeExpenses.filter { !it.includedInBatchCost }
        val directPurchaseExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.DIRECT_PURCHASE }.sumOf { it.amountPaise }
        val packingExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.PACKING }.sumOf { it.amountPaise }
        val sellingDistExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.SELLING_DISTRIBUTION }.sumOf { it.amountPaise }
        val operatingExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.OPERATING }.sumOf { it.amountPaise }
        val otherExp = relevantExpenses.filter { ExpenseBucket.fromRaw(it.costBucket) == ExpenseBucket.OTHER }.sumOf { it.amountPaise }
        val totalRelevantExpenses = relevantExpenses.sumOf { it.amountPaise }

        val expenseBreakdowns = rangeExpenses.groupBy { Pair(it.category, it.includedInBatchCost) }.map { (key, list) ->
            val amt = list.sumOf { it.amountPaise }
            val paid = list.sumOf { summaryByExpenseId[it.id]?.paidAmountPaise ?: 0L }
            val unpaid = maxOf(0L, amt - paid)
            val pct = if (!key.second && totalRelevantExpenses > 0L) (amt.toDouble() * 100.0) / totalRelevantExpenses.toDouble() else 0.0
            ExpenseCategoryBreakdown(
                category = key.first,
                bucket = ExpenseBucket.fromRaw(list.first().costBucket),
                amountPaise = amt,
                paidPaise = paid,
                unpaidPaise = unpaid,
                percentOfRelevant = pct,
                excludedAlreadyInCost = key.second
            )
        }.sortedByDescending { it.amountPaise }

        // Profitability (Section I)
        val totalCogs = rawCogs + packedCogs
        val grossProfit = totalNetSales - totalCogs
        val grossMarginPct = if (totalNetSales > 0L) (grossProfit.toDouble() * 100.0) / totalNetSales.toDouble() else 0.0
        val netProfit = grossProfit - totalRelevantExpenses
        val netMarginPct = if (totalNetSales > 0L) (netProfit.toDouble() * 100.0) / totalNetSales.toDouble() else 0.0
        val cashBank = computeCashBankEstimate(business, payments, expenses, cashFlows, rangeEnd, expensePayments)

        // Pending (Section J)
        val pendingSuppliers = supplierSummaries.filter { it.currentPayablePaise > 0L }.sortedByDescending { it.currentPayablePaise }
        val pendingRetailers = retailerSummaries.filter { it.currentReceivablePaise > 0L }.sortedByDescending { it.currentReceivablePaise }

        // Warnings & Audit Observations (Section K)
        val warnings = mutableListOf<ReportWarning>()
        val overdueCutoff = rangeEnd - (business.overdueDaysThreshold * 86_400_000L)

        if (cashBank.legacyUnreviewedCount > 0) {
            warnings.add(
                ReportWarning(
                    "HIGH",
                    "LEGACY_EXPENSES_REVIEW",
                    "${cashBank.legacyUnreviewedCount} legacy expense(s) need payment confirmation",
                    "Total ${Formatters.formatRupees(cashBank.legacyUnreviewedExpensesPaise)} recorded before payment-ledger upgrade. Open Entries → Expenses to confirm Paid or Unpaid."
                )
            )
        }
        if (cashBank.unpaidExpensesPaise > 0L) {
            warnings.add(
                ReportWarning(
                    "MEDIUM",
                    "UNPAID_EXPENSES",
                    "Unpaid / Partially Paid expenses outstanding",
                    "Total unpaid expense liability: ${Formatters.formatRupees(cashBank.unpaidExpensesPaise)} (already accounted in P&L; not yet deducted from Cash/Bank)."
                )
            )
        }
        if (cashBank.otherAccountReceiptsPaise > 0L || cashBank.otherAccountPaymentsPaise > 0L) {
            warnings.add(
                ReportWarning(
                    "INFO",
                    "OTHER_MODE_SETTLEMENTS",
                    "Non-cash/non-bank ('OTHER') settlements recorded",
                    "Receipts: ${Formatters.formatRupees(cashBank.otherAccountReceiptsPaise)}, Payments: ${Formatters.formatRupees(cashBank.otherAccountPaymentsPaise)} (excluded from Cash and Bank drawer totals)."
                )
            )
        }
        if (cashBank.cashBalancePaise < 0L) {
            warnings.add(
                ReportWarning(
                    "HIGH",
                    "NEGATIVE_CASH_BALANCE",
                    "Negative Cash Balance (${Formatters.formatRupees(cashBank.cashBalancePaise)})",
                    "Check Opening Cash balance, Cash-to-Bank transfers, or Owner Capital entries in Settings."
                )
            )
        }
        if (cashBank.bankBalancePaise < 0L) {
            warnings.add(
                ReportWarning(
                    "HIGH",
                    "NEGATIVE_BANK_BALANCE",
                    "Negative Bank Balance (${Formatters.formatRupees(cashBank.bankBalancePaise)})",
                    "Check Opening Bank balance or Bank transfers in Settings."
                )
            )
        }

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
        rangeBatches.filter {
            it.wastageGrams < 0L || (it.rawConsumedGrams > 0L && (it.wastageGrams.toDouble() / it.rawConsumedGrams) > 0.15)
        }.forEach { b ->
            warnings.add(
                ReportWarning(
                    "MEDIUM",
                    "UNUSUAL_PACKING_LOSS",
                    "Unusual packing loss: ${b.batchCode.ifBlank { b.productName }}",
                    "Net Raw ${Formatters.formatWeight(b.rawConsumedGrams)} → Finished ${Formatters.formatWeight(b.finishedNetGrams)} (Loss ${Formatters.formatWeight(b.wastageGrams)})"
                )
            )
        }
        rangeBatches.filter { abs(it.varianceGrams) > 500L && it.varianceReason.isBlank() }.forEach { b ->
            warnings.add(
                ReportWarning(
                    "MEDIUM",
                    "UNEXPLAINED_PACKING_VARIANCE",
                    "Unexplained packing variance: ${b.batchCode.ifBlank { b.productName }}",
                    "Variance of ${Formatters.formatWeight(b.varianceGrams)} has no recorded reason."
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
                    "Review stock counts and packing/purchase entries for reconciliation."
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
        if (rawStream.netSalesPaise > 0L && rawStream.grossMarginPercent < 5.0) {
            warnings.add(
                ReportWarning(
                    if (rawStream.grossProfitPaise < 0L) "HIGH" else "MEDIUM",
                    "LOW_MARGIN_RAW_TRADING",
                    "Low/Negative Raw Trading margin",
                    "Raw Trading Gross Profit: ${Formatters.formatRupees(rawStream.grossProfitPaise)} (${Formatters.formatPercent(rawStream.grossMarginPercent)})"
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
            costingMethod = costingMethod,
            totalSuppliers = suppliers.count { it.active },
            totalRetailers = retailers.count { it.active },
            totalRawPurchasedGrams = totalRawPurchased,
            totalRawPackedGrams = totalRawPacked,
            totalRawSoldGrams = rawWeight,
            totalFinishedWeightSoldGrams = packedWeight,
            totalGrossSalesPaise = totalGrossSales,
            totalSalesReturnsPaise = totalSalesReturns,
            totalSalesDiscountsPaise = totalSalesDiscounts,
            totalSalesTaxPaise = totalSalesTax,
            totalNetSalesPaise = totalNetSales,
            totalPurchaseValuePaise = totalPurchaseValue,
            totalLandedPurchaseCostPaise = totalLandedPurchase,
            totalRetailerReceiptsPaise = totalRetailerReceipts,
            totalSupplierPaymentsPaise = totalSupplierPayments,
            totalExpenseCashPaidInPeriodPaise = totalExpenseCashPaidInPeriod,
            totalOutstandingReceivablesPaise = pendingRetailers.sumOf { it.currentReceivablePaise },
            totalOutstandingPayablesPaise = pendingSuppliers.sumOf { it.currentPayablePaise },
            totalUnpaidExpensesPaise = cashBank.unpaidExpensesPaise,
            closingRawStock = closingRaw,
            closingFinishedStock = closingFinished,
            totalClosingFinishedPackets = closingFinished.sumOf { it.availablePackets },
            totalClosingFinishedValuePaise = closingFinished.sumOf { it.valuationPaise },
            rawTradingStream = rawStream,
            packedProductStream = packedStream,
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
            totalRecoverableRawReturnedGrams = totalRecoverableRaw,
            totalDefectivePackets = totalDefectivePackets,
            totalPackingVarianceGrams = totalPackingVariance,
            packingYieldPercent = packingYield,
            packingByProduct = packingByProduct,
            totalPacketsSold = packedPackets,
            avgSellingRatePerKgPaise = avgSellingRatePerKg,
            salesByProduct = salesByProduct,
            salesByMonth = salesByMonth,
            expenseBreakdowns = expenseBreakdowns,
            expenseSummaries = rangeExpenseSummaries,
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
