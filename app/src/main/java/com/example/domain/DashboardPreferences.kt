package com.example.domain

enum class DashboardPanelId(
    val title: String,
    val description: String
) {
    LEGACY_REVIEW_BANNER(
        title = "Legacy Expense Alerts",
        description = "Alert banner when legacy expenses need payment confirmation"
    ),
    QUICK_ACTIONS(
        title = "Quick Actions",
        description = "Purchase, Sale, Packing, Payment & Expense shortcut buttons"
    ),
    CASH_BANK_KPI(
        title = "Cash & Bank Balances",
        description = "Live Cash in Hand and Bank Balance summary tiles"
    ),
    TODAY_ACTIVITY_KPI(
        title = "Today's Sales & Purchases",
        description = "Today's sales and purchases summary tiles"
    ),
    PARTY_BALANCES_KPI(
        title = "Party Balances",
        description = "Pending from Retailers and Payable to Suppliers tiles"
    ),
    STOCK_PROFIT_KPI(
        title = "Stock & Profit Estimate",
        description = "Available Stock and Today's Profit Estimate tiles"
    ),
    RECENT_ACTIVITY(
        title = "Recent Activity",
        description = "Latest posted entries list"
    );

    companion object {
        fun fromRawOrNull(raw: String?): DashboardPanelId? =
            entries.firstOrNull { it.name == raw }
    }
}

data class DashboardPanelConfig(
    val id: DashboardPanelId,
    val enabled: Boolean = true
)

object DashboardPreferenceManager {
    val DEFAULT_PANELS: List<DashboardPanelConfig> =
        DashboardPanelId.entries.map { DashboardPanelConfig(it, enabled = true) }

    /**
     * Normalizes persisted panel order & hidden lists:
     * - Drops unknown or duplicate panel IDs.
     * - Appends any missing panels in their default order (enabled by default).
     */
    fun sanitize(
        rawOrder: List<String>?,
        rawHidden: List<String>?
    ): List<DashboardPanelConfig> {
        val hiddenSet = rawHidden.orEmpty()
            .mapNotNull { DashboardPanelId.fromRawOrNull(it) }
            .toSet()

        val orderedIds = rawOrder.orEmpty()
            .mapNotNull { DashboardPanelId.fromRawOrNull(it) }
            .distinct()
            .toMutableList()

        DashboardPanelId.entries.forEach { defaultId ->
            if (defaultId !in orderedIds) orderedIds.add(defaultId)
        }

        return orderedIds.map { id ->
            DashboardPanelConfig(id = id, enabled = id !in hiddenSet)
        }
    }

    fun toggleVisibility(
        panels: List<DashboardPanelConfig>,
        panelId: DashboardPanelId,
        enabled: Boolean
    ): List<DashboardPanelConfig> {
        return panels.map { if (it.id == panelId) it.copy(enabled = enabled) else it }
    }

    fun movePanel(
        panels: List<DashboardPanelConfig>,
        fromIndex: Int,
        toIndex: Int
    ): List<DashboardPanelConfig> {
        if (fromIndex == toIndex) return panels
        if (fromIndex !in panels.indices || toIndex !in panels.indices) return panels
        val mutable = panels.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }

    fun resetToDefault(): List<DashboardPanelConfig> = DEFAULT_PANELS

    fun toOrderStrings(panels: List<DashboardPanelConfig>): List<String> =
        panels.map { it.id.name }

    fun toHiddenStrings(panels: List<DashboardPanelConfig>): List<String> =
        panels.filterNot { it.enabled }.map { it.id.name }
}
