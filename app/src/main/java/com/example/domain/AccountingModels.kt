package com.example.domain

import com.example.model.*

data class PurchaseCalcResult(
    val grossGrams: Long,
    val deductionGrams: Long,
    val acceptedGrams: Long,
    val ratePerKgPaise: Long,
    val basicAmountPaise: Long,
    val additionalCostPaise: Long,
    val additionalCostPaidSeparately: Boolean = false,
    val discountPaise: Long,
    val finalAmountPaise: Long,      // Payable to supplier
    val landedCostPaise: Long,       // True raw inventory valuation cost
    val landedCostPerKgPaise: Long,
    val outstandingPaise: Long
)

data class PackingVariantInput(
    val product: ProductRecord,
    val packetsProduced: Long,
    val defectivePackets: Long = 0L,
    val rawMaterialCostPerPacketPaise: Long? = null,
    val packagingCostOverridePaise: Long? = null,
    val packagingCostPerPacketPaise: Long? = null,
    val labourCostPerPacketPaise: Long = 0L
)

data class PackingCalcResult(
    val grossIssuedRawGrams: Long,
    val recoverableUnusedRawGrams: Long,
    val rawConsumedGrams: Long,      // Net raw stock consumed = grossIssued - recoverableUnused
    val expectedRawGrams: Long,      // Sum of good packets * packetWeightGrams
    val extraRawUsageGrams: Long,    // max(0, rawConsumedGrams - expectedRawGrams)
    val expectedFinishedGrams: Long,
    val finishedNetGrams: Long,
    val spillageLossGrams: Long,
    val otherLossGrams: Long,
    val wastageGrams: Long,          // rawConsumedGrams - finishedNetGrams
    val varianceGrams: Long,         // rawConsumedGrams - finishedNetGrams - spillageLossGrams - otherLossGrams
    val defectivePacketsTotal: Long,
    val yieldPercent: Double,
    val rawMaterialCostPaise: Long,
    val packagingCostPaise: Long,
    val labourCostPaise: Long,
    val otherPackingCostPaise: Long,
    val totalBatchCostPaise: Long,
    val costPerPacketPaise: Long,
    val variants: List<PackingVariantLine> = emptyList(),
    val rawCostOverridden: Boolean = false,
    val wastageWarning: String? = null,
    val requiresVarianceReason: Boolean = false
)

data class SaleCalcResult(
    val saleType: SaleType = SaleType.PACKED,
    val rawQuantityGrams: Long = 0L,
    val rawRatePerKgPaise: Long = 0L,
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
    val rawSoldGrams: Long = 0L,
    val rawSalesReturnsGrams: Long = 0L,
    val recoverableReturnedGrams: Long = 0L,
    val purchaseReturnsGrams: Long,
    val adjustmentsGrams: Long,
    val availableGrams: Long,
    val valuationPaise: Long,
    val avgCostPerKgPaise: Long
)

data class RawVariantStockSummary(
    val variant: RawMaterialVariantRecord,
    val summary: RawStockSummary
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

data class ExpensePaymentSummary(
    val expense: ExpenseRecord,
    val paidAmountPaise: Long,
    val outstandingAmountPaise: Long,
    val resolvedStatus: ExpensePaymentStatus,
    val payments: List<ExpensePaymentRecord>
)

data class CashBankEstimate(
    val openingCashPaise: Long = 0L,
    val openingBankPaise: Long = 0L,
    val cashBalancePaise: Long,
    val bankBalancePaise: Long,
    val cashReceivedPaise: Long,
    val cashPaidPaise: Long,
    val bankReceivedPaise: Long,
    val bankPaidPaise: Long,
    val otherAccountReceiptsPaise: Long = 0L,
    val otherAccountPaymentsPaise: Long = 0L,
    val cashToBankTransfersPaise: Long = 0L,
    val bankToCashTransfersPaise: Long = 0L,
    val ownerCapitalInCashPaise: Long = 0L,
    val ownerCapitalInBankPaise: Long = 0L,
    val ownerWithdrawalsCashPaise: Long = 0L,
    val ownerWithdrawalsBankPaise: Long = 0L,
    val ownerCapitalInPaise: Long,
    val ownerWithdrawalsPaise: Long,
    val unpaidExpensesPaise: Long = 0L,
    val legacyUnreviewedExpensesPaise: Long = 0L,
    val legacyUnreviewedCount: Int = 0,
    val cutoffAppliedMillis: Long = 0L
)

data class HomeDashboardMetrics(
    val todaySalesPaise: Long,
    val todayRawSalesPaise: Long = 0L,
    val todayPackedSalesPaise: Long = 0L,
    val todayPurchasesPaise: Long,
    val totalReceivableFromRetailersPaise: Long,
    val totalPayableToSuppliersPaise: Long,
    val totalUnpaidExpensesPaise: Long = 0L,
    val cashBalancePaise: Long = 0L,
    val bankBalancePaise: Long = 0L,
    val availableRawGrams: Long,
    val availableFinishedPackets: Long,
    val availableFinishedGrams: Long,
    val todayProfitEstimatePaise: Long,
    val todayCogsPaise: Long,
    val todayExpensesPaise: Long,
    val legacyUnreviewedExpenseCount: Int = 0
)

data class StreamProfitability(
    val streamName: String,
    val weightSoldGrams: Long,
    val packetsSold: Long,
    val grossSalesPaise: Long,
    val discountsPaise: Long,
    val returnsPaise: Long,
    val netSalesPaise: Long,
    val cogsPaise: Long,
    val grossProfitPaise: Long,
    val grossMarginPercent: Double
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
    val paidPaise: Long = 0L,
    val unpaidPaise: Long = 0L,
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
    val totalRawSoldGrams: Long = 0L,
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
    val totalExpenseCashPaidInPeriodPaise: Long = 0L,
    val totalOutstandingReceivablesPaise: Long,
    val totalOutstandingPayablesPaise: Long,
    val totalUnpaidExpensesPaise: Long = 0L,
    val closingRawStock: RawStockSummary,
    val closingFinishedStock: List<FinishedProductStock>,
    val totalClosingFinishedPackets: Long,
    val totalClosingFinishedValuePaise: Long,
    // Dual-Stream Profitability (Raw Trading vs Packed Products)
    val rawTradingStream: StreamProfitability,
    val packedProductStream: StreamProfitability,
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
    val totalRecoverableRawReturnedGrams: Long = 0L,
    val totalDefectivePackets: Long = 0L,
    val totalPackingVarianceGrams: Long = 0L,
    val packingYieldPercent: Double,
    val packingByProduct: List<PackingProductBreakdown>,
    // Section F - Sales Analysis
    val totalPacketsSold: Long,
    val avgSellingRatePerKgPaise: Long,
    val salesByProduct: List<ProductSalesBreakdown>,
    val salesByMonth: List<MonthlyBreakdown>,
    // Section H - Expense Analysis
    val expenseBreakdowns: List<ExpenseCategoryBreakdown>,
    val expenseSummaries: List<ExpensePaymentSummary> = emptyList(),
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
