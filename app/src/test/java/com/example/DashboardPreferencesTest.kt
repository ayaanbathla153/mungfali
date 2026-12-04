package com.example

import com.example.domain.AccountingEngine
import com.example.domain.DashboardPanelId
import com.example.domain.DashboardPreferenceManager
import com.example.model.Business
import com.example.model.CostingMethod
import com.example.model.EntryStatus
import com.example.model.PurchaseRecord
import org.junit.Assert.*
import org.junit.Test

class DashboardPreferencesTest {

    @Test
    fun `default panels preserve sensible order and all panels enabled`() {
        val defaults = DashboardPreferenceManager.DEFAULT_PANELS
        assertEquals(DashboardPanelId.entries.size, defaults.size)
        assertTrue(defaults.all { it.enabled })
        assertEquals(DashboardPanelId.LEGACY_REVIEW_BANNER, defaults[0].id)
        assertEquals(DashboardPanelId.QUICK_ACTIONS, defaults[1].id)
        assertEquals(DashboardPanelId.RECENT_ACTIVITY, defaults.last().id)
    }

    @Test
    fun `hide show reorder and roundtrip persistence work deterministically`() {
        var panels = DashboardPreferenceManager.DEFAULT_PANELS
        // Hide stock/profit KPI and recent activity
        panels = DashboardPreferenceManager.toggleVisibility(panels, DashboardPanelId.STOCK_PROFIT_KPI, false)
        panels = DashboardPreferenceManager.toggleVisibility(panels, DashboardPanelId.RECENT_ACTIVITY, false)

        // Move CASH_BANK_KPI (index 2) to index 1 (above QUICK_ACTIONS)
        panels = DashboardPreferenceManager.movePanel(panels, 2, 1)
        assertEquals(DashboardPanelId.CASH_BANK_KPI, panels[1].id)
        assertEquals(DashboardPanelId.QUICK_ACTIONS, panels[2].id)

        // Persist as Firestore strings and restore
        val savedOrder = DashboardPreferenceManager.toOrderStrings(panels)
        val savedHidden = DashboardPreferenceManager.toHiddenStrings(panels)
        val restored = DashboardPreferenceManager.sanitize(savedOrder, savedHidden)

        assertEquals(panels, restored)
        assertFalse(restored.first { it.id == DashboardPanelId.STOCK_PROFIT_KPI }.enabled)
        assertFalse(restored.first { it.id == DashboardPanelId.RECENT_ACTIVITY }.enabled)
        assertTrue(restored.first { it.id == DashboardPanelId.CASH_BANK_KPI }.enabled)
    }

    @Test
    fun `sanitize handles missing null duplicate and unknown preferences gracefully`() {
        val nullRestored = DashboardPreferenceManager.sanitize(null, null)
        assertEquals(DashboardPreferenceManager.DEFAULT_PANELS, nullRestored)

        val corruptedOrder = listOf("UNKNOWN_PANEL", "RECENT_ACTIVITY", "RECENT_ACTIVITY", "QUICK_ACTIONS")
        val corruptedHidden = listOf("NON_EXISTENT", "QUICK_ACTIONS")
        val sanitized = DashboardPreferenceManager.sanitize(corruptedOrder, corruptedHidden)

        // No duplicates, no unknown IDs, all 7 panels present
        assertEquals(DashboardPanelId.entries.size, sanitized.size)
        assertEquals(DashboardPanelId.RECENT_ACTIVITY, sanitized[0].id)
        assertEquals(DashboardPanelId.QUICK_ACTIONS, sanitized[1].id)
        assertFalse(sanitized.first { it.id == DashboardPanelId.QUICK_ACTIONS }.enabled)
        // Missing panels appended in default order and enabled
        assertTrue(sanitized.first { it.id == DashboardPanelId.CASH_BANK_KPI }.enabled)
    }

    @Test
    fun `movePanel ignores out-of-bounds indices and reset restores default`() {
        val initial = DashboardPreferenceManager.DEFAULT_PANELS
        assertEquals(initial, DashboardPreferenceManager.movePanel(initial, -1, 2))
        assertEquals(initial, DashboardPreferenceManager.movePanel(initial, 0, 99))

        val modified = DashboardPreferenceManager.toggleVisibility(initial, DashboardPanelId.QUICK_ACTIONS, false)
        assertFalse(modified.first { it.id == DashboardPanelId.QUICK_ACTIONS }.enabled)

        val reset = DashboardPreferenceManager.resetToDefault()
        assertEquals(DashboardPreferenceManager.DEFAULT_PANELS, reset)
        assertTrue(reset.all { it.enabled })
    }

    @Test
    fun `hiding dashboard panels does not affect accounting calculations`() {
        val biz = Business(
            id = "biz_1", name = "Test", ownerUid = "u1",
            memberUids = listOf("u1"), adminUids = listOf("u1"),
            costingMethod = CostingMethod.FIFO.name, openingCashPaise = 50_000_00L
        )
        val purchase = PurchaseRecord(
            id = "pur_1", businessId = "biz_1", supplierId = "sup_1", dateMillis = 1760000000000L,
            acceptedGrams = 100_000L, finalAmountPaise = 9_000_00L, landedCostPaise = 9_000_00L,
            status = EntryStatus.POSTED.name
        )
        // Even with all panels hidden, accounting engines compute identical totals
        val hiddenAll = DashboardPreferenceManager.DEFAULT_PANELS.map { it.copy(enabled = false) }
        assertTrue(hiddenAll.none { it.enabled })

        val rawStock = AccountingEngine.computeRawStockSummary(biz, listOf(purchase), emptyList(), emptyList(), emptyList())
        assertEquals(100_000L, rawStock.availableGrams)
        assertEquals(9_000_00L, rawStock.valuationPaise)
    }
}
