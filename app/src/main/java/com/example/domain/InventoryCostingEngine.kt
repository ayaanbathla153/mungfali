package com.example.domain

import com.example.model.*
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

internal data class RawLotLayer(
    val lotId: String,
    val dateMillis: Long,
    var remainingGrams: Long,
    val costPerGramPaise: BigDecimal
)

internal data class FinishedLotLayer(
    val batchId: String,
    val productId: String,
    val dateMillis: Long,
    var remainingPackets: Long,
    val costPerPacketPaise: BigDecimal
)

/**
 * Chronological FIFO inventory costing engine for both Raw Mungfali
 * (shared across packing consumption and direct raw sales) and Finished Packets (including
 * multi-variant smart packing batches).
 */
internal object InventoryCostingEngine {

    private sealed class RawEvent(val dateMillis: Long, val sortPriority: Int) {
        class Inflow(dateMillis: Long, val lotId: String, val grams: Long, val totalCostPaise: Long) : RawEvent(dateMillis, 0)
        class AdjustmentIn(dateMillis: Long, val lotId: String, val grams: Long, val totalCostPaise: Long) : RawEvent(dateMillis, 1)
        class RawSaleReturnIn(dateMillis: Long, val lotId: String, val grams: Long, val linkedSaleId: String) : RawEvent(dateMillis, 1)
        class Outflow(dateMillis: Long, val grams: Long, val preferredLotId: String?) : RawEvent(dateMillis, 2)
    }

    fun buildRemainingRawLayers(
        business: Business,
        purchases: List<PurchaseRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        upToMillis: Long = Long.MAX_VALUE,
        rawVariantId: String? = null,
        rawVariant: RawMaterialVariantRecord? = null
    ): MutableList<RawLotLayer> {
        val method = CostingMethod.fromRaw(business.costingMethod)
        val targetVariantId = rawVariantId?.let { RawMaterialVariantRecord.normalizeId(it) }
        val layers = mutableListOf<RawLotLayer>()
        val (openGrams, openValuePaise) = when {
            targetVariantId == null || targetVariantId == RawMaterialVariantRecord.DEFAULT_VARIANT_ID -> {
                if (rawVariant != null && rawVariant.openingStockGrams > 0L) {
                    rawVariant.openingStockGrams to rawVariant.openingStockValuePaise
                } else {
                    business.openingRawStockGrams to business.openingRawStockValuePaise
                }
            }
            else -> (rawVariant?.openingStockGrams ?: 0L) to (rawVariant?.openingStockValuePaise ?: 0L)
        }
        if (openGrams > 0L) {
            val unitCost = BigDecimal(openValuePaise)
                .divide(BigDecimal(openGrams), 6, RoundingMode.HALF_UP)
            layers.add(RawLotLayer("OPENING_RAW", 0L, openGrams, unitCost))
        }

        val events = mutableListOf<RawEvent>()

        purchases
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    it.acceptedGrams > 0L &&
                    it.dateMillis <= upToMillis &&
                    (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
            }
            .forEach { p ->
                events.add(RawEvent.Inflow(p.dateMillis, p.id, p.acceptedGrams, p.landedCostPaise))
            }

        movements
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    StockType.fromRaw(it.stockType) == StockType.RAW &&
                    MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT &&
                    it.dateMillis <= upToMillis &&
                    (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.productId) == targetVariantId)
            }
            .forEach { adj ->
                if (adj.quantityGramsDelta > 0L) {
                    events.add(RawEvent.AdjustmentIn(adj.dateMillis, adj.id, adj.quantityGramsDelta, adj.costPaise))
                } else if (adj.quantityGramsDelta < 0L) {
                    events.add(RawEvent.Outflow(adj.dateMillis, abs(adj.quantityGramsDelta), null))
                }
            }

        val rawSalesById = sales.associateBy { it.id }
        returns
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    it.dateMillis <= upToMillis &&
                    (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
            }
            .forEach { ret ->
                when (ReturnType.fromRaw(ret.returnType)) {
                    ReturnType.PURCHASE_RETURN -> if (ret.quantityGrams > 0L) {
                        events.add(RawEvent.Outflow(ret.dateMillis, ret.quantityGrams, ret.linkedRecordId.ifBlank { null }))
                    }
                    ReturnType.RAW_SALE_RETURN -> if (ret.quantityGrams > 0L) {
                        events.add(RawEvent.RawSaleReturnIn(ret.dateMillis, ret.id, ret.quantityGrams, ret.linkedRecordId))
                    }
                    ReturnType.SALE_RETURN -> Unit
                }
            }

        packingBatches
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    it.rawConsumedGrams > 0L &&
                    it.dateMillis <= upToMillis &&
                    (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
            }
            .forEach { b ->
                events.add(RawEvent.Outflow(b.dateMillis, b.rawConsumedGrams, b.rawLotPurchaseId.ifBlank { null }))
            }

        sales
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    SaleType.fromRaw(it.saleType) == SaleType.RAW &&
                    it.rawQuantityGrams > 0L &&
                    it.dateMillis <= upToMillis &&
                    (targetVariantId == null || RawMaterialVariantRecord.normalizeId(it.rawVariantId) == targetVariantId)
            }
            .forEach { s ->
                events.add(RawEvent.Outflow(s.dateMillis, s.rawQuantityGrams, null))
            }

        events.sortWith(compareBy<RawEvent> { it.dateMillis }.thenBy { it.sortPriority })

        for (ev in events) {
            when (ev) {
                is RawEvent.Inflow -> {
                    val unitCost = BigDecimal(ev.totalCostPaise).divide(BigDecimal(ev.grams), 6, RoundingMode.HALF_UP)
                    layers.add(RawLotLayer(ev.lotId, ev.dateMillis, ev.grams, unitCost))
                }
                is RawEvent.AdjustmentIn -> {
                    val unitCost = if (ev.totalCostPaise > 0L) {
                        BigDecimal(ev.totalCostPaise).divide(BigDecimal(ev.grams), 6, RoundingMode.HALF_UP)
                    } else remainingLayersAvgCostPerGram(layers)
                    layers.add(RawLotLayer(ev.lotId, ev.dateMillis, ev.grams, unitCost))
                }
                is RawEvent.RawSaleReturnIn -> {
                    val linked = rawSalesById[ev.linkedSaleId]
                    val unitCost = if (linked != null && linked.rawQuantityGrams > 0L && linked.cogsPaise > 0L) {
                        BigDecimal(linked.cogsPaise).divide(BigDecimal(linked.rawQuantityGrams), 6, RoundingMode.HALF_UP)
                    } else remainingLayersAvgCostPerGram(layers)
                    layers.add(RawLotLayer(ev.lotId, ev.dateMillis, ev.grams, unitCost))
                }
                is RawEvent.Outflow -> {
                    consumeRawCost(layers, ev.grams, method, ev.preferredLotId)
                }
            }
        }
        return layers
    }

    fun remainingLayersAvgCostPerGram(layers: List<RawLotLayer>): BigDecimal {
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

    fun consumeRawCost(
        layers: MutableList<RawLotLayer>,
        consumeGrams: Long,
        @Suppress("UNUSED_PARAMETER") method: CostingMethod,
        preferredLotId: String?
    ): Long {
        if (consumeGrams <= 0L || layers.isEmpty()) return 0L
        return consumeRawFromLayersFifo(layers, consumeGrams, preferredLotId)
    }

    private fun consumeRawFromLayersFifo(
        layers: MutableList<RawLotLayer>,
        consumeGrams: Long,
        preferredLotId: String?
    ): Long {
        var remaining = consumeGrams
        var totalCost = BigDecimal.ZERO
        val fallbackAvg = remainingLayersAvgCostPerGram(layers)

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

    private sealed class FinishedEvent(val dateMillis: Long, val sortPriority: Int, val productId: String) {
        class Produced(dateMillis: Long, productId: String, val batchId: String, val packets: Long, val totalCostPaise: Long) :
            FinishedEvent(dateMillis, 0, productId)
        class AdjustmentIn(dateMillis: Long, productId: String, val id: String, val packets: Long, val totalCostPaise: Long) :
            FinishedEvent(dateMillis, 1, productId)
        class SaleReturnIn(dateMillis: Long, productId: String, val id: String, val packets: Long) :
            FinishedEvent(dateMillis, 1, productId)
        class Outflow(dateMillis: Long, productId: String, val packets: Long) :
            FinishedEvent(dateMillis, 2, productId)
    }

    fun buildRemainingFinishedLayers(
        products: List<ProductRecord>,
        packingBatches: List<PackingBatchRecord>,
        sales: List<SaleRecord>,
        returns: List<ReturnRecord>,
        movements: List<InventoryMovementRecord>,
        costingMethod: CostingMethod = CostingMethod.FIFO,
        upToMillis: Long = Long.MAX_VALUE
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

        val events = mutableListOf<FinishedEvent>()

        packingBatches
            .filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED && it.dateMillis <= upToMillis }
            .forEach { b ->
                for (v in b.effectiveVariants()) {
                    if (v.packetsProduced > 0L) {
                        events.add(FinishedEvent.Produced(b.dateMillis, v.productId, b.id, v.packetsProduced, v.allocatedTotalCostPaise))
                    }
                }
            }

        returns
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    ReturnType.fromRaw(it.returnType) == ReturnType.SALE_RETURN &&
                    it.packets > 0L &&
                    it.dateMillis <= upToMillis
            }
            .forEach { ret ->
                events.add(FinishedEvent.SaleReturnIn(ret.dateMillis, ret.productId, ret.id, ret.packets))
            }

        movements
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    StockType.fromRaw(it.stockType) == StockType.FINISHED &&
                    MovementType.fromRaw(it.movementType) == MovementType.STOCK_ADJUSTMENT &&
                    it.dateMillis <= upToMillis
            }
            .forEach { adj ->
                if (adj.packetsDelta > 0L) {
                    events.add(FinishedEvent.AdjustmentIn(adj.dateMillis, adj.productId, adj.id, adj.packetsDelta, adj.costPaise))
                } else if (adj.packetsDelta < 0L) {
                    events.add(FinishedEvent.Outflow(adj.dateMillis, adj.productId, abs(adj.packetsDelta)))
                }
            }

        sales
            .filter {
                EntryStatus.fromRaw(it.status) == EntryStatus.POSTED &&
                    SaleType.fromRaw(it.saleType) == SaleType.PACKED &&
                    it.dateMillis <= upToMillis
            }
            .forEach { s ->
                for (item in s.items) {
                    if (item.packets > 0L) {
                        events.add(FinishedEvent.Outflow(s.dateMillis, item.productId, item.packets))
                    }
                }
            }

        events.sortWith(compareBy<FinishedEvent> { it.dateMillis }.thenBy { it.sortPriority })

        for (ev in events) {
            val list = map.getOrPut(ev.productId) { mutableListOf() }
            when (ev) {
                is FinishedEvent.Produced -> {
                    val unitCost = BigDecimal(ev.totalCostPaise).divide(BigDecimal(ev.packets), 4, RoundingMode.HALF_UP)
                    list.add(FinishedLotLayer(ev.batchId, ev.productId, ev.dateMillis, ev.packets, unitCost))
                }
                is FinishedEvent.AdjustmentIn -> {
                    val unitCost = if (ev.totalCostPaise > 0L) {
                        BigDecimal(ev.totalCostPaise).divide(BigDecimal(ev.packets), 4, RoundingMode.HALF_UP)
                    } else remainingLayersAvgCostPerPacket(list)
                    list.add(FinishedLotLayer(ev.id, ev.productId, ev.dateMillis, ev.packets, unitCost))
                }
                is FinishedEvent.SaleReturnIn -> {
                    val avg = remainingLayersAvgCostPerPacket(list)
                    list.add(FinishedLotLayer(ev.id, ev.productId, ev.dateMillis, ev.packets, avg))
                }
                is FinishedEvent.Outflow -> {
                    consumeFinishedCost(list, ev.packets, costingMethod)
                }
            }
        }
        return map
    }

    fun remainingLayersAvgCostPerPacket(layers: List<FinishedLotLayer>): BigDecimal {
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

    fun consumeFinishedCost(
        layers: MutableList<FinishedLotLayer>,
        packets: Long,
        @Suppress("UNUSED_PARAMETER") method: CostingMethod
    ): Long {
        if (packets <= 0L || layers.isEmpty()) return 0L
        var rem = packets
        var totalCost = BigDecimal.ZERO
        val fallbackAvg = remainingLayersAvgCostPerPacket(layers)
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
}
