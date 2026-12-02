package com.example.data

import com.example.domain.Formatters
import com.example.domain.PackingCalcResult
import com.example.domain.PurchaseCalcResult
import com.example.domain.SaleCalcResult
import com.example.domain.SeasonFinalReport
import com.example.model.*
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.WriteBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Atomic transactional writer for all financial records, inventory movements, audit logs,
 * owner reversals, season snapshots, and idempotent Google Sheets sync queue events.
 */
class TransactionRepository(
    private val businessRepo: BusinessRepository
) {
    private val db: FirebaseFirestore get() = businessRepo.db

    private fun auditBaseMap(
        business: Business,
        uid: String,
        operator: MemberProfile,
        deviceId: String
    ): MutableMap<String, Any> = mutableMapOf(
        "businessId" to business.id,
        "memberUids" to business.memberUids,
        "createdByUid" to uid,
        "createdByMemberId" to operator.id,
        "createdByMemberName" to operator.name,
        "deviceId" to deviceId,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun WriteBatch.enqueueAuditAndSync(
        business: Business,
        uid: String,
        operator: MemberProfile,
        deviceId: String,
        action: String,
        entityType: String,
        entityId: String,
        tabName: String,
        summary: String,
        reason: String = "",
        syncIdSuffix: String = ""
    ) {
        val bizRef = db.collection("businesses").document(business.id)
        val logId = Formatters.generateId("log")
        val logData = auditBaseMap(business, uid, operator, deviceId)
        logData["action"] = action
        logData["entityType"] = entityType
        logData["entityId"] = entityId
        logData["summary"] = summary.take(300)
        logData["reason"] = reason.take(300)
        set(bizRef.collection("auditLogs").document(logId), logData)

        // Stable idempotent sync key: entityType_entityId prevents duplicate rows on retry
        val syncId = "${entityType}_${entityId}${syncIdSuffix}".take(120)
        set(
            bizRef.collection("syncQueue").document(syncId),
            mapOf(
                "businessId" to business.id,
                "memberUids" to business.memberUids,
                "tabName" to tabName,
                "entityType" to entityType,
                "entityId" to entityId,
                "syncStatus" to SyncStatus.PENDING.name,
                "retryCount" to 0L,
                "lastError" to "",
                "lastSyncedAtMillis" to 0L,
                "payloadSummary" to summary.take(2000),
                "createdByUid" to uid,
                "deviceId" to deviceId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun recordPurchase(
        business: Business,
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
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val purchaseId = Formatters.generateId("pur")
        val path = "businesses/${business.id}/purchases/$purchaseId"
        return try {
            val uid = businessRepo.requireUserId()
            require(calc.acceptedGrams > 0L) { "Accepted quantity must be greater than zero." }
            require(calc.ratePerKgPaise >= 0L) { "Rate cannot be negative." }

            val bizRef = db.collection("businesses").document(business.id)
            val batch = db.batch()

            val data = auditBaseMap(business, uid, operator, deviceId)
            data["billNumber"] = billNumber.trim().take(64)
            data["supplierId"] = supplier.id
            data["supplierName"] = supplier.name
            data["dateMillis"] = dateMillis
            data["grossGrams"] = calc.grossGrams
            data["deductionGrams"] = calc.deductionGrams
            data["acceptedGrams"] = calc.acceptedGrams
            data["inputUnit"] = inputUnit.name
            data["rateBasis"] = rateBasis.name
            data["rateInputPaise"] = rateInputPaise
            data["ratePerKgPaise"] = calc.ratePerKgPaise
            data["bagCount"] = maxOf(0L, bagCount)
            data["basicAmountPaise"] = calc.basicAmountPaise
            data["additionalCostPaise"] = calc.additionalCostPaise
            data["discountPaise"] = calc.discountPaise
            data["finalAmountPaise"] = calc.finalAmountPaise
            data["landedCostPaise"] = calc.landedCostPaise
            data["paidNowPaise"] = maxOf(0L, paidNowPaise)
            data["paymentMode"] = paymentMode.name
            data["notes"] = notes.trim().take(500)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            batch.set(bizRef.collection("purchases").document(purchaseId), data)

            // Raw Inventory Movement (+acceptedGrams)
            val movId = "mov_pur_$purchaseId"
            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            mov["stockType"] = StockType.RAW.name
            mov["movementType"] = MovementType.PURCHASE_RECEIVED.name
            mov["productId"] = ""
            mov["productName"] = "Raw Mungfali"
            mov["quantityGramsDelta"] = calc.acceptedGrams
            mov["packetsDelta"] = 0L
            mov["costPaise"] = calc.landedCostPaise
            mov["linkedRecordId"] = purchaseId
            mov["reason"] = "Purchase from ${supplier.name}"
            batch.set(bizRef.collection("inventoryMovements").document(movId), mov)

            // Linked immediate payment if paidNowPaise > 0
            if (paidNowPaise > 0L) {
                val payId = "pay_pur_$purchaseId"
                val pay = auditBaseMap(business, uid, operator, deviceId)
                pay["direction"] = PaymentDirection.SUPPLIER_PAYMENT.name
                pay["partyId"] = supplier.id
                pay["partyName"] = supplier.name
                pay["dateMillis"] = dateMillis
                pay["amountPaise"] = paidNowPaise
                pay["mode"] = paymentMode.name
                pay["referenceNumber"] = billNumber.trim().take(80)
                pay["linkedInvoiceId"] = purchaseId
                pay["allocatedAmountPaise"] = minOf(paidNowPaise, calc.finalAmountPaise)
                pay["notes"] = "Paid with purchase"
                pay["status"] = EntryStatus.POSTED.name
                pay["reversalReason"] = ""
                pay["updatedByMemberId"] = operator.id
                pay["updatedByMemberName"] = operator.name
                batch.set(bizRef.collection("payments").document(payId), pay)
            }

            batch.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_PURCHASE",
                entityType = "purchases",
                entityId = purchaseId,
                tabName = "Purchases",
                summary = "Purchase ${Formatters.formatWeight(calc.acceptedGrams)} from ${supplier.name} = ${Formatters.formatRupees(calc.finalAmountPaise)} (Paid ${Formatters.formatRupees(paidNowPaise)})"
            )

            batch.commit().await()
            Result.success(purchaseId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordPackingBatch(
        business: Business,
        product: ProductRecord,
        dateMillis: Long,
        batchCode: String,
        rawLotPurchaseId: String,
        packetsProduced: Long,
        calc: PackingCalcResult,
        notes: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val batchId = Formatters.generateId("pck")
        val path = "businesses/${business.id}/packingBatches/$batchId"
        return try {
            val uid = businessRepo.requireUserId()
            require(calc.rawConsumedGrams > 0L) { "Raw consumed quantity must be > 0." }
            require(packetsProduced > 0L) { "Packets produced must be > 0." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()

            val data = auditBaseMap(business, uid, operator, deviceId)
            data["batchCode"] = batchCode.trim().take(64)
            data["dateMillis"] = dateMillis
            data["rawLotPurchaseId"] = rawLotPurchaseId.take(128)
            data["rawConsumedGrams"] = calc.rawConsumedGrams
            data["productId"] = product.id
            data["productName"] = product.name
            data["packetWeightGrams"] = product.packetWeightGrams
            data["packetsProduced"] = packetsProduced
            data["finishedNetGrams"] = calc.finishedNetGrams
            data["wastageGrams"] = calc.wastageGrams
            data["rawMaterialCostPaise"] = calc.rawMaterialCostPaise
            data["packagingCostPaise"] = calc.packagingCostPaise
            data["labourCostPaise"] = calc.labourCostPaise
            data["otherPackingCostPaise"] = calc.otherPackingCostPaise
            data["totalBatchCostPaise"] = calc.totalBatchCostPaise
            data["costPerPacketPaise"] = calc.costPerPacketPaise
            data["notes"] = notes.trim().take(500)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("packingBatches").document(batchId), data)

            // Movement 1: Raw Consumption (-rawConsumedGrams)
            val rawMov = auditBaseMap(business, uid, operator, deviceId)
            rawMov["dateMillis"] = dateMillis
            rawMov["stockType"] = StockType.RAW.name
            rawMov["movementType"] = MovementType.PACKING_CONSUMPTION.name
            rawMov["productId"] = ""
            rawMov["productName"] = "Raw Mungfali"
            rawMov["quantityGramsDelta"] = -calc.rawConsumedGrams
            rawMov["packetsDelta"] = 0L
            rawMov["costPaise"] = -calc.rawMaterialCostPaise
            rawMov["linkedRecordId"] = batchId
            rawMov["reason"] = "Packed into ${product.name} ($packetsProduced pkts)"
            wb.set(bizRef.collection("inventoryMovements").document("mov_raw_$batchId"), rawMov)

            // Movement 2: Finished Produced (+packetsProduced, +finishedNetGrams)
            val finMov = auditBaseMap(business, uid, operator, deviceId)
            finMov["dateMillis"] = dateMillis
            finMov["stockType"] = StockType.FINISHED.name
            finMov["movementType"] = MovementType.FINISHED_PRODUCED.name
            finMov["productId"] = product.id
            finMov["productName"] = product.name
            finMov["quantityGramsDelta"] = calc.finishedNetGrams
            finMov["packetsDelta"] = packetsProduced
            finMov["costPaise"] = calc.totalBatchCostPaise
            finMov["linkedRecordId"] = batchId
            finMov["reason"] = "Batch $batchCode produced"
            wb.set(bizRef.collection("inventoryMovements").document("mov_fin_$batchId"), finMov)

            // Movement 3 (informational process loss record if wastage > 0)
            if (calc.wastageGrams > 0L) {
                val wasteMov = auditBaseMap(business, uid, operator, deviceId)
                wasteMov["dateMillis"] = dateMillis
                wasteMov["stockType"] = StockType.RAW.name
                wasteMov["movementType"] = MovementType.WASTAGE.name
                wasteMov["productId"] = product.id
                wasteMov["productName"] = product.name
                wasteMov["quantityGramsDelta"] = 0L // Already deducted in full rawConsumedGrams
                wasteMov["packetsDelta"] = 0L
                wasteMov["costPaise"] = 0L
                wasteMov["linkedRecordId"] = batchId
                wasteMov["reason"] = "Process loss ${Formatters.formatWeight(calc.wastageGrams)} in $batchCode"
                wb.set(bizRef.collection("inventoryMovements").document("mov_wst_$batchId"), wasteMov)
            }

            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_PACKING",
                entityType = "packingBatches",
                entityId = batchId,
                tabName = "Packing Batches",
                summary = "Packing $batchCode: ${Formatters.formatWeight(calc.rawConsumedGrams)} raw -> $packetsProduced x ${product.name} (Cost ${Formatters.formatRupees(calc.costPerPacketPaise)}/pkt)"
            )

            wb.commit().await()
            Result.success(batchId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordSale(
        business: Business,
        retailer: PartyRecord,
        invoiceNumber: String,
        dateMillis: Long,
        pricedItemsWithCogs: List<SaleLineItem>,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val saleId = Formatters.generateId("sal")
        val path = "businesses/${business.id}/sales/$saleId"
        return try {
            val uid = businessRepo.requireUserId()
            require(pricedItemsWithCogs.isNotEmpty()) { "Add at least one product to save a sale." }
            require(calc.totalPackets > 0L) { "Total packets must be > 0." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()

            val totalCogs = pricedItemsWithCogs.sumOf { it.lineCogsPaise }
            val itemMaps = pricedItemsWithCogs.map { item ->
                mapOf(
                    "productId" to item.productId,
                    "productName" to item.productName,
                    "packetWeightGrams" to item.packetWeightGrams,
                    "packets" to item.packets,
                    "ratePerPacketPaise" to item.ratePerPacketPaise,
                    "lineTotalPaise" to item.lineTotalPaise,
                    "lineCogsPaise" to item.lineCogsPaise
                )
            }

            val data = auditBaseMap(business, uid, operator, deviceId)
            data["invoiceNumber"] = invoiceNumber.trim().take(64)
            data["retailerId"] = retailer.id
            data["retailerName"] = retailer.name
            data["dateMillis"] = dateMillis
            data["items"] = itemMaps
            data["totalPackets"] = calc.totalPackets
            data["totalWeightGrams"] = calc.totalWeightGrams
            data["grossAmountPaise"] = calc.grossAmountPaise
            data["discountPaise"] = calc.discountPaise
            data["deliveryChargePaise"] = calc.deliveryChargePaise
            data["taxPaise"] = calc.taxPaise
            data["netSaleAmountPaise"] = calc.netSaleAmountPaise
            data["grandTotalPaise"] = calc.grandTotalPaise
            data["receivedNowPaise"] = calc.receivedNowPaise
            data["paymentMode"] = paymentMode.name
            data["cogsPaise"] = totalCogs
            data["negativeStockOverride"] = negativeStockOverride
            data["notes"] = notes.trim().take(500)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("sales").document(saleId), data)

            // Finished stock movements per line item
            pricedItemsWithCogs.forEachIndexed { idx, item ->
                val mov = auditBaseMap(business, uid, operator, deviceId)
                mov["dateMillis"] = dateMillis
                mov["stockType"] = StockType.FINISHED.name
                mov["movementType"] = MovementType.SALE_DISPATCHED.name
                mov["productId"] = item.productId
                mov["productName"] = item.productName
                mov["quantityGramsDelta"] = -(item.packets * item.packetWeightGrams)
                mov["packetsDelta"] = -item.packets
                mov["costPaise"] = -item.lineCogsPaise
                mov["linkedRecordId"] = saleId
                mov["reason"] = "Sale $invoiceNumber to ${retailer.name}"
                wb.set(bizRef.collection("inventoryMovements").document("mov_sal_${saleId}_$idx"), mov)
            }

            // Linked immediate payment receipt if receivedNowPaise > 0
            if (calc.receivedNowPaise > 0L) {
                val payId = "pay_sal_$saleId"
                val pay = auditBaseMap(business, uid, operator, deviceId)
                pay["direction"] = PaymentDirection.RETAILER_RECEIPT.name
                pay["partyId"] = retailer.id
                pay["partyName"] = retailer.name
                pay["dateMillis"] = dateMillis
                pay["amountPaise"] = calc.receivedNowPaise
                pay["mode"] = paymentMode.name
                pay["referenceNumber"] = invoiceNumber.trim().take(80)
                pay["linkedInvoiceId"] = saleId
                pay["allocatedAmountPaise"] = minOf(calc.receivedNowPaise, calc.grandTotalPaise)
                pay["notes"] = "Received with invoice $invoiceNumber"
                pay["status"] = EntryStatus.POSTED.name
                pay["reversalReason"] = ""
                pay["updatedByMemberId"] = operator.id
                pay["updatedByMemberName"] = operator.name
                wb.set(bizRef.collection("payments").document(payId), pay)
            }

            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_SALE",
                entityType = "sales",
                entityId = saleId,
                tabName = "Sales",
                summary = "Sale $invoiceNumber to ${retailer.name}: ${calc.totalPackets} pkts = ${Formatters.formatRupees(calc.grandTotalPaise)} (Recd ${Formatters.formatRupees(calc.receivedNowPaise)})"
            )

            wb.commit().await()
            Result.success(saleId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordPayment(
        business: Business,
        direction: PaymentDirection,
        party: PartyRecord,
        dateMillis: Long,
        amountPaise: Long,
        mode: PaymentMode,
        referenceNumber: String,
        linkedInvoiceId: String,
        allocatedAmountPaise: Long,
        notes: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val payId = Formatters.generateId("pay")
        val path = "businesses/${business.id}/payments/$payId"
        return try {
            val uid = businessRepo.requireUserId()
            require(amountPaise > 0L) { "Payment amount must be greater than zero." }
            val safeAllocated = allocatedAmountPaise.coerceIn(0L, amountPaise)

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val data = auditBaseMap(business, uid, operator, deviceId)
            data["direction"] = direction.name
            data["partyId"] = party.id
            data["partyName"] = party.name
            data["dateMillis"] = dateMillis
            data["amountPaise"] = amountPaise
            data["mode"] = mode.name
            data["referenceNumber"] = referenceNumber.trim().take(80)
            data["linkedInvoiceId"] = linkedInvoiceId.trim().take(128)
            data["allocatedAmountPaise"] = safeAllocated
            data["notes"] = notes.trim().take(500)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("payments").document(payId), data)

            val tab = if (direction == PaymentDirection.SUPPLIER_PAYMENT) "Purchase Payments" else "Retailer Payments"
            val label = if (direction == PaymentDirection.SUPPLIER_PAYMENT) "Paid Supplier" else "Received Retailer"
            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_PAYMENT",
                entityType = "payments",
                entityId = payId,
                tabName = tab,
                summary = "$label ${party.name}: ${Formatters.formatRupees(amountPaise)} (${mode.name})"
            )

            wb.commit().await()
            Result.success(payId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordExpense(
        business: Business,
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
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val expId = Formatters.generateId("exp")
        val path = "businesses/${business.id}/expenses/$expId"
        return try {
            val uid = businessRepo.requireUserId()
            require(amountPaise > 0L) { "Expense amount must be greater than zero." }
            require(category.trim().isNotEmpty()) { "Expense category is required." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val data = auditBaseMap(business, uid, operator, deviceId)
            data["dateMillis"] = dateMillis
            data["category"] = category.trim().take(80)
            data["costBucket"] = costBucket.name
            data["amountPaise"] = amountPaise
            data["mode"] = mode.name
            data["description"] = description.trim().take(300)
            data["partyId"] = partyId.take(128)
            data["partyName"] = partyName.take(120)
            data["linkedRecordId"] = linkedRecordId.take(128)
            data["includedInBatchCost"] = includedInBatchCost
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("expenses").document(expId), data)

            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_EXPENSE",
                entityType = "expenses",
                entityId = expId,
                tabName = "Expenses",
                summary = "Expense ${category.trim()}: ${Formatters.formatRupees(amountPaise)} (${mode.name})"
            )

            wb.commit().await()
            Result.success(expId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordReturn(
        business: Business,
        returnType: ReturnType,
        party: PartyRecord,
        linkedRecordId: String,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGrams: Long,
        packets: Long,
        amountPaise: Long,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val retId = Formatters.generateId("rtn")
        val path = "businesses/${business.id}/returns/$retId"
        return try {
            val uid = businessRepo.requireUserId()
            require(amountPaise > 0L) { "Return amount must be > 0." }
            require(reason.trim().isNotEmpty()) { "Reason is mandatory for returns." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val data = auditBaseMap(business, uid, operator, deviceId)
            data["returnType"] = returnType.name
            data["partyId"] = party.id
            data["partyName"] = party.name
            data["linkedRecordId"] = linkedRecordId.take(128)
            data["productId"] = product?.id.orEmpty()
            data["productName"] = product?.name.orEmpty()
            data["dateMillis"] = dateMillis
            data["quantityGrams"] = maxOf(0L, quantityGrams)
            data["packets"] = maxOf(0L, packets)
            data["amountPaise"] = amountPaise
            data["reason"] = reason.trim().take(300)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            wb.set(bizRef.collection("returns").document(retId), data)

            // Corresponding stock movement
            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            if (returnType == ReturnType.PURCHASE_RETURN) {
                mov["stockType"] = StockType.RAW.name
                mov["movementType"] = MovementType.PURCHASE_RETURN.name
                mov["productId"] = ""
                mov["productName"] = "Raw Mungfali"
                mov["quantityGramsDelta"] = -maxOf(0L, quantityGrams)
                mov["packetsDelta"] = 0L
                mov["costPaise"] = -amountPaise
            } else {
                mov["stockType"] = StockType.FINISHED.name
                mov["movementType"] = MovementType.SALES_RETURN.name
                mov["productId"] = product?.id.orEmpty()
                mov["productName"] = product?.name.orEmpty()
                mov["quantityGramsDelta"] = maxOf(0L, packets) * (product?.packetWeightGrams ?: 0L)
                mov["packetsDelta"] = maxOf(0L, packets)
                mov["costPaise"] = amountPaise
            }
            mov["linkedRecordId"] = retId
            mov["reason"] = reason.trim().take(300)
            wb.set(bizRef.collection("inventoryMovements").document("mov_rtn_$retId"), mov)

            val tab = if (returnType == ReturnType.PURCHASE_RETURN) "Purchase Returns" else "Sales Returns"
            wb.enqueueAuditAndSync(
                business, uid, operator, deviceId,
                action = "CREATE_RETURN",
                entityType = "returns",
                entityId = retId,
                tabName = tab,
                summary = "${returnType.name} ${party.name}: ${Formatters.formatRupees(amountPaise)} ($reason)",
                reason = reason
            )
            wb.commit().await()
            Result.success(retId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordStockAdjustment(
        business: Business,
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val movId = Formatters.generateId("adj")
        val path = "businesses/${business.id}/inventoryMovements/$movId"
        return try {
            val uid = businessRepo.requireUserId()
            require(reason.trim().length >= 3) { "A clear reason is mandatory for stock adjustments." }
            require(quantityGramsDelta != 0L || packetsDelta != 0L) { "Adjustment quantity cannot be zero." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            mov["stockType"] = stockType.name
            mov["movementType"] = MovementType.STOCK_ADJUSTMENT.name
            mov["productId"] = product?.id.orEmpty()
            mov["productName"] = product?.name ?: "Raw Mungfali"
            mov["quantityGramsDelta"] = quantityGramsDelta
            mov["packetsDelta"] = packetsDelta
            mov["costPaise"] = costPaise
            mov["linkedRecordId"] = ""
            mov["reason"] = reason.trim().take(300)
            wb.set(bizRef.collection("inventoryMovements").document(movId), mov)

            wb.enqueueAuditAndSync(
                business, uid, operator, deviceId,
                action = "STOCK_ADJUSTMENT",
                entityType = "inventoryMovements",
                entityId = movId,
                tabName = "Inventory Movements",
                summary = "Stock adj (${product?.name ?: "Raw"}): ${if (stockType == StockType.RAW) Formatters.formatWeight(quantityGramsDelta) else "$packetsDelta pkts"} — $reason",
                reason = reason
            )
            wb.commit().await()
            Result.success(movId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordCashFlow(
        business: Business,
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val cfId = Formatters.generateId("cf")
        val path = "businesses/${business.id}/cashFlows/$cfId"
        return try {
            val uid = businessRepo.requireUserId()
            require(amountPaise > 0L) { "Amount must be greater than zero." }
            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val data = auditBaseMap(business, uid, operator, deviceId)
            data["flowType"] = flowType.name
            data["account"] = account
            data["dateMillis"] = dateMillis
            data["amountPaise"] = amountPaise
            data["notes"] = notes.trim().take(300)
            data["status"] = EntryStatus.POSTED.name
            wb.set(bizRef.collection("cashFlows").document(cfId), data)

            wb.enqueueAuditAndSync(
                business, uid, operator, deviceId,
                action = "CREATE_CASH_FLOW",
                entityType = "cashFlows",
                entityId = cfId,
                tabName = "Activity Log",
                summary = "${flowType.name} ($account): ${Formatters.formatRupees(amountPaise)}"
            )
            wb.commit().await()
            Result.success(cfId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Owner-only auditable reversal: marks an entry REVERSED without permanently deleting history.
     */
    suspend fun reverseEntry(
        business: Business,
        collectionName: String,
        docId: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/$collectionName/$docId"
        return try {
            val uid = businessRepo.requireUserId()
            require(MemberRole.fromRaw(operator.role) == MemberRole.OWNER) { "Only Owner/Admin can reverse posted records." }
            require(reason.trim().length >= 3) { "Provide a clear reversal reason." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val updateMap = if (collectionName == "returns") {
                mapOf(
                    "status" to EntryStatus.REVERSED.name,
                    "reversalReason" to reason.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else {
                mapOf(
                    "status" to EntryStatus.REVERSED.name,
                    "reversalReason" to reason.trim().take(300),
                    "updatedByMemberId" to operator.id,
                    "updatedByMemberName" to operator.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }
            wb.update(bizRef.collection(collectionName).document(docId), updateMap)
            wb.enqueueAuditAndSync(
                business, uid, operator, deviceId,
                action = "REVERSE_ENTRY",
                entityType = collectionName,
                entityId = docId,
                tabName = "Activity Log",
                summary = "Reversed $collectionName/$docId by ${operator.name}",
                reason = reason.trim(),
                syncIdSuffix = "_rev"
            )
            wb.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSeasonSnapshot(
        business: Business,
        seasonId: String,
        seasonName: String,
        version: Long,
        report: SeasonFinalReport,
        note: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val repId = Formatters.generateId("rep")
        val path = "businesses/${business.id}/seasonReports/$repId"
        return try {
            val uid = businessRepo.requireUserId()
            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val data = auditBaseMap(business, uid, operator, deviceId)
            data["seasonId"] = seasonId
            data["seasonName"] = seasonName.trim().ifBlank { "Season Report" }.take(100)
            data["version"] = maxOf(1L, version)
            data["startDateMillis"] = report.startDateMillis
            data["endDateMillis"] = report.endDateMillis
            data["totalSalesPaise"] = report.totalNetSalesPaise
            data["totalPurchasesPaise"] = report.totalLandedPurchaseCostPaise
            data["cogsPaise"] = report.cogsPaise
            data["grossProfitPaise"] = report.grossProfitPaise
            data["totalExpensesPaise"] = report.totalRelevantExpensesPaise
            data["netProfitPaise"] = report.netProfitBeforeTaxPaise
            data["totalReceivablePaise"] = report.totalOutstandingReceivablesPaise
            data["totalPayablePaise"] = report.totalOutstandingPayablesPaise
            data["closingRawStockGrams"] = report.closingRawStock.availableGrams
            data["closingRawStockValuePaise"] = report.closingRawStock.valuationPaise
            data["closingFinishedValuePaise"] = report.totalClosingFinishedValuePaise
            data["note"] = note.trim().take(500)
            wb.set(bizRef.collection("seasonReports").document(repId), data)

            wb.enqueueAuditAndSync(
                business, uid, operator, deviceId,
                action = "SAVE_SEASON_SNAPSHOT",
                entityType = "seasonReports",
                entityId = repId,
                tabName = "Season Summary",
                summary = "$seasonName v$version | Net Sales ${Formatters.formatRupees(report.totalNetSalesPaise)} | Net Profit ${Formatters.formatRupees(report.netProfitBeforeTaxPaise)}"
            )
            wb.commit().await()
            Result.success(repId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createSeason(
        business: Business,
        name: String,
        startDateMillis: Long,
        endDateMillis: Long
    ): Result<String> {
        val seasonId = Formatters.generateId("sea")
        val path = "businesses/${business.id}/seasons/$seasonId"
        return try {
            val uid = businessRepo.requireUserId()
            require(name.trim().isNotEmpty()) { "Season name required." }
            require(endDateMillis >= startDateMillis) { "End date must be on or after start date." }
            db.collection("businesses").document(business.id).collection("seasons").document(seasonId)
                .set(
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "name" to name.trim().take(80),
                        "startDateMillis" to startDateMillis,
                        "endDateMillis" to endDateMillis,
                        "closed" to false,
                        "closedAtMillis" to 0L,
                        "closedByMemberName" to "",
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(seasonId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun closeSeason(
        business: Business,
        season: SeasonRecord,
        operator: MemberProfile,
        deviceId: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/seasons/${season.id}"
        return try {
            val uid = businessRepo.requireUserId()
            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            wb.update(
                bizRef.collection("seasons").document(season.id),
                mapOf(
                    "closed" to true,
                    "closedAtMillis" to System.currentTimeMillis(),
                    "closedByMemberName" to operator.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            wb.enqueueAuditAndSync(
                business, uid, operator, deviceId,
                action = "CLOSE_SEASON",
                entityType = "seasons",
                entityId = season.id,
                tabName = "Activity Log",
                summary = "Closed season '${season.name}' by ${operator.name}"
            )
            wb.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSyncQueueStatus(
        businessId: String,
        eventId: String,
        status: SyncStatus,
        retryCount: Long,
        lastError: String,
        lastSyncedAtMillis: Long
    ): Result<Unit> {
        val path = "businesses/$businessId/syncQueue/$eventId"
        return try {
            businessRepo.requireUserId()
            db.collection("businesses").document(businessId).collection("syncQueue").document(eventId)
                .update(
                    mapOf(
                        "syncStatus" to status.name,
                        "retryCount" to retryCount,
                        "lastError" to lastError.take(500),
                        "lastSyncedAtMillis" to lastSyncedAtMillis,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
