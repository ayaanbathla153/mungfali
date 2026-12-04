package com.example.domain

import java.security.MessageDigest

enum class CorrectableTransactionType(val collection: String) {
    PURCHASE("purchases"), SALE("sales"), PACKING("packingBatches"), PAYMENT("payments"),
    EXPENSE("expenses"), EXPENSE_PAYMENT("expensePayments"), RETURN("returns"),
    STOCK_ADJUSTMENT("inventoryMovements"), CASH_FLOW("cashFlows")
}

/** A typed adapter is required for each form in Phase 1B; raw UI maps may not call the executor. */
interface TypedCorrectionPlan {
    val type: CorrectableTransactionType
    val transactionId: String
    val expectedVersion: Long
    val correctionId: String
    val reason: String
    val replacement: Map<String, Any>
    val linkedEffects: List<CorrectionLinkedEffect>
}

enum class CorrectionEffectOperation {
    UPSERT,
    REVERSE,
    UPDATE_EXISTING
}

data class CorrectionLinkedEffect(
    val collection: String,
    val documentId: String,
    val replacement: Map<String, Any>,
    val operation: CorrectionEffectOperation = CorrectionEffectOperation.UPSERT
)

data class TransactionCorrectionPlan(
    override val type: CorrectableTransactionType,
    override val transactionId: String,
    override val expectedVersion: Long,
    override val correctionId: String,
    override val reason: String,
    override val replacement: Map<String, Any>,
    override val linkedEffects: List<CorrectionLinkedEffect>
) : TypedCorrectionPlan {
    val nextVersion: Long get() = expectedVersion + 1L
    val requestHash: String get() = CorrectionPlanner.requestHash(this)
}

data class CorrectionExecutionResult(
    val correctionId: String,
    val appliedVersion: Long,
    val replayed: Boolean
)

object CorrectionPlanner {
    const val MAX_WRITES = 450 // Leaves headroom below Firestore's 500-write transaction limit.
    private val immutable = setOf("businessId", "memberUids", "createdAt", "createdByUid", "createdByMemberId", "createdByMemberName", "status", "correctionVersion", "updatedAt", "updatedByMemberId", "updatedByMemberName")

    fun validate(plan: TypedCorrectionPlan) {
        require(plan.transactionId.isNotBlank() && plan.correctionId.isNotBlank()) { "Transaction and correction IDs are required." }
        require(plan.expectedVersion >= 0L) { "Invalid correction version." }
        require(plan.reason.trim().length >= 3) { "Provide a correction reason." }
        require(plan.replacement.keys.none { it in immutable }) { "Identity, status and audit fields are controlled by the correction executor." }
        require(plan.linkedEffects.all { effect -> effect.replacement.keys.none { it in immutable } }) { "Linked effect identity, status and audit fields are controlled by the correction executor." }
        require(plan.linkedEffects.all { it.collection.isNotBlank() && it.documentId.isNotBlank() }) { "Linked effects need stable document IDs." }
        require(plan.linkedEffects.map { "${it.collection}/${it.documentId}" }.distinct().size == plan.linkedEffects.size) { "A linked effect may only be corrected once." }
        require(2 + plan.linkedEffects.size * 2 <= MAX_WRITES) { "Correction is too large for one atomic transaction." }
    }

    fun effectId(rootTransactionId: String, effectKind: String, ordinal: Int = 0): String =
        "eff_${rootTransactionId}_${effectKind}_$ordinal".take(128)

    fun requestHash(plan: TypedCorrectionPlan): String {
        val raw = buildString {
            append(plan.type.collection).append('|').append(plan.transactionId).append('|').append(plan.expectedVersion).append('|')
            append(plan.replacement.toSortedMap().entries.joinToString { "${it.key}=${it.value}" })
            plan.linkedEffects.sortedBy { "${it.collection}/${it.documentId}" }.forEach { effect ->
                append('|').append(effect.operation.name).append(':').append(effect.collection).append('/').append(effect.documentId).append(':')
                append(effect.replacement.toSortedMap().entries.joinToString { "${it.key}=${it.value}" })
            }
        }
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun auditSnapshot(values: Map<String, Any>): Map<String, String> =
        values.filterKeys { it !in setOf("createdAt", "updatedAt") }.mapValues { it.value.toString().take(2_000) }
}
