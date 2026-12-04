package com.example

import com.example.domain.CorrectableTransactionType
import com.example.domain.CorrectionLinkedEffect
import com.example.domain.CorrectionPlanner
import com.example.domain.TransactionCorrectionPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TransactionCorrectionPlannerTest {
    private fun plan(version: Long = 0L, correctionId: String = "cor_1") = TransactionCorrectionPlan(
        CorrectableTransactionType.PURCHASE, "pur_1", version, correctionId, "Correct purchase rate",
        mapOf("ratePerKgPaise" to 12_500L),
        listOf(CorrectionLinkedEffect("inventoryMovements", "mov_pur_pur_1", mapOf("costPaise" to 125_000L)))
    )

    @Test fun `retries retain a deterministic request hash and effect id`() {
        val first = plan()
        val retry = plan()
        assertEquals(first.requestHash, retry.requestHash)
        assertEquals(CorrectionPlanner.effectId("pur_1", "raw"), CorrectionPlanner.effectId("pur_1", "raw"))
    }

    @Test fun `re-edit version changes request hash`() {
        assertNotEquals(plan(0).requestHash, plan(1).requestHash)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects duplicate effects before writes`() {
        CorrectionPlanner.validate(plan().copy(linkedEffects = listOf(
            CorrectionLinkedEffect("inventoryMovements", "mov_pur_pur_1", emptyMap()),
            CorrectionLinkedEffect("inventoryMovements", "mov_pur_pur_1", emptyMap())
        )))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects identity mutation before writes`() {
        CorrectionPlanner.validate(plan().copy(replacement = mapOf("businessId" to "other")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects plans that cannot fit in one transaction`() {
        CorrectionPlanner.validate(plan().copy(linkedEffects = (0..224).map {
            CorrectionLinkedEffect("inventoryMovements", "mov_$it", emptyMap())
        }))
    }
}
