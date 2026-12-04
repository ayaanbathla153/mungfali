package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DashboardPanelConfig
import com.example.domain.DashboardPanelId
import com.example.domain.DashboardPreferenceManager
import com.example.domain.Formatters
import com.example.domain.HomeDashboardMetrics
import com.example.i18n.AppStrings
import com.example.ui.components.BigActionButton
import com.example.ui.components.KhataCard
import com.example.ui.theme.*
import com.example.viewmodel.RecentActivityItem

@Composable
fun HomeScreen(
    strings: AppStrings,
    metrics: HomeDashboardMetrics,
    recentActivity: List<RecentActivityItem>,
    canWrite: Boolean,
    dashboardPanels: List<DashboardPanelConfig> = DashboardPreferenceManager.DEFAULT_PANELS,
    onOpenCustomizeDashboard: () -> Unit = {},
    onAddPurchase: () -> Unit,
    onAddSale: () -> Unit,
    onAddPacking: () -> Unit,
    onAddPayment: () -> Unit,
    onAddExpense: () -> Unit,
    onOpenActivityDetail: (RecentActivityItem) -> Unit,
    onOpenEntriesTab: () -> Unit,
    onOpenUnpaidExpenses: () -> Unit,
    onOpenPartiesTab: () -> Unit,
    onOpenStockTab: () -> Unit,
    onOpenReportsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visiblePanels = dashboardPanels.filter { it.enabled }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 90.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "home_customize_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onOpenCustomizeDashboard,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("home_customize_dashboard_button")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Customize", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (visiblePanels.isEmpty()) {
            item(key = "home_all_hidden") {
                KhataCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "All dashboard panels are hidden.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenCustomizeDashboard) {
                            Text("Customize Dashboard")
                        }
                    }
                }
            }
        }

        visiblePanels.forEach { panel ->
            when (panel.id) {
                DashboardPanelId.LEGACY_REVIEW_BANNER -> {
                    if (metrics.legacyUnreviewedExpenseCount > 0) {
                        item(key = "panel_legacy_review") {
                            KhataCard(
                                modifier = Modifier.fillMaxWidth().testTag("legacy_expense_review_banner"),
                                containerColor = RoastedAmberLight,
                                onClick = onOpenUnpaidExpenses
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = RoastedAmber)
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                "${metrics.legacyUnreviewedExpenseCount} Legacy Expense(s) Need Review",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                "Confirm paid or unpaid for accurate Cash & Bank balances",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    TextButton(onClick = onOpenUnpaidExpenses) {
                                        Text("Review")
                                    }
                                }
                            }
                        }
                    }
                }

                DashboardPanelId.QUICK_ACTIONS -> {
                    item(key = "panel_quick_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BigActionButton(
                                    label = strings.addPurchase,
                                    icon = Icons.Default.AddShoppingCart,
                                    containerColor = HarvestGreen,
                                    contentColor = Color.White,
                                    testTag = "home_add_purchase_button",
                                    enabled = canWrite,
                                    modifier = Modifier.weight(1f),
                                    onClick = onAddPurchase
                                )
                                BigActionButton(
                                    label = strings.addSale,
                                    icon = Icons.Default.PointOfSale,
                                    containerColor = RoastedAmber,
                                    contentColor = Color.White,
                                    testTag = "home_add_sale_button",
                                    enabled = canWrite,
                                    modifier = Modifier.weight(1f),
                                    onClick = onAddSale
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BigActionButton(
                                    label = strings.addPacking,
                                    icon = Icons.Default.Inventory2,
                                    containerColor = SlateTeal,
                                    contentColor = Color.White,
                                    testTag = "home_add_packing_button",
                                    enabled = canWrite,
                                    modifier = Modifier.weight(1f),
                                    onClick = onAddPacking
                                )
                                BigActionButton(
                                    label = strings.addPayment,
                                    icon = Icons.Default.CurrencyRupee,
                                    containerColor = HarvestGreenDark,
                                    contentColor = Color.White,
                                    testTag = "home_add_payment_button",
                                    enabled = canWrite,
                                    modifier = Modifier.weight(1f),
                                    onClick = onAddPayment
                                )
                            }
                            BigActionButton(
                                label = strings.addExpense,
                                icon = Icons.Default.ReceiptLong,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                testTag = "home_add_expense_button",
                                enabled = canWrite,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onAddExpense
                            )
                        }
                    }
                }

                DashboardPanelId.CASH_BANK_KPI -> {
                    item(key = "panel_cash_bank_kpi") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KpiTile(
                                label = "Cash in Hand",
                                value = Formatters.formatRupees(metrics.cashBalancePaise),
                                subValue = if (metrics.totalUnpaidExpensesPaise > 0L) "Unpaid Exp: ${Formatters.formatRupees(metrics.totalUnpaidExpensesPaise)}" else "Live drawer balance",
                                accent = if (metrics.cashBalancePaise >= 0L) HarvestGreen else TerracottaRed,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenReportsTab
                            )
                            KpiTile(
                                label = "Bank Balance",
                                value = Formatters.formatRupees(metrics.bankBalancePaise),
                                subValue = "UPI • Bank • Cheque",
                                accent = if (metrics.bankBalancePaise >= 0L) SlateTeal else TerracottaRed,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenReportsTab
                            )
                        }
                    }
                }

                DashboardPanelId.TODAY_ACTIVITY_KPI -> {
                    item(key = "panel_today_activity_kpi") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KpiTile(
                                label = strings.todaySales,
                                value = Formatters.formatRupees(metrics.todaySalesPaise),
                                subValue = if (metrics.todayRawSalesPaise > 0L) {
                                    "Raw ${Formatters.formatRupees(metrics.todayRawSalesPaise)} • Pack ${Formatters.formatRupees(metrics.todayPackedSalesPaise)}"
                                } else null,
                                accent = HarvestGreen,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenEntriesTab
                            )
                            KpiTile(
                                label = strings.todayPurchases,
                                value = Formatters.formatRupees(metrics.todayPurchasesPaise),
                                accent = RoastedAmber,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenEntriesTab
                            )
                        }
                    }
                }

                DashboardPanelId.PARTY_BALANCES_KPI -> {
                    item(key = "panel_party_balances_kpi") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KpiTile(
                                label = strings.pendingFromRetailers,
                                value = Formatters.formatRupees(metrics.totalReceivableFromRetailersPaise),
                                accent = SlateTeal,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenPartiesTab
                            )
                            KpiTile(
                                label = strings.payableToSuppliers,
                                value = Formatters.formatRupees(metrics.totalPayableToSuppliersPaise),
                                subValue = if (metrics.totalUnpaidExpensesPaise > 0L) "+ ${Formatters.formatRupees(metrics.totalUnpaidExpensesPaise)} unpaid exp" else null,
                                accent = TerracottaRed,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenPartiesTab
                            )
                        }
                    }
                }

                DashboardPanelId.STOCK_PROFIT_KPI -> {
                    item(key = "panel_stock_profit_kpi") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KpiTile(
                                label = strings.availableStock,
                                value = Formatters.formatWeight(metrics.availableRawGrams),
                                subValue = "${metrics.availableFinishedPackets} pkts ready",
                                accent = HarvestGreenDark,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenStockTab
                            )
                            KpiTile(
                                label = "${strings.todayProfitEst} (${strings.estimateLabel})",
                                value = Formatters.formatRupees(metrics.todayProfitEstimatePaise),
                                subValue = "COGS ${Formatters.formatRupees(metrics.todayCogsPaise)}",
                                accent = if (metrics.todayProfitEstimatePaise >= 0L) HarvestGreen else TerracottaRed,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenReportsTab
                            )
                        }
                    }
                }

                DashboardPanelId.RECENT_ACTIVITY -> {
                    item(key = "panel_recent_activity_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.recentActivity,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (recentActivity.isNotEmpty()) {
                                TextButton(onClick = onOpenEntriesTab) {
                                    Text("View All")
                                }
                            }
                        }
                    }

                    if (recentActivity.isEmpty()) {
                        item(key = "panel_recent_activity_empty") {
                            KhataCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = strings.noEntriesYet,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                    } else {
                        items(recentActivity.take(15), key = { "${it.type}_${it.id}" }) { item ->
                            ActivityRowCard(item = item, onClick = { onOpenActivityDetail(item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    subValue: String? = null,
    onClick: (() -> Unit)? = null
) {
    KhataCard(modifier = modifier, onClick = onClick) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = NumericDisplayStyle,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subValue.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ActivityRowCard(
    item: RecentActivityItem,
    onClick: () -> Unit
) {
    val (badgeText, badgeBg, badgeFg) = when (item.type) {
        "PURCHASE" -> Triple("BUY", HarvestGreenLight, HarvestGreen)
        "SALE" -> Triple("SALE", RoastedAmberLight, RoastedAmber)
        "PACKING" -> Triple("PACK", SlateTealLight, SlateTeal)
        "PAYMENT_IN" -> Triple("IN", HarvestGreenLight, HarvestGreen)
        "PAYMENT_OUT" -> Triple("OUT", TerracottaRedLight, TerracottaRed)
        "EXPENSE" -> Triple("EXP", TerracottaRedLight, TerracottaRed)
        "EXPENSE_PAYMENT" -> Triple("EPAY", TerracottaRedLight, TerracottaRed)
        "STOCK_ADJUSTMENT" -> Triple("ADJ", SlateTealLight, SlateTeal)
        "CASH_FLOW" -> Triple("CASH", HarvestGreenLight, HarvestGreen)
        else -> Triple("RET", RoastedAmberLight, RoastedAmber)
    }

    KhataCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activity_item_${item.id}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = badgeFg
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    textDecoration = if (item.reversed) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatShortDate(item.dateMillis)} • ${item.operatorName}" +
                        if (item.reversed) " • REVERSED" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.reversed) TerracottaRed else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.amountDisplay,
                style = NumericBodyStyle,
                color = if (item.reversed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (item.reversed) TextDecoration.LineThrough else TextDecoration.None
            )
        }
    }
}
