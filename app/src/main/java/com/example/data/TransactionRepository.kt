package com.example.data

import com.example.domain.Formatters
import com.example.domain.CorrectionEffectOperation
import com.example.domain.CorrectionExecutionResult
import com.example.domain.CorrectionPlanner
import com.example.domain.PackingCalcResult
import com.example.domain.PurchaseCalcResult
import com.example.domain.SaleCalcResult
import com.example.domain.SeasonFinalReport
import com.example.domain.TransactionCorrectionPlan
import com.example.model.*
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.WriteBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Atomic transactional writer for all financial records, separate expense payment ledger,
 * dual-stream (packed & raw) sales, smart multi-variant packing batches (with atomic edit-via-reversal),
 * inventory movements, audit logs, owner reversals, season snapshots, and idempotent sync queue events.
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
        syncIdSuffix: String = "",
        originalSnapshot: Map<String, String> = emptyMap(),
        correctedSnapshot: Map<String, String> = emptyMap(),
        relatedTransactionIds: List<String> = emptyList()
    ) {
        val bizRef = db.collection("businesses").document(business.id)
        val logId = Formatters.generateId("log")
        val logData = auditBaseMap(business, uid, operator, deviceId)
        logData["action"] = action
        logData["entityType"] = entityType
        logData["entityId"] = entityId
        logData["summary"] = summary.take(300)
        logData["reason"] = reason.take(300)
        logData["originalSnapshot"] = originalSnapshot
        logData["correctedSnapshot"] = correctedSnapshot
        logData["relatedTransactionIds"] = relatedTransactionIds.distinct().take(100)
        set(bizRef.collection("auditLogs").document(logId), logData)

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

    /**
     * Converts a Firestore document into stable, non-editable audit evidence.  The source document
     * is never mutated by this helper; the snapshot is written only to auditLogs.
     */
    private fun auditSnapshot(data: Map<String, Any>): Map<String, String> =
        data.entries
            .filter { it.key !in setOf("createdAt", "updatedAt") }
            .associate { (key, value) -> key to value.toString().take(2_000) }

    /**
     * Phase 1A correction executor. Typed form adapters construct a validated plan in Phase 1B.
     * It is deliberately not exposed to UI code: a correction either commits its source, linked
     * effects, audit and idempotency record together, or commits nothing.
     */
    suspend fun executeCorrection(
        business: Business,
        plan: TransactionCorrectionPlan,
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val path = "businesses/${business.id}/${plan.type.collection}/${plan.transactionId}"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            CorrectionPlanner.validate(plan)
            val businessRef = db.collection("businesses").document(business.id)
            val targetRef = businessRef.collection(plan.type.collection).document(plan.transactionId)
            val correctionRef = businessRef.collection("transactionCorrections").document(plan.correctionId)

            val result = db.runTransaction { tx ->
                // All reads precede every write. This is required by Firestore transactions.
                val existingCorrection = tx.get(correctionRef)
                if (existingCorrection.exists()) {
                    require(existingCorrection.getString("requestHash") == plan.requestHash) { "Correction ID was already used for a different request." }
                    return@runTransaction CorrectionExecutionResult(
                        correctionId = plan.correctionId,
                        appliedVersion = existingCorrection.getLong("appliedVersion") ?: plan.nextVersion,
                        replayed = true
                    )
                }
                val target = tx.get(targetRef)
                require(target.exists()) { "Original transaction no longer exists." }
                require(target.getString("status") == EntryStatus.POSTED.name) { "Only posted transactions can be corrected." }
                require((target.getLong("correctionVersion") ?: 0L) == plan.expectedVersion) { "This entry changed on another device. Reload it before editing." }
                val effectRefs = plan.linkedEffects.map { businessRef.collection(it.collection).document(it.documentId) }
                val effects = effectRefs.associateWith { tx.get(it) }

                plan.linkedEffects.zip(effectRefs).forEach { (effect, ref) ->
                    val snap = effects.getValue(ref)
                    if (effect.operation == CorrectionEffectOperation.UPDATE_EXISTING) {
                        require(snap.exists() && snap.getString("status") == EntryStatus.POSTED.name) {
                            "Linked accounting data is incomplete. Reconciliation is required before correction."
                        }
                    }
                }

                val hasUpdatedBy = plan.type.collection !in setOf("inventoryMovements", "cashFlows")
                val targetUpdate = plan.replacement.toMutableMap()
                targetUpdate["correctionVersion"] = plan.nextVersion
                if (hasUpdatedBy) {
                    targetUpdate["updatedByMemberId"] = operator.id
                    targetUpdate["updatedByMemberName"] = operator.name
                }
                targetUpdate["updatedAt"] = FieldValue.serverTimestamp()
                tx.update(targetRef, targetUpdate)

                val writtenRelatedIds = mutableListOf(plan.transactionId)
                plan.linkedEffects.zip(effectRefs).forEach { (effect, ref) ->
                    val snap = effects.getValue(ref)
                    val effectHasUpdatedBy = effect.collection !in setOf("inventoryMovements", "cashFlows")
                    when (effect.operation) {
                        CorrectionEffectOperation.UPSERT -> {
                            if (snap.exists()) {
                                val update = effect.replacement.toMutableMap()
                                update["status"] = EntryStatus.POSTED.name
                                if (effectHasUpdatedBy) {
                                    update["reversalReason"] = ""
                                    update["updatedByMemberId"] = operator.id
                                    update["updatedByMemberName"] = operator.name
                                }
                                update["rootTransactionId"] = plan.transactionId
                                update["sourceEffectId"] = ref.id
                                update["correctionId"] = plan.correctionId
                                update["correctionVersion"] = plan.nextVersion
                                update["updatedAt"] = FieldValue.serverTimestamp()
                                tx.update(ref, update)
                            } else {
                                val createData = auditBaseMap(business, uid, operator, deviceId)
                                createData.putAll(effect.replacement)
                                createData["status"] = EntryStatus.POSTED.name
                                if (effectHasUpdatedBy) {
                                    createData["reversalReason"] = ""
                                    createData["updatedByMemberId"] = operator.id
                                    createData["updatedByMemberName"] = operator.name
                                }
                                createData["rootTransactionId"] = plan.transactionId
                                createData["sourceEffectId"] = ref.id
                                createData["correctionId"] = plan.correctionId
                                createData["correctionVersion"] = plan.nextVersion
                                tx.set(ref, createData)
                            }
                            writtenRelatedIds += ref.id
                        }
                        CorrectionEffectOperation.REVERSE -> {
                            if (snap.exists() && snap.getString("status") == EntryStatus.POSTED.name) {
                                val rev = mutableMapOf<String, Any>(
                                    "status" to EntryStatus.REVERSED.name,
                                    "rootTransactionId" to plan.transactionId,
                                    "sourceEffectId" to ref.id,
                                    "correctionId" to plan.correctionId,
                                    "correctionVersion" to plan.nextVersion,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                                if (effectHasUpdatedBy) {
                                    rev["reversalReason"] = "Parent ${plan.type.collection} edited: ${plan.reason.trim()}".take(300)
                                    rev["updatedByMemberId"] = operator.id
                                    rev["updatedByMemberName"] = operator.name
                                }
                                tx.update(ref, rev)
                                writtenRelatedIds += ref.id
                            }
                        }
                        CorrectionEffectOperation.UPDATE_EXISTING -> {
                            val update = effect.replacement.toMutableMap()
                            if (effectHasUpdatedBy) {
                                update["updatedByMemberId"] = operator.id
                                update["updatedByMemberName"] = operator.name
                            }
                            update["rootTransactionId"] = plan.transactionId
                            update["sourceEffectId"] = ref.id
                            update["correctionId"] = plan.correctionId
                            update["correctionVersion"] = plan.nextVersion
                            update["updatedAt"] = FieldValue.serverTimestamp()
                            tx.update(ref, update)
                            writtenRelatedIds += ref.id
                        }
                    }
                }

                val before = auditSnapshot(target.data ?: emptyMap())
                val after = before + CorrectionPlanner.auditSnapshot(plan.replacement) + mapOf("correctionVersion" to plan.nextVersion.toString())
                val relatedIds = writtenRelatedIds.distinct().take(100)
                val correction = auditBaseMap(business, uid, operator, deviceId)
                correction.putAll(mapOf(
                    "entityType" to plan.type.collection, "entityId" to plan.transactionId,
                    "expectedVersion" to plan.expectedVersion, "appliedVersion" to plan.nextVersion,
                    "requestHash" to plan.requestHash, "relatedTransactionIds" to relatedIds,
                    "originalSnapshot" to before, "correctedSnapshot" to after, "reason" to plan.reason.trim().take(300)
                ))
                tx.set(correctionRef, correction)

                val log = auditBaseMap(business, uid, operator, deviceId)
                log.putAll(mapOf(
                    "action" to "CORRECT_ENTRY", "entityType" to plan.type.collection, "entityId" to plan.transactionId,
                    "summary" to "Corrected ${plan.type.collection}/${plan.transactionId} (v${plan.nextVersion})".take(300),
                    "reason" to plan.reason.trim().take(300), "originalSnapshot" to before,
                    "correctedSnapshot" to after, "relatedTransactionIds" to relatedIds
                ))
                tx.set(businessRef.collection("auditLogs").document("log_${plan.correctionId}".take(128)), log)
                tx.set(
                    businessRef.collection("syncQueue").document("${plan.type.collection}_${plan.transactionId}_v${plan.nextVersion}".take(120)),
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "tabName" to "Activity Log",
                        "entityType" to plan.type.collection,
                        "entityId" to plan.transactionId,
                        "syncStatus" to SyncStatus.PENDING.name,
                        "retryCount" to 0L,
                        "lastError" to "",
                        "lastSyncedAtMillis" to 0L,
                        "payloadSummary" to "Corrected ${plan.type.collection}/${plan.transactionId} v${plan.nextVersion}: ${plan.reason.trim()}".take(2000),
                        "createdByUid" to uid,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                CorrectionExecutionResult(plan.correctionId, plan.nextVersion, replayed = false)
            }.await()
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            try {
                recordCorrectionDiagnostic(business, plan, operator, deviceId, e.localizedMessage ?: "Correction failed")
            } catch (_: Exception) {
                // Diagnostics are best-effort and must never make a failed correction appear successful.
            }
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun recordCorrectionDiagnostic(
        business: Business,
        plan: TransactionCorrectionPlan,
        operator: MemberProfile,
        deviceId: String,
        message: String
    ) {
        val uid = businessRepo.requireUserId()
        val data = auditBaseMap(business, uid, operator, deviceId)
        data.putAll(mapOf(
            "correctionId" to plan.correctionId,
            "entityType" to plan.type.collection,
            "entityId" to plan.transactionId,
            "message" to message.take(500)
        ))
        val businessRef = db.collection("businesses").document(business.id)
        val correctionRef = businessRef.collection("transactionCorrections").document(plan.correctionId)
        val diagnosticRef = businessRef.collection("transactionCorrectionDiagnostics").document("diag_${plan.correctionId}".take(128))
        db.runTransaction { tx ->
            // A network timeout can be reported after a committed transaction. Never label that
            // successful correction as failed; the immutable correction record is authoritative.
            if (!tx.get(correctionRef).exists()) tx.set(diagnosticRef, data)
            Unit
        }.await()
    }

    suspend fun correctPurchase(
        business: Business,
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
        operator: MemberProfile,
        deviceId: String,
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildPurchaseCorrection(
            original = original,
            supplier = supplier,
            dateMillis = dateMillis,
            billNumber = billNumber,
            inputUnit = inputUnit,
            rateBasis = rateBasis,
            rateInputPaise = rateInputPaise,
            bagCount = bagCount,
            calc = calc,
            paidNowPaise = paidNowPaise,
            paymentMode = paymentMode,
            notes = notes,
            reason = reason,
            rawVariantId = rawVariantId,
            rawVariantName = rawVariantName
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctPackedSale(
        business: Business,
        original: SaleRecord,
        retailer: PartyRecord,
        dateMillis: Long,
        pricedItemsWithCogs: List<SaleLineItem>,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        existingLinkedMovements: List<InventoryMovementRecord>,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildPackedSaleCorrection(
            original = original,
            retailer = retailer,
            dateMillis = dateMillis,
            pricedItemsWithCogs = pricedItemsWithCogs,
            calc = calc,
            paymentMode = paymentMode,
            negativeStockOverride = negativeStockOverride,
            notes = notes,
            existingLinkedMovements = existingLinkedMovements,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctRawSale(
        business: Business,
        original: SaleRecord,
        retailer: PartyRecord,
        dateMillis: Long,
        rawRateBasis: RateBasis,
        rawRateInputPaise: Long,
        calc: SaleCalcResult,
        rawCogsPaise: Long,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String,
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildRawSaleCorrection(
            original = original,
            retailer = retailer,
            dateMillis = dateMillis,
            rawRateBasis = rawRateBasis,
            rawRateInputPaise = rawRateInputPaise,
            calc = calc,
            rawCogsPaise = rawCogsPaise,
            paymentMode = paymentMode,
            negativeStockOverride = negativeStockOverride,
            notes = notes,
            reason = reason,
            rawVariantId = rawVariantId,
            rawVariantName = rawVariantName
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctExpense(
        business: Business,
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
        existingExpensePayments: List<ExpensePaymentRecord>,
        paidNowPaise: Long?,
        paymentDateMillis: Long,
        paymentReference: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildExpenseCorrection(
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
            existingExpensePayments = existingExpensePayments,
            paidNowPaise = paidNowPaise,
            paymentDateMillis = paymentDateMillis,
            paymentReference = paymentReference,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctPayment(
        business: Business,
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
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildPaymentCorrection(
            original = original,
            party = party,
            dateMillis = dateMillis,
            amountPaise = amountPaise,
            mode = mode,
            referenceNumber = referenceNumber,
            linkedInvoiceId = linkedInvoiceId,
            allocatedAmountPaise = allocatedAmountPaise,
            notes = notes,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctExpensePayment(
        business: Business,
        original: ExpensePaymentRecord,
        parentExpense: ExpenseRecord,
        allExpensePayments: List<ExpensePaymentRecord>,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildExpensePaymentCorrection(
            original = original,
            parentExpense = parentExpense,
            allExpensePayments = allExpensePayments,
            amountPaise = amountPaise,
            paymentDateMillis = paymentDateMillis,
            mode = mode,
            referenceNumber = referenceNumber,
            description = description,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctReturn(
        business: Business,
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
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildReturnCorrection(
            original = original,
            party = party,
            linkedRecordId = linkedRecordId,
            product = product,
            dateMillis = dateMillis,
            quantityGrams = quantityGrams,
            packets = packets,
            amountPaise = amountPaise,
            returnReason = returnReason,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctStockAdjustment(
        business: Business,
        original: InventoryMovementRecord,
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        adjustmentReason: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildStockAdjustmentCorrection(
            original = original,
            stockType = stockType,
            product = product,
            dateMillis = dateMillis,
            quantityGramsDelta = quantityGramsDelta,
            packetsDelta = packetsDelta,
            costPaise = costPaise,
            adjustmentReason = adjustmentReason,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctCashFlow(
        business: Business,
        original: CashFlowRecord,
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildCashFlowCorrection(
            original = original,
            flowType = flowType,
            account = account,
            dateMillis = dateMillis,
            amountPaise = amountPaise,
            notes = notes,
            reason = reason
        )
        return executeCorrection(business, plan, operator, deviceId)
    }

    suspend fun correctPackingBatch(
        business: Business,
        original: PackingBatchRecord,
        dateMillis: Long,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        existingLinkedMovements: List<InventoryMovementRecord>,
        reason: String,
        operator: MemberProfile,
        deviceId: String,
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): Result<CorrectionExecutionResult> {
        val plan = com.example.domain.TransactionCorrectionAdapters.buildPackingCorrection(
            original = original,
            dateMillis = dateMillis,
            rawLotPurchaseId = rawLotPurchaseId,
            calc = calc,
            varianceReason = varianceReason,
            notes = notes,
            existingLinkedMovements = existingLinkedMovements,
            reason = reason,
            rawVariantId = rawVariantId,
            rawVariantName = rawVariantName
        )
        return executeCorrection(business, plan, operator, deviceId)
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
        deviceId: String,
        rawVariantId: String = "",
        rawVariantName: String = ""
    ): Result<String> {
        val purchaseId = Formatters.generateId("pur")
        val path = "businesses/${business.id}/purchases/$purchaseId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(calc.acceptedGrams > 0L) { "Accepted quantity must be greater than zero." }
            require(calc.ratePerKgPaise >= 0L) { "Rate cannot be negative." }

            val bizRef = db.collection("businesses").document(business.id)
            val batch = db.batch()

            val data = auditBaseMap(business, uid, operator, deviceId)
            data["billNumber"] = billNumber.trim().take(64)
            data["supplierId"] = supplier.id
            data["supplierName"] = supplier.name
            data["rawVariantId"] = rawVariantId.take(128)
            data["rawVariantName"] = rawVariantName.take(120)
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
            data["additionalCostPaidSeparately"] = calc.additionalCostPaidSeparately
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

            // Raw Inventory Movement (+acceptedGrams at landedCostPaise)
            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            mov["stockType"] = StockType.RAW.name
            mov["movementType"] = MovementType.PURCHASE_RECEIVED.name
            mov["productId"] = rawVariantId.take(128)
            mov["productName"] = rawVariantName.ifBlank { "Raw Mungfali" }.take(120)
            mov["quantityGramsDelta"] = calc.acceptedGrams
            mov["packetsDelta"] = 0L
            mov["costPaise"] = calc.landedCostPaise
            mov["linkedRecordId"] = purchaseId
            mov["reason"] = "Purchase from ${supplier.name}"
            mov["status"] = EntryStatus.POSTED.name
            batch.set(bizRef.collection("inventoryMovements").document("mov_pur_$purchaseId"), mov)

            // Linked immediate supplier payment if paidNowPaise > 0
            if (paidNowPaise > 0L) {
                val payId = "pay_pur_$purchaseId"
                val pay = auditBaseMap(business, uid, operator, deviceId)
                pay["direction"] = PaymentDirection.SUPPLIER_PAYMENT.name
                pay["partyId"] = supplier.id
                pay["partyName"] = supplier.name
                pay["dateMillis"] = dateMillis
                pay["amountPaise"] = paidNowPaise
                pay["mode"] = paymentMode.name
                pay["account"] = PaymentAccount.fromMode(paymentMode).name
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
                summary = "Purchase ${Formatters.formatWeight(calc.acceptedGrams)} from ${supplier.name} = ${Formatters.formatRupees(calc.finalAmountPaise)} (Landed ${Formatters.formatRupees(calc.landedCostPaise)}, Paid ${Formatters.formatRupees(paidNowPaise)})"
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

    /**
     * Backward-compatible single-product packing wrapper.
     */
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
        return recordSmartPackingBatch(
            business = business,
            dateMillis = dateMillis,
            batchCode = batchCode,
            rawLotPurchaseId = rawLotPurchaseId,
            calc = calc,
            varianceReason = "",
            notes = notes,
            editedFromBatchId = "",
            operator = operator,
            deviceId = deviceId
        )
    }

    /**
     * Records a Smart Multi-Variant Packing Batch (supports 1 or many output packet sizes,
     * recoverable unused raw returned to godown, spillage/other loss, defective packets, and variance audit).
     * When editedFromBatchId is non-blank (Owner edit), atomically reverses the old batch and its movements
     * in the same Firestore WriteBatch so inventory & costing remain 100% consistent.
     */
    suspend fun recordSmartPackingBatch(
        business: Business,
        dateMillis: Long,
        batchCode: String,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        editedFromBatchId: String = "",
        operator: MemberProfile,
        deviceId: String,
        rawVariantId: String = "",
        rawVariantName: String = ""
    ): Result<String> {
        val batchId = Formatters.generateId("pck")
        val path = "businesses/${business.id}/packingBatches/$batchId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            val goodPackets = calc.variants.sumOf { it.packetsProduced }
            require(calc.rawConsumedGrams > 0L) { "Net raw consumed quantity must be > 0." }
            require(goodPackets > 0L) { "At least one good packet must be produced." }
            require(calc.variants.isNotEmpty()) { "Add at least one output product variant." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()

            // If editing an existing batch, atomically reverse the prior batch first
            if (editedFromBatchId.isNotBlank()) {
                wb.update(
                    bizRef.collection("packingBatches").document(editedFromBatchId),
                    mapOf(
                        "status" to EntryStatus.REVERSED.name,
                        "reversalReason" to "Replaced by edited batch $batchCode ($batchId)".take(300),
                        "updatedByMemberId" to operator.id,
                        "updatedByMemberName" to operator.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val single = calc.variants.singleOrNull()
            val primaryProductId = single?.productId ?: "MULTI"
            val primaryProductName = single?.productName ?: "Multi (${calc.variants.size} sizes)"
            val primaryWeight = single?.packetWeightGrams ?: 0L

            val variantMaps = calc.variants.map { v ->
                mapOf(
                    "productId" to v.productId,
                    "productName" to v.productName,
                    "packetWeightGrams" to v.packetWeightGrams,
                    "packetsProduced" to v.packetsProduced,
                    "defectivePackets" to v.defectivePackets,
                    "expectedRawGrams" to v.expectedRawGrams,
                    "rawMaterialCostPerPacketPaise" to v.rawMaterialCostPerPacketPaise,
                    "packagingCostPaise" to v.packagingCostPaise,
                    "packagingCostPerPacketPaise" to v.packagingCostPerPacketPaise,
                    "labourCostPerPacketPaise" to v.labourCostPerPacketPaise,
                    "labourCostPaise" to v.labourCostPaise,
                    "allocatedRawCostPaise" to v.allocatedRawCostPaise,
                    "allocatedTotalCostPaise" to v.allocatedTotalCostPaise,
                    "costPerPacketPaise" to v.costPerPacketPaise
                )
            }

            val data = auditBaseMap(business, uid, operator, deviceId)
            data["batchCode"] = batchCode.trim().take(64)
            data["dateMillis"] = dateMillis
            data["rawLotPurchaseId"] = rawLotPurchaseId.take(128)
            data["rawVariantId"] = rawVariantId.take(128)
            data["rawVariantName"] = rawVariantName.take(120)
            data["rawConsumedGrams"] = calc.rawConsumedGrams
            data["productId"] = primaryProductId
            data["productName"] = primaryProductName.take(120)
            data["packetWeightGrams"] = primaryWeight
            data["packetsProduced"] = goodPackets
            data["finishedNetGrams"] = calc.finishedNetGrams
            data["wastageGrams"] = calc.wastageGrams
            data["rawMaterialCostPaise"] = calc.rawMaterialCostPaise
            data["packagingCostPaise"] = calc.packagingCostPaise
            data["labourCostPaise"] = calc.labourCostPaise
            data["otherPackingCostPaise"] = calc.otherPackingCostPaise
            data["totalBatchCostPaise"] = calc.totalBatchCostPaise
            data["costPerPacketPaise"] = calc.costPerPacketPaise
            data["variants"] = variantMaps
            data["expectedRawGrams"] = calc.expectedRawGrams
            data["extraRawUsageGrams"] = calc.extraRawUsageGrams
            data["recoverableUnusedRawGrams"] = calc.recoverableUnusedRawGrams
            data["spillageLossGrams"] = calc.spillageLossGrams
            data["otherLossGrams"] = calc.otherLossGrams
            data["defectivePacketsTotal"] = calc.defectivePacketsTotal
            data["rawCostOverridden"] = calc.rawCostOverridden
            data["varianceGrams"] = calc.varianceGrams
            data["varianceReason"] = varianceReason.trim().take(300)
            data["editedFromBatchId"] = editedFromBatchId.take(128)
            data["notes"] = notes.trim().take(500)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("packingBatches").document(batchId), data)

            // Movement 1: Net Raw Consumption (-rawConsumedGrams)
            val rawMov = auditBaseMap(business, uid, operator, deviceId)
            rawMov["dateMillis"] = dateMillis
            rawMov["stockType"] = StockType.RAW.name
            rawMov["movementType"] = MovementType.PACKING_CONSUMPTION.name
            rawMov["productId"] = rawVariantId.take(128)
            rawMov["productName"] = rawVariantName.ifBlank { "Raw Mungfali" }.take(120)
            rawMov["quantityGramsDelta"] = -calc.rawConsumedGrams
            rawMov["packetsDelta"] = 0L
            rawMov["costPaise"] = -calc.rawMaterialCostPaise
            rawMov["linkedRecordId"] = batchId
            rawMov["reason"] = "Packed $primaryProductName ($goodPackets pkts; Gross ${Formatters.formatWeight(calc.grossIssuedRawGrams)} - Recov ${Formatters.formatWeight(calc.recoverableUnusedRawGrams)})"
            rawMov["status"] = EntryStatus.POSTED.name
            wb.set(bizRef.collection("inventoryMovements").document("mov_raw_$batchId"), rawMov)

            // Movement 2: Finished Produced per variant
            calc.variants.forEachIndexed { idx, v ->
                if (v.packetsProduced > 0L) {
                    val finMov = auditBaseMap(business, uid, operator, deviceId)
                    finMov["dateMillis"] = dateMillis
                    finMov["stockType"] = StockType.FINISHED.name
                    finMov["movementType"] = MovementType.FINISHED_PRODUCED.name
                    finMov["productId"] = v.productId
                    finMov["productName"] = v.productName
                    finMov["quantityGramsDelta"] = v.packetsProduced * v.packetWeightGrams
                    finMov["packetsDelta"] = v.packetsProduced
                    finMov["costPaise"] = v.allocatedTotalCostPaise
                    finMov["linkedRecordId"] = batchId
                    finMov["reason"] = "Batch $batchCode produced (${v.packetsProduced} pkts @ ${Formatters.formatRupees(v.costPerPacketPaise)}/pkt)"
                    finMov["status"] = EntryStatus.POSTED.name
                    wb.set(bizRef.collection("inventoryMovements").document("mov_fin_${batchId}_$idx"), finMov)
                }
            }

            // Movement 3: Informational recoverable raw returned (already netted out of rawConsumedGrams)
            if (calc.recoverableUnusedRawGrams > 0L) {
                val recMov = auditBaseMap(business, uid, operator, deviceId)
                recMov["dateMillis"] = dateMillis
                recMov["stockType"] = StockType.RAW.name
                recMov["movementType"] = MovementType.PACKING_RECOVERABLE_RETURN.name
                recMov["productId"] = ""
                recMov["productName"] = "Raw Mungfali"
                recMov["quantityGramsDelta"] = 0L
                recMov["packetsDelta"] = 0L
                recMov["costPaise"] = 0L
                recMov["linkedRecordId"] = batchId
                recMov["reason"] = "Recoverable unused raw ${Formatters.formatWeight(calc.recoverableUnusedRawGrams)} returned to godown ($batchCode)"
                recMov["status"] = EntryStatus.POSTED.name
                wb.set(bizRef.collection("inventoryMovements").document("mov_rec_$batchId"), recMov)
            }

            // Movement 4: Informational process loss / wastage
            if (calc.wastageGrams > 0L) {
                val wasteMov = auditBaseMap(business, uid, operator, deviceId)
                wasteMov["dateMillis"] = dateMillis
                wasteMov["stockType"] = StockType.RAW.name
                wasteMov["movementType"] = MovementType.WASTAGE.name
                wasteMov["productId"] = primaryProductId
                wasteMov["productName"] = primaryProductName.take(120)
                wasteMov["quantityGramsDelta"] = 0L
                wasteMov["packetsDelta"] = 0L
                wasteMov["costPaise"] = 0L
                wasteMov["linkedRecordId"] = batchId
                wasteMov["reason"] = "Process loss ${Formatters.formatWeight(calc.wastageGrams)} (Spillage ${Formatters.formatWeight(calc.spillageLossGrams)}, Other ${Formatters.formatWeight(calc.otherLossGrams)}) in $batchCode"
                wasteMov["status"] = EntryStatus.POSTED.name
                wb.set(bizRef.collection("inventoryMovements").document("mov_wst_$batchId"), wasteMov)
            }

            // Movement 5: Informational defective packets
            if (calc.defectivePacketsTotal > 0L) {
                val defMov = auditBaseMap(business, uid, operator, deviceId)
                defMov["dateMillis"] = dateMillis
                defMov["stockType"] = StockType.FINISHED.name
                defMov["movementType"] = MovementType.DEFECTIVE_PACKETS.name
                defMov["productId"] = primaryProductId
                defMov["productName"] = primaryProductName.take(120)
                defMov["quantityGramsDelta"] = 0L
                defMov["packetsDelta"] = 0L
                defMov["costPaise"] = 0L
                defMov["linkedRecordId"] = batchId
                defMov["reason"] = "${calc.defectivePacketsTotal} defective packet(s) excluded from saleable stock in $batchCode"
                defMov["status"] = EntryStatus.POSTED.name
                wb.set(bizRef.collection("inventoryMovements").document("mov_def_$batchId"), defMov)
            }

            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = if (editedFromBatchId.isNotBlank()) "EDIT_PACKING" else "CREATE_PACKING",
                entityType = "packingBatches",
                entityId = batchId,
                tabName = "Packing Batches",
                summary = "Packing $batchCode: ${Formatters.formatWeight(calc.rawConsumedGrams)} net raw -> $goodPackets pkts ($primaryProductName, Yield ${Formatters.formatPercent(calc.yieldPercent)})",
                reason = varianceReason.trim()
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
            val uid = businessRepo.requireBusinessOwner(business)
            require(pricedItemsWithCogs.isNotEmpty()) { "Add at least one product to save a packed sale." }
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
            data["saleType"] = SaleType.PACKED.name
            data["invoiceNumber"] = invoiceNumber.trim().take(64)
            data["retailerId"] = retailer.id
            data["retailerName"] = retailer.name
            data["dateMillis"] = dateMillis
            data["items"] = itemMaps
            data["rawQuantityGrams"] = 0L
            data["rawRateBasis"] = RateBasis.PER_KG.name
            data["rawRateInputPaise"] = 0L
            data["rawRatePerKgPaise"] = 0L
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
                mov["status"] = EntryStatus.POSTED.name
                wb.set(bizRef.collection("inventoryMovements").document("mov_sal_${saleId}_$idx"), mov)
            }

            if (calc.receivedNowPaise > 0L) {
                val payId = "pay_sal_$saleId"
                val pay = auditBaseMap(business, uid, operator, deviceId)
                pay["direction"] = PaymentDirection.RETAILER_RECEIPT.name
                pay["partyId"] = retailer.id
                pay["partyName"] = retailer.name
                pay["dateMillis"] = dateMillis
                pay["amountPaise"] = calc.receivedNowPaise
                pay["mode"] = paymentMode.name
                pay["account"] = PaymentAccount.fromMode(paymentMode).name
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
                summary = "Packed Sale $invoiceNumber to ${retailer.name}: ${calc.totalPackets} pkts = ${Formatters.formatRupees(calc.grandTotalPaise)} (Recd ${Formatters.formatRupees(calc.receivedNowPaise)})"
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

    /**
     * Records a direct Raw Mungfali Trading Sale (deducts from Raw Stock, computes FIFO Raw COGS,
     * posts to Retailer ledger, and records immediate cash/bank receipt if receivedNowPaise > 0).
     */
    suspend fun recordRawSale(
        business: Business,
        retailer: PartyRecord,
        invoiceNumber: String,
        dateMillis: Long,
        rawRateBasis: RateBasis,
        rawRateInputPaise: Long,
        calc: SaleCalcResult,
        rawCogsPaise: Long,
        paymentMode: PaymentMode,
        negativeStockOverride: Boolean,
        notes: String,
        operator: MemberProfile,
        deviceId: String,
        rawVariantId: String = "",
        rawVariantName: String = ""
    ): Result<String> {
        val saleId = Formatters.generateId("rsal")
        val path = "businesses/${business.id}/sales/$saleId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(calc.rawQuantityGrams > 0L) { "Raw sale quantity must be > 0." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()

            val data = auditBaseMap(business, uid, operator, deviceId)
            data["saleType"] = SaleType.RAW.name
            data["invoiceNumber"] = invoiceNumber.trim().take(64)
            data["retailerId"] = retailer.id
            data["retailerName"] = retailer.name
            data["dateMillis"] = dateMillis
            data["items"] = emptyList<Map<String, Any>>()
            data["rawQuantityGrams"] = calc.rawQuantityGrams
            data["rawVariantId"] = rawVariantId.take(128)
            data["rawVariantName"] = rawVariantName.take(120)
            data["rawRateBasis"] = rawRateBasis.name
            data["rawRateInputPaise"] = maxOf(0L, rawRateInputPaise)
            data["rawRatePerKgPaise"] = calc.rawRatePerKgPaise
            data["totalPackets"] = 0L
            data["totalWeightGrams"] = calc.rawQuantityGrams
            data["grossAmountPaise"] = calc.grossAmountPaise
            data["discountPaise"] = calc.discountPaise
            data["deliveryChargePaise"] = calc.deliveryChargePaise
            data["taxPaise"] = calc.taxPaise
            data["netSaleAmountPaise"] = calc.netSaleAmountPaise
            data["grandTotalPaise"] = calc.grandTotalPaise
            data["receivedNowPaise"] = calc.receivedNowPaise
            data["paymentMode"] = paymentMode.name
            data["cogsPaise"] = maxOf(0L, rawCogsPaise)
            data["negativeStockOverride"] = negativeStockOverride
            data["notes"] = notes.trim().take(500)
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("sales").document(saleId), data)

            // Raw stock deduction movement
            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            mov["stockType"] = StockType.RAW.name
            mov["movementType"] = MovementType.RAW_SALE_DISPATCHED.name
            mov["productId"] = rawVariantId.take(128)
            mov["productName"] = rawVariantName.ifBlank { "Raw Mungfali" }.take(120)
            mov["quantityGramsDelta"] = -calc.rawQuantityGrams
            mov["packetsDelta"] = 0L
            mov["costPaise"] = -maxOf(0L, rawCogsPaise)
            mov["linkedRecordId"] = saleId
            mov["reason"] = "Raw Sale $invoiceNumber to ${retailer.name}"
            mov["status"] = EntryStatus.POSTED.name
            wb.set(bizRef.collection("inventoryMovements").document("mov_rsal_$saleId"), mov)

            if (calc.receivedNowPaise > 0L) {
                val payId = "pay_sal_$saleId"
                val pay = auditBaseMap(business, uid, operator, deviceId)
                pay["direction"] = PaymentDirection.RETAILER_RECEIPT.name
                pay["partyId"] = retailer.id
                pay["partyName"] = retailer.name
                pay["dateMillis"] = dateMillis
                pay["amountPaise"] = calc.receivedNowPaise
                pay["mode"] = paymentMode.name
                pay["account"] = PaymentAccount.fromMode(paymentMode).name
                pay["referenceNumber"] = invoiceNumber.trim().take(80)
                pay["linkedInvoiceId"] = saleId
                pay["allocatedAmountPaise"] = minOf(calc.receivedNowPaise, calc.grandTotalPaise)
                pay["notes"] = "Received with raw sale $invoiceNumber"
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
                action = "CREATE_RAW_SALE",
                entityType = "sales",
                entityId = saleId,
                tabName = "Sales",
                summary = "Raw Sale $invoiceNumber to ${retailer.name}: ${Formatters.formatWeight(calc.rawQuantityGrams)} @ ${Formatters.formatRupees(calc.rawRatePerKgPaise)}/kg = ${Formatters.formatRupees(calc.grandTotalPaise)}"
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
            val uid = businessRepo.requireBusinessOwner(business)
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
            data["account"] = PaymentAccount.fromMode(mode).name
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

    /**
     * Records an ExpenseRecord (accrual cost) AND optionally an immediate ExpensePaymentRecord
     * (cash/bank outflow) if paidNowPaise > 0. Supports Full Paid, Partial Payment, or Unpaid (Pay Later).
     */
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
        deviceId: String,
        paidNowPaise: Long = amountPaise,
        paymentDateMillis: Long = dateMillis,
        paymentReference: String = ""
    ): Result<String> {
        val expId = Formatters.generateId("exp")
        val path = "businesses/${business.id}/expenses/$expId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(amountPaise > 0L) { "Expense amount must be greater than zero." }
            require(category.trim().isNotEmpty()) { "Expense category is required." }
            val safePaidNow = paidNowPaise.coerceIn(0L, amountPaise)
            val statusEnum = when {
                safePaidNow >= amountPaise -> ExpensePaymentStatus.PAID
                safePaidNow > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
                else -> ExpensePaymentStatus.UNPAID
            }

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
            data["paymentStatus"] = statusEnum.name
            data["paidAmountPaise"] = safePaidNow
            data["status"] = EntryStatus.POSTED.name
            data["reversalReason"] = ""
            data["updatedByMemberId"] = operator.id
            data["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("expenses").document(expId), data)

            // Create dedicated ExpensePaymentRecord only for actual money paid now!
            if (safePaidNow > 0L) {
                val epayId = "epay_init_$expId"
                val epay = auditBaseMap(business, uid, operator, deviceId)
                epay["expenseId"] = expId
                epay["expenseCategory"] = category.trim().take(80)
                epay["partyId"] = partyId.take(128)
                epay["partyName"] = partyName.take(120)
                epay["dateMillis"] = paymentDateMillis
                epay["amountPaise"] = safePaidNow
                epay["mode"] = mode.name
                epay["account"] = PaymentAccount.fromMode(mode).name
                epay["referenceNumber"] = paymentReference.trim().take(80)
                epay["description"] = description.trim().ifBlank { "Payment for ${category.trim()}" }.take(300)
                epay["status"] = EntryStatus.POSTED.name
                epay["reversalReason"] = ""
                epay["updatedByMemberId"] = operator.id
                epay["updatedByMemberName"] = operator.name
                wb.set(bizRef.collection("expensePayments").document(epayId), epay)
            }

            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_EXPENSE",
                entityType = "expenses",
                entityId = expId,
                tabName = "Expenses",
                summary = "Expense ${category.trim()}: ${Formatters.formatRupees(amountPaise)} (${statusEnum.name}, Paid ${Formatters.formatRupees(safePaidNow)} via ${mode.name})"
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

    /**
     * Records an actual subsequent payment (partial or full) against an existing ExpenseRecord.
     * Atomically creates a unique ExpensePaymentRecord and updates the parent ExpenseRecord's
     * paidAmountPaise and paymentStatus.
     */
    suspend fun recordExpensePayment(
        business: Business,
        expense: ExpenseRecord,
        existingPaidPaise: Long,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val epayId = Formatters.generateId("epay")
        val path = "businesses/${business.id}/expensePayments/$epayId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(amountPaise > 0L) { "Payment amount must be greater than zero." }
            val remaining = maxOf(0L, expense.amountPaise - existingPaidPaise)
            require(amountPaise <= remaining) { "Payment exceeds outstanding expense balance (${Formatters.formatRupees(remaining)})." }

            val newPaidTotal = existingPaidPaise + amountPaise
            val newStatus = if (newPaidTotal >= expense.amountPaise) ExpensePaymentStatus.PAID else ExpensePaymentStatus.PARTIALLY_PAID

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()

            val epay = auditBaseMap(business, uid, operator, deviceId)
            epay["expenseId"] = expense.id
            epay["expenseCategory"] = expense.category.take(80)
            epay["partyId"] = expense.partyId.take(128)
            epay["partyName"] = expense.partyName.take(120)
            epay["dateMillis"] = paymentDateMillis
            epay["amountPaise"] = amountPaise
            epay["mode"] = mode.name
            epay["account"] = PaymentAccount.fromMode(mode).name
            epay["referenceNumber"] = referenceNumber.trim().take(80)
            epay["description"] = description.trim().ifBlank { "Settlement for ${expense.category}" }.take(300)
            epay["status"] = EntryStatus.POSTED.name
            epay["reversalReason"] = ""
            epay["updatedByMemberId"] = operator.id
            epay["updatedByMemberName"] = operator.name
            wb.set(bizRef.collection("expensePayments").document(epayId), epay)

            wb.update(
                bizRef.collection("expenses").document(expense.id),
                mapOf(
                    "paymentStatus" to newStatus.name,
                    "paidAmountPaise" to newPaidTotal,
                    "updatedByMemberId" to operator.id,
                    "updatedByMemberName" to operator.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "CREATE_EXPENSE_PAYMENT",
                entityType = "expensePayments",
                entityId = epayId,
                tabName = "Expenses",
                summary = "Paid ${Formatters.formatRupees(amountPaise)} for ${expense.category} (${mode.name}) -> ${newStatus.name}"
            )

            wb.commit().await()
            Result.success(epayId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Resolves a legacy ExpenseRecord (created before the separate ExpensePayment ledger):
     * - markAsPaid=true: creates an idempotent ExpensePaymentRecord (epay_leg_<expenseId>) and marks PAID.
     * - markAsPaid=false: marks UNPAID (zero cash/bank reduction until paid later).
     */
    suspend fun resolveLegacyExpense(
        business: Business,
        expense: ExpenseRecord,
        markAsPaid: Boolean,
        paymentMode: PaymentMode,
        paymentDateMillis: Long,
        operator: MemberProfile,
        deviceId: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/expenses/${expense.id}"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            if (markAsPaid) {
                val epayId = "epay_leg_${expense.id}"
                val epay = auditBaseMap(business, uid, operator, deviceId)
                epay["expenseId"] = expense.id
                epay["expenseCategory"] = expense.category.take(80)
                epay["partyId"] = expense.partyId.take(128)
                epay["partyName"] = expense.partyName.take(120)
                epay["dateMillis"] = paymentDateMillis
                epay["amountPaise"] = expense.amountPaise
                epay["mode"] = paymentMode.name
                epay["account"] = PaymentAccount.fromMode(paymentMode).name
                epay["referenceNumber"] = ""
                epay["description"] = "Confirmed legacy expense payment (${expense.category})"
                epay["status"] = EntryStatus.POSTED.name
                epay["reversalReason"] = ""
                epay["updatedByMemberId"] = operator.id
                epay["updatedByMemberName"] = operator.name
                wb.set(bizRef.collection("expensePayments").document(epayId), epay)

                wb.update(
                    bizRef.collection("expenses").document(expense.id),
                    mapOf(
                        "paymentStatus" to ExpensePaymentStatus.PAID.name,
                        "paidAmountPaise" to expense.amountPaise,
                        "updatedByMemberId" to operator.id,
                        "updatedByMemberName" to operator.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                wb.update(
                    bizRef.collection("expenses").document(expense.id),
                    mapOf(
                        "paymentStatus" to ExpensePaymentStatus.UNPAID.name,
                        "paidAmountPaise" to 0L,
                        "updatedByMemberId" to operator.id,
                        "updatedByMemberName" to operator.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            wb.enqueueAuditAndSync(
                business = business,
                uid = uid,
                operator = operator,
                deviceId = deviceId,
                action = "RESOLVE_LEGACY_EXPENSE",
                entityType = "expenses",
                entityId = expense.id,
                tabName = "Expenses",
                summary = "Legacy expense ${expense.category} (${Formatters.formatRupees(expense.amountPaise)}) confirmed ${if (markAsPaid) "PAID (${paymentMode.name})" else "UNPAID"}",
                syncIdSuffix = "_leg"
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
            val uid = businessRepo.requireBusinessOwner(business)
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

            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            when (returnType) {
                ReturnType.PURCHASE_RETURN -> {
                    mov["stockType"] = StockType.RAW.name
                    mov["movementType"] = MovementType.PURCHASE_RETURN.name
                    mov["productId"] = ""
                    mov["productName"] = "Raw Mungfali"
                    mov["quantityGramsDelta"] = -maxOf(0L, quantityGrams)
                    mov["packetsDelta"] = 0L
                    mov["costPaise"] = -amountPaise
                }
                ReturnType.RAW_SALE_RETURN -> {
                    mov["stockType"] = StockType.RAW.name
                    mov["movementType"] = MovementType.RAW_SALES_RETURN.name
                    mov["productId"] = ""
                    mov["productName"] = "Raw Mungfali"
                    mov["quantityGramsDelta"] = maxOf(0L, quantityGrams)
                    mov["packetsDelta"] = 0L
                    mov["costPaise"] = amountPaise
                }
                ReturnType.SALE_RETURN -> {
                    mov["stockType"] = StockType.FINISHED.name
                    mov["movementType"] = MovementType.SALES_RETURN.name
                    mov["productId"] = product?.id.orEmpty()
                    mov["productName"] = product?.name.orEmpty()
                    mov["quantityGramsDelta"] = maxOf(0L, packets) * (product?.packetWeightGrams ?: 0L)
                    mov["packetsDelta"] = maxOf(0L, packets)
                    mov["costPaise"] = amountPaise
                }
            }
            mov["linkedRecordId"] = retId
            mov["reason"] = reason.trim().take(300)
            mov["status"] = EntryStatus.POSTED.name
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
        deviceId: String,
        rawVariantId: String = "",
        rawVariantName: String = ""
    ): Result<String> {
        val movId = Formatters.generateId("adj")
        val path = "businesses/${business.id}/inventoryMovements/$movId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(reason.trim().length >= 3) { "A clear reason is mandatory for stock adjustments." }
            require(quantityGramsDelta != 0L || packetsDelta != 0L) { "Adjustment quantity cannot be zero." }

            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val mov = auditBaseMap(business, uid, operator, deviceId)
            mov["dateMillis"] = dateMillis
            mov["stockType"] = stockType.name
            mov["movementType"] = MovementType.STOCK_ADJUSTMENT.name
            mov["productId"] = if (stockType == StockType.RAW) rawVariantId.take(128) else product?.id.orEmpty()
            mov["productName"] = if (stockType == StockType.RAW) rawVariantName.ifBlank { "Raw Mungfali" }.take(120) else (product?.name ?: "Raw Mungfali")
            mov["quantityGramsDelta"] = quantityGramsDelta
            mov["packetsDelta"] = packetsDelta
            mov["costPaise"] = costPaise
            mov["linkedRecordId"] = ""
            mov["reason"] = reason.trim().take(300)
            mov["status"] = EntryStatus.POSTED.name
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
            val uid = businessRepo.requireBusinessOwner(business)
            require(amountPaise > 0L) { "Amount must be greater than zero." }
            val safeAccount = if (account == "BANK") "BANK" else "CASH"
            val bizRef = db.collection("businesses").document(business.id)
            val wb = db.batch()
            val data = auditBaseMap(business, uid, operator, deviceId)
            data["flowType"] = flowType.name
            data["account"] = safeAccount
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
                summary = "${flowType.name} ($safeAccount): ${Formatters.formatRupees(amountPaise)}"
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
     * Owner-only auditable reversal: marks an entry REVERSED without deleting history.
     * Also reverses any linked immediate PaymentRecord (for purchases/sales) or linked ExpensePaymentRecords
     * (for expenses) so cash/bank reconciliation remains 100% consistent after reversal.
     */
    suspend fun reverseEntry(
        business: Business,
        collectionName: String,
        docId: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String,
        linkedExpensePaymentsToReverse: List<ExpensePaymentRecord> = emptyList(),
        linkedMovementIdsToReverse: List<String> = emptyList(),
        remainingExpensePaidAfterDeletePaise: Long? = null
    ): Result<Unit> {
        val path = "businesses/${business.id}/$collectionName/$docId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(reason.trim().length >= 3) { "Provide a clear reversal reason." }

            val cleanReason = reason.trim().take(300)
            require(collectionName in setOf("purchases", "sales", "packingBatches", "payments", "expenses", "expensePayments", "returns", "cashFlows", "inventoryMovements")) {
                "This entry type cannot be deleted."
            }
            val bizRef = db.collection("businesses").document(business.id)
            val targetRef = bizRef.collection(collectionName).document(docId)

            // Transactions read the entry and every deterministic linked document before writing.
            // This prevents a stale client from reversing a payment, movement or parent twice.
            db.runTransaction { tx ->
                val target = tx.get(targetRef)
                require(target.exists()) { "Entry no longer exists." }
                require(target.getString("status") == EntryStatus.POSTED.name) { "Entry was already deleted." }
                if (collectionName == "inventoryMovements") {
                    require(target.getString("movementType") == MovementType.STOCK_ADJUSTMENT.name) {
                        "Linked inventory movements must be reversed via their parent transaction."
                    }
                }

                val parentExpenseId = if (collectionName == "expensePayments") target.getString("expenseId").orEmpty() else ""
                val parentExpenseRef = if (parentExpenseId.isNotBlank()) bizRef.collection("expenses").document(parentExpenseId) else null
                val parentExpenseSnap = parentExpenseRef?.let { tx.get(it) }

                val linkedRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                if (collectionName == "purchases" || collectionName == "sales") {
                    val payId = if (collectionName == "purchases") "pay_pur_$docId" else "pay_sal_$docId"
                    linkedRefs += bizRef.collection("payments").document(payId)
                }
                if (collectionName == "expenses") {
                    linkedExpensePaymentsToReverse.filter { EntryStatus.fromRaw(it.status) == EntryStatus.POSTED }
                        .forEach { linkedRefs += bizRef.collection("expensePayments").document(it.id) }
                }
                if (collectionName != "inventoryMovements") {
                    linkedMovementIdsToReverse.distinct().forEach { movementId ->
                        linkedRefs += bizRef.collection("inventoryMovements").document(movementId)
                    }
                }
                // All reads must occur before the first write in a Firestore transaction.
                val linkedSnapshots = linkedRefs.distinctBy { it.path }.associateWith { tx.get(it) }
                val relatedIds = mutableListOf<String>()
                val targetUpdate: Map<String, Any> = when (collectionName) {
                    "cashFlows", "inventoryMovements" -> mapOf(
                        "status" to EntryStatus.REVERSED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    else -> mapOf(
                        "status" to EntryStatus.REVERSED.name,
                        "reversalReason" to cleanReason,
                        "updatedByMemberId" to operator.id,
                        "updatedByMemberName" to operator.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                }
                fun reverseLinked(ref: com.google.firebase.firestore.DocumentReference) {
                    val snap = linkedSnapshots.getValue(ref)
                    if (snap.exists() && snap.getString("status") == EntryStatus.POSTED.name) {
                        val update = if (ref.path.contains("/inventoryMovements/")) {
                            mapOf("status" to EntryStatus.REVERSED.name, "updatedAt" to FieldValue.serverTimestamp())
                        } else {
                            mapOf(
                                "status" to EntryStatus.REVERSED.name,
                                "reversalReason" to "Parent $collectionName deleted: $cleanReason".take(300),
                                "updatedByMemberId" to operator.id,
                                "updatedByMemberName" to operator.name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        }
                        tx.update(ref, update)
                        relatedIds += ref.id
                    }
                }
                tx.update(targetRef, targetUpdate)
                linkedSnapshots.keys.forEach(::reverseLinked)

                if (parentExpenseRef != null && parentExpenseSnap != null && parentExpenseSnap.exists() && parentExpenseSnap.getString("status") == EntryStatus.POSTED.name) {
                    val expTotal = parentExpenseSnap.getLong("amountPaise") ?: 0L
                    val deletedAmt = target.getLong("amountPaise") ?: 0L
                    val newPaid = (remainingExpensePaidAfterDeletePaise ?: maxOf(0L, (parentExpenseSnap.getLong("paidAmountPaise") ?: 0L) - deletedAmt)).coerceIn(0L, expTotal)
                    val newPayStatus = when {
                        newPaid >= expTotal && expTotal > 0L -> ExpensePaymentStatus.PAID
                        newPaid > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
                        else -> ExpensePaymentStatus.UNPAID
                    }
                    tx.update(
                        parentExpenseRef,
                        mapOf(
                            "paidAmountPaise" to newPaid,
                            "paymentStatus" to newPayStatus.name,
                            "updatedByMemberId" to operator.id,
                            "updatedByMemberName" to operator.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    relatedIds += parentExpenseId
                }

                val logId = Formatters.generateId("log")
                val before = auditSnapshot(target.data ?: emptyMap())
                val after = before + mapOf("status" to EntryStatus.REVERSED.name, "reversalReason" to cleanReason)
                val log = auditBaseMap(business, uid, operator, deviceId)
                log["action"] = "DELETE_ENTRY"
                log["entityType"] = collectionName
                log["entityId"] = docId
                log["summary"] = "Deleted $collectionName/$docId by ${operator.name}".take(300)
                log["reason"] = cleanReason
                log["originalSnapshot"] = before
                log["correctedSnapshot"] = after
                log["relatedTransactionIds"] = relatedIds
                tx.set(bizRef.collection("auditLogs").document(logId), log)
                tx.set(bizRef.collection("syncQueue").document("${collectionName}_${docId}_delete_${Formatters.generateId("s")}".take(120)), mapOf(
                    "businessId" to business.id, "memberUids" to business.memberUids, "tabName" to "Activity Log",
                    "entityType" to collectionName, "entityId" to docId, "syncStatus" to SyncStatus.PENDING.name,
                    "retryCount" to 0L, "lastError" to "", "lastSyncedAtMillis" to 0L,
                    "payloadSummary" to "Deleted $collectionName/$docId", "createdByUid" to uid, "deviceId" to deviceId,
                    "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
                ))
                Unit
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Owner-only auditable restore: restores a REVERSED entry and its deterministic linked records
     * back to POSTED, incrementing correctionVersion and writing immutable audit & correction records.
     */
    suspend fun restoreEntry(
        business: Business,
        collectionName: String,
        docId: String,
        reason: String,
        operator: MemberProfile,
        deviceId: String,
        linkedExpensePaymentsToRestore: List<ExpensePaymentRecord> = emptyList(),
        linkedMovementIdsToRestore: List<String> = emptyList(),
        restoredExpensePaidPaise: Long? = null
    ): Result<Unit> {
        val path = "businesses/${business.id}/$collectionName/$docId"
        return try {
            val uid = businessRepo.requireBusinessOwner(business)
            require(reason.trim().length >= 3) { "Provide a clear restore reason." }
            val cleanReason = reason.trim().take(300)
            require(collectionName in setOf("purchases", "sales", "packingBatches", "payments", "expenses", "expensePayments", "returns", "cashFlows", "inventoryMovements")) {
                "This entry type cannot be restored."
            }

            val bizRef = db.collection("businesses").document(business.id)
            val targetRef = bizRef.collection(collectionName).document(docId)
            val correctionId = Formatters.generateId("cor")
            val correctionRef = bizRef.collection("transactionCorrections").document(correctionId)

            db.runTransaction { tx ->
                val target = tx.get(targetRef)
                require(target.exists()) { "Entry no longer exists." }
                require(target.getString("status") == EntryStatus.REVERSED.name) { "Only deleted/reversed entries can be restored." }
                if (collectionName == "inventoryMovements") {
                    require(target.getString("movementType") == MovementType.STOCK_ADJUSTMENT.name) {
                        "Linked inventory movements must be restored via their parent transaction."
                    }
                }

                val currentVersion = target.getLong("correctionVersion") ?: 0L
                val nextVersion = currentVersion + 1L

                val parentExpenseId = if (collectionName == "expensePayments") target.getString("expenseId").orEmpty() else ""
                val parentExpenseRef = if (parentExpenseId.isNotBlank()) bizRef.collection("expenses").document(parentExpenseId) else null
                val parentExpenseSnap = parentExpenseRef?.let { tx.get(it) }

                val linkedRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
                if (collectionName == "purchases" || collectionName == "sales") {
                    val payId = if (collectionName == "purchases") "pay_pur_$docId" else "pay_sal_$docId"
                    linkedRefs += bizRef.collection("payments").document(payId)
                }
                if (collectionName == "expenses") {
                    linkedExpensePaymentsToRestore.filter { EntryStatus.fromRaw(it.status) == EntryStatus.REVERSED }
                        .forEach { linkedRefs += bizRef.collection("expensePayments").document(it.id) }
                }
                if (collectionName != "inventoryMovements") {
                    linkedMovementIdsToRestore.distinct().forEach { movementId ->
                        linkedRefs += bizRef.collection("inventoryMovements").document(movementId)
                    }
                }
                val linkedSnapshots = linkedRefs.distinctBy { it.path }.associateWith { tx.get(it) }
                val relatedIds = mutableListOf(docId)

                val targetUpdate: Map<String, Any> = when (collectionName) {
                    "cashFlows", "inventoryMovements" -> mapOf(
                        "status" to EntryStatus.POSTED.name,
                        "correctionVersion" to nextVersion,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    else -> mapOf(
                        "status" to EntryStatus.POSTED.name,
                        "reversalReason" to "",
                        "correctionVersion" to nextVersion,
                        "updatedByMemberId" to operator.id,
                        "updatedByMemberName" to operator.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                }
                tx.update(targetRef, targetUpdate)

                linkedSnapshots.forEach { (ref, snap) ->
                    if (snap.exists() && snap.getString("status") == EntryStatus.REVERSED.name) {
                        val update = if (ref.path.contains("/inventoryMovements/")) {
                            mapOf("status" to EntryStatus.POSTED.name, "updatedAt" to FieldValue.serverTimestamp())
                        } else {
                            val linkedVersion = (snap.getLong("correctionVersion") ?: 0L) + 1L
                            mapOf(
                                "status" to EntryStatus.POSTED.name,
                                "reversalReason" to "",
                                "correctionVersion" to linkedVersion,
                                "updatedByMemberId" to operator.id,
                                "updatedByMemberName" to operator.name,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        }
                        tx.update(ref, update)
                        relatedIds += ref.id
                    }
                }

                if (parentExpenseRef != null && parentExpenseSnap != null && parentExpenseSnap.exists() && parentExpenseSnap.getString("status") == EntryStatus.POSTED.name) {
                    val expTotal = parentExpenseSnap.getLong("amountPaise") ?: 0L
                    val restoredAmt = target.getLong("amountPaise") ?: 0L
                    val newPaid = (restoredExpensePaidPaise ?: ((parentExpenseSnap.getLong("paidAmountPaise") ?: 0L) + restoredAmt)).coerceIn(0L, expTotal)
                    val newPayStatus = when {
                        newPaid >= expTotal && expTotal > 0L -> ExpensePaymentStatus.PAID
                        newPaid > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
                        else -> ExpensePaymentStatus.UNPAID
                    }
                    tx.update(
                        parentExpenseRef,
                        mapOf(
                            "paidAmountPaise" to newPaid,
                            "paymentStatus" to newPayStatus.name,
                            "updatedByMemberId" to operator.id,
                            "updatedByMemberName" to operator.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    relatedIds += parentExpenseId
                }

                val before = auditSnapshot(target.data ?: emptyMap())
                val after = before + mapOf(
                    "status" to EntryStatus.POSTED.name,
                    "reversalReason" to "",
                    "correctionVersion" to nextVersion.toString()
                )
                val distinctRelated = relatedIds.distinct().take(100)
                val correction = auditBaseMap(business, uid, operator, deviceId)
                correction.putAll(mapOf(
                    "entityType" to collectionName,
                    "entityId" to docId,
                    "expectedVersion" to currentVersion,
                    "appliedVersion" to nextVersion,
                    "requestHash" to "restore_${collectionName}_${docId}_v$nextVersion",
                    "relatedTransactionIds" to distinctRelated,
                    "originalSnapshot" to before,
                    "correctedSnapshot" to after,
                    "reason" to cleanReason
                ))
                tx.set(correctionRef, correction)

                val log = auditBaseMap(business, uid, operator, deviceId)
                log["action"] = "RESTORE_ENTRY"
                log["entityType"] = collectionName
                log["entityId"] = docId
                log["summary"] = "Restored $collectionName/$docId (v$nextVersion) by ${operator.name}".take(300)
                log["reason"] = cleanReason
                log["originalSnapshot"] = before
                log["correctedSnapshot"] = after
                log["relatedTransactionIds"] = distinctRelated
                tx.set(bizRef.collection("auditLogs").document("log_$correctionId".take(128)), log)
                tx.set(bizRef.collection("syncQueue").document("${collectionName}_${docId}_restore_v$nextVersion".take(120)), mapOf(
                    "businessId" to business.id, "memberUids" to business.memberUids, "tabName" to "Activity Log",
                    "entityType" to collectionName, "entityId" to docId, "syncStatus" to SyncStatus.PENDING.name,
                    "retryCount" to 0L, "lastError" to "", "lastSyncedAtMillis" to 0L,
                    "payloadSummary" to "Restored $collectionName/$docId v$nextVersion", "createdByUid" to uid, "deviceId" to deviceId,
                    "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
                ))
                Unit
            }.await()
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
            val uid = businessRepo.requireBusinessOwner(business)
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
            val uid = businessRepo.requireBusinessOwner(business)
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
