package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class WeightUnit {
    KG, QUINTAL;
    companion object {
        fun fromRaw(raw: String?): WeightUnit = entries.firstOrNull { it.name == raw } ?: KG
    }
}

enum class RateBasis {
    PER_KG, PER_QUINTAL;
    companion object {
        fun fromRaw(raw: String?): RateBasis = entries.firstOrNull { it.name == raw } ?: PER_KG
    }
}

enum class CostingMethod {
    FIFO;
    companion object {
        fun fromRaw(raw: String?): CostingMethod = entries.firstOrNull { it.name == raw } ?: FIFO
    }
}

enum class AppLanguage {
    EN, HI;
    companion object {
        fun fromRaw(raw: String?): AppLanguage = entries.firstOrNull { it.name == raw } ?: EN
    }
}

enum class MemberRole {
    OWNER, OPERATOR, VIEWER;
    companion object {
        fun fromRaw(raw: String?): MemberRole = entries.firstOrNull { it.name == raw } ?: OPERATOR
    }
}

enum class EntryStatus {
    POSTED, REVERSED;
    companion object {
        fun fromRaw(raw: String?): EntryStatus = entries.firstOrNull { it.name == raw } ?: POSTED
    }
}

enum class SaleType {
    PACKED, RAW;
    companion object {
        fun fromRaw(raw: String?): SaleType = entries.firstOrNull { it.name == raw } ?: PACKED
    }
}

enum class PaymentDirection {
    SUPPLIER_PAYMENT, RETAILER_RECEIPT;
    companion object {
        fun fromRaw(raw: String?): PaymentDirection = entries.firstOrNull { it.name == raw } ?: RETAILER_RECEIPT
    }
}

/**
 * Explicit accounting account classification for cash/bank reconciliation:
 * - CASH -> Physical cash drawer (Cash in Hand)
 * - BANK -> UPI, Bank Transfer, Cheque (Bank Account)
 * - OTHER -> Non-cash/non-bank settlement (tracked separately; never silently merged into Bank)
 */
enum class PaymentAccount {
    CASH, BANK, OTHER;
    companion object {
        fun fromRaw(raw: String?): PaymentAccount? = entries.firstOrNull { it.name == raw }
        fun fromMode(mode: PaymentMode): PaymentAccount = when (mode) {
            PaymentMode.CASH -> CASH
            PaymentMode.UPI, PaymentMode.BANK_TRANSFER, PaymentMode.CHEQUE -> BANK
            PaymentMode.OTHER -> OTHER
        }
    }
}

enum class PaymentMode {
    CASH, UPI, BANK_TRANSFER, CHEQUE, OTHER;
    companion object {
        fun fromRaw(raw: String?): PaymentMode = entries.firstOrNull { it.name == raw } ?: CASH
    }
}

enum class ExpensePaymentStatus {
    PAID, PARTIALLY_PAID, UNPAID, LEGACY_REVIEW;
    companion object {
        fun fromRawOrNull(raw: String?): ExpensePaymentStatus? = entries.firstOrNull { it.name == raw }
    }
}

enum class ExpenseBucket(val displayLabel: String, val examples: String) {
    DIRECT_PURCHASE("Direct Purchase Cost", "Incoming raw transport, loading/unloading raw material, mandi charges"),
    PACKING("Packing / Production Cost", "Batch packing labour, pouches/bags, sealing tape, packing consumables"),
    SELLING_DISTRIBUTION("Selling & Distribution", "Outgoing delivery to retailers, sales commission, market freight"),
    OPERATING("Operating Expense", "Shop/godown rent, electricity, general monthly staff salary"),
    OTHER("Other Expense", "Repairs, maintenance, office/miscellaneous expenses");
    companion object {
        fun fromRaw(raw: String?): ExpenseBucket = entries.firstOrNull { it.name == raw } ?: OPERATING
    }
}

enum class StockType {
    RAW, FINISHED, PACKAGING;
    companion object {
        fun fromRaw(raw: String?): StockType = entries.firstOrNull { it.name == raw } ?: RAW
    }
}

enum class MovementType {
    PURCHASE_RECEIVED,
    PACKING_CONSUMPTION,
    PACKING_RECOVERABLE_RETURN,
    FINISHED_PRODUCED,
    DEFECTIVE_PACKETS,
    SALE_DISPATCHED,
    RAW_SALE_DISPATCHED,
    SALES_RETURN,
    RAW_SALES_RETURN,
    PURCHASE_RETURN,
    WASTAGE,
    STOCK_ADJUSTMENT,
    OPENING_STOCK;
    companion object {
        fun fromRaw(raw: String?): MovementType = entries.firstOrNull { it.name == raw } ?: STOCK_ADJUSTMENT
    }
}

enum class ReturnType {
    PURCHASE_RETURN, SALE_RETURN, RAW_SALE_RETURN;
    companion object {
        fun fromRaw(raw: String?): ReturnType = entries.firstOrNull { it.name == raw } ?: SALE_RETURN
    }
}

enum class CashFlowType {
    CAPITAL_IN, OWNER_WITHDRAWAL, CASH_TO_BANK, BANK_TO_CASH;
    companion object {
        fun fromRaw(raw: String?): CashFlowType = entries.firstOrNull { it.name == raw } ?: CAPITAL_IN
    }
}

enum class SyncStatus {
    PENDING, SYNCING, SYNCED, FAILED;
    companion object {
        fun fromRaw(raw: String?): SyncStatus = entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

val DEFAULT_EXPENSE_CATEGORIES = listOf(
    "Incoming Raw Transport",
    "Loading / Unloading",
    "Batch Packing Labour",
    "Packaging Material",
    "Retailer Delivery Transport",
    "Commission",
    "Rent",
    "Electricity",
    "General Monthly Salary",
    "Repairs",
    "Miscellaneous"
)

@Keep
@IgnoreExtraProperties
data class Business(
    @DocumentId val id: String = "",
    val name: String = "",
    val address: String = "",
    val phone: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val defaultWeightUnit: String = WeightUnit.KG.name,
    val costingMethod: String = CostingMethod.FIFO.name,
    val gstEnabled: Boolean = false,
    val gstin: String = "",
    val defaultGstBasisPoints: Long = 500L, // 5.00%
    val openingRawStockGrams: Long = 0L,
    val openingRawStockValuePaise: Long = 0L,
    val openingCashPaise: Long = 0L,
    val openingBankPaise: Long = 0L,
    val openingBalancesAsOfMillis: Long = 0L, // Transactions strictly before this cutoff are excluded from cash/bank when opening balance is set
    val allowNegativeStockOverride: Boolean = false,
    val language: String = AppLanguage.EN.name,
    val expenseCategories: List<String> = DEFAULT_EXPENSE_CATEGORIES,
    val sheetsWebhookUrl: String = "",
    val sheetsSpreadsheetId: String = "",
    val activeSeasonId: String = "",
    val overdueDaysThreshold: Long = 15L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PairingCode(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val businessName: String = "",
    val createdByUid: String = "",
    val status: String = "ACTIVE",
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class JoinRequest(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val requesterUid: String = "",
    val requesterEmail: String = "",
    val deviceName: String = "",
    val deviceId: String = "",
    val code: String = "",
    val status: String = "PENDING",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MemberProfile(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val role: String = MemberRole.OPERATOR.name,
    val pinHash: String = "",
    val active: Boolean = true,
    val linkedUid: String = "",
    val registeredDevices: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DeviceRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val deviceName: String = "",
    val linkedUid: String = "",
    val lastMemberId: String = "",
    val lastMemberName: String = "",
    val active: Boolean = true,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PartyRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val location: String = "",
    val gstin: String = "",
    val openingBalancePaise: Long = 0L,
    val notes: String = "",
    val active: Boolean = true,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RawMaterialVariantRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val defaultUnit: String = WeightUnit.KG.name,
    val openingStockGrams: Long = 0L,
    val openingStockValuePaise: Long = 0L,
    val notes: String = "",
    val active: Boolean = true,
    val isDefault: Boolean = false,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        const val DEFAULT_VARIANT_ID = "raw_default"
        fun normalizeId(rawVariantId: String?): String =
            rawVariantId?.takeIf { it.isNotBlank() } ?: DEFAULT_VARIANT_ID
    }
}

@Keep
@IgnoreExtraProperties
data class ProductRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val category: String = "Mungfali",
    val packetWeightGrams: Long = 500L,
    val packagingType: String = "Pouch",
    val defaultRawMaterialCostPerPacketPaise: Long = 0L,
    val packagingCostPerPacketPaise: Long = 0L,
    val defaultLabourCostPerPacketPaise: Long = 0L,
    val defaultSellingRatePaise: Long = 0L,
    val openingPackets: Long = 0L,
    val openingCostPerPacketPaise: Long = 0L,
    val active: Boolean = true,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PurchaseRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val billNumber: String = "",
    val supplierId: String = "",
    val supplierName: String = "",
    val rawVariantId: String = "",
    val rawVariantName: String = "",
    val dateMillis: Long = 0L,
    val grossGrams: Long = 0L,
    val deductionGrams: Long = 0L,
    val acceptedGrams: Long = 0L,
    val inputUnit: String = WeightUnit.KG.name,
    val rateBasis: String = RateBasis.PER_KG.name,
    val rateInputPaise: Long = 0L,
    val ratePerKgPaise: Long = 0L,
    val bagCount: Long = 0L,
    val basicAmountPaise: Long = 0L,
    val additionalCostPaise: Long = 0L,
    val additionalCostPaidSeparately: Boolean = false,
    val discountPaise: Long = 0L,
    val finalAmountPaise: Long = 0L,     // Amount payable to supplier (excludes transport paid separately to third-party transporter)
    val landedCostPaise: Long = 0L,      // True inventory valuation cost (always includes additionalCostPaise)
    val paidNowPaise: Long = 0L,
    val paymentMode: String = PaymentMode.CASH.name,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val updatedByMemberId: String = "",
    val updatedByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Individual product variant output inside a Smart Multi-Variant Packing Batch.
 */
@Keep
@IgnoreExtraProperties
data class PackingVariantLine(
    val productId: String = "",
    val productName: String = "",
    val packetWeightGrams: Long = 0L,
    val packetsProduced: Long = 0L,
    val defectivePackets: Long = 0L,
    val expectedRawGrams: Long = 0L,
    val rawMaterialCostPerPacketPaise: Long = 0L,
    val packagingCostPaise: Long = 0L,
    val packagingCostPerPacketPaise: Long = 0L,
    val labourCostPerPacketPaise: Long = 0L,
    val labourCostPaise: Long = 0L,
    val allocatedRawCostPaise: Long = 0L,
    val allocatedTotalCostPaise: Long = 0L,
    val costPerPacketPaise: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class PackingBatchRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val batchCode: String = "",
    val dateMillis: Long = 0L,
    val rawLotPurchaseId: String = "",
    val rawVariantId: String = "",
    val rawVariantName: String = "",
    val rawConsumedGrams: Long = 0L,             // Net actual raw material consumed from raw stock
    val productId: String = "",                  // Primary productId (or "MULTI" for multi-variant batches)
    val productName: String = "",                // Summary display name
    val packetWeightGrams: Long = 0L,            // Single-variant weight (backward compatible)
    val packetsProduced: Long = 0L,              // Total good saleable packets across all variants
    val finishedNetGrams: Long = 0L,             // Total finished good weight across all variants
    val wastageGrams: Long = 0L,                 // Unrecoverable production loss (net raw consumed - finished net)
    val rawMaterialCostPaise: Long = 0L,
    val packagingCostPaise: Long = 0L,
    val labourCostPaise: Long = 0L,
    val otherPackingCostPaise: Long = 0L,
    val totalBatchCostPaise: Long = 0L,
    val costPerPacketPaise: Long = 0L,
    // Smart Multi-Variant & Variance fields (backward-compatible defaults for legacy records)
    val variants: List<PackingVariantLine> = emptyList(),
    val expectedRawGrams: Long = 0L,
    val extraRawUsageGrams: Long = 0L,
    val recoverableUnusedRawGrams: Long = 0L,
    val spillageLossGrams: Long = 0L,
    val otherLossGrams: Long = 0L,
    val defectivePacketsTotal: Long = 0L,
    val rawCostOverridden: Boolean = false,
    val varianceGrams: Long = 0L,
    val varianceReason: String = "",
    val editedFromBatchId: String = "",
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val updatedByMemberId: String = "",
    val updatedByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /**
     * Backward-compatible accessor: returns variant lines for multi-variant batches,
     * or synthesizes a single variant line from legacy single-product fields.
     */
    fun effectiveVariants(): List<PackingVariantLine> {
        if (variants.isNotEmpty()) return variants
        if (productId.isBlank() || packetsProduced <= 0L) return emptyList()
        return listOf(
            PackingVariantLine(
                productId = productId,
                productName = productName,
                packetWeightGrams = packetWeightGrams,
                packetsProduced = packetsProduced,
                defectivePackets = defectivePacketsTotal,
                expectedRawGrams = if (expectedRawGrams > 0L) expectedRawGrams else packetsProduced * packetWeightGrams,
                packagingCostPaise = packagingCostPaise,
                allocatedRawCostPaise = rawMaterialCostPaise,
                allocatedTotalCostPaise = totalBatchCostPaise,
                costPerPacketPaise = costPerPacketPaise
            )
        )
    }
}

@Keep
@IgnoreExtraProperties
data class SaleLineItem(
    val productId: String = "",
    val productName: String = "",
    val packetWeightGrams: Long = 0L,
    val packets: Long = 0L,
    val ratePerPacketPaise: Long = 0L,
    val lineTotalPaise: Long = 0L,
    val lineCogsPaise: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class SaleRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val saleType: String = SaleType.PACKED.name, // PACKED (default for legacy docs) or RAW
    val invoiceNumber: String = "",
    val retailerId: String = "",
    val retailerName: String = "",
    val dateMillis: Long = 0L,
    val items: List<SaleLineItem> = emptyList(), // Used when saleType == PACKED
    // Raw sale fields (used when saleType == RAW; default 0 for legacy PACKED sales)
    val rawQuantityGrams: Long = 0L,
    val rawVariantId: String = "",
    val rawVariantName: String = "",
    val rawRateBasis: String = RateBasis.PER_KG.name,
    val rawRateInputPaise: Long = 0L,
    val rawRatePerKgPaise: Long = 0L,
    val totalPackets: Long = 0L,
    val totalWeightGrams: Long = 0L,
    val grossAmountPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val deliveryChargePaise: Long = 0L,
    val taxPaise: Long = 0L,
    val netSaleAmountPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val receivedNowPaise: Long = 0L,
    val paymentMode: String = PaymentMode.CASH.name,
    val cogsPaise: Long = 0L,
    val negativeStockOverride: Boolean = false,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val updatedByMemberId: String = "",
    val updatedByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val direction: String = PaymentDirection.RETAILER_RECEIPT.name,
    val partyId: String = "",
    val partyName: String = "",
    val dateMillis: Long = 0L,
    val amountPaise: Long = 0L,
    val mode: String = PaymentMode.CASH.name,
    val account: String = "", // Explicit CASH/BANK/OTHER; falls back to PaymentAccount.fromMode(mode) on legacy docs
    val referenceNumber: String = "",
    val linkedInvoiceId: String = "",
    val allocatedAmountPaise: Long = 0L,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val updatedByMemberId: String = "",
    val updatedByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedAccount(): PaymentAccount {
        return PaymentAccount.fromRaw(account) ?: PaymentAccount.fromMode(PaymentMode.fromRaw(mode))
    }
}

@Keep
@IgnoreExtraProperties
data class ExpenseRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val dateMillis: Long = 0L,
    val category: String = "",
    val costBucket: String = ExpenseBucket.OPERATING.name,
    val amountPaise: Long = 0L,
    val mode: String = PaymentMode.CASH.name,
    val description: String = "",
    val partyId: String = "",
    val partyName: String = "",
    val linkedRecordId: String = "",
    val includedInBatchCost: Boolean = false, // Controls P&L deduplication ONLY; never suppresses actual cash/bank payments!
    // Separated payment tracking (empty paymentStatus on legacy records triggers LEGACY_REVIEW instead of guessing)
    val paymentStatus: String = "",
    val paidAmountPaise: Long = 0L,
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val updatedByMemberId: String = "",
    val updatedByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Separate Expense Payment ledger: every actual cash/bank outflow against an ExpenseRecord
 * has a unique immutable record so partial payments, pay-later bills, and reversals are exact.
 */
@Keep
@IgnoreExtraProperties
data class ExpensePaymentRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val expenseId: String = "",
    val expenseCategory: String = "",
    val partyId: String = "",
    val partyName: String = "",
    val dateMillis: Long = 0L,
    val amountPaise: Long = 0L,
    val mode: String = PaymentMode.CASH.name,
    val account: String = "",
    val referenceNumber: String = "",
    val description: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val updatedByMemberId: String = "",
    val updatedByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedAccount(): PaymentAccount {
        return PaymentAccount.fromRaw(account) ?: PaymentAccount.fromMode(PaymentMode.fromRaw(mode))
    }
}

@Keep
@IgnoreExtraProperties
data class InventoryMovementRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val dateMillis: Long = 0L,
    val stockType: String = StockType.RAW.name,
    val movementType: String = MovementType.STOCK_ADJUSTMENT.name,
    val productId: String = "",
    val productName: String = "",
    val quantityGramsDelta: Long = 0L,
    val packetsDelta: Long = 0L,
    val costPaise: Long = 0L,
    val linkedRecordId: String = "",
    val reason: String = "",
    val status: String = EntryStatus.POSTED.name,
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReturnRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val returnType: String = ReturnType.SALE_RETURN.name,
    val partyId: String = "",
    val partyName: String = "",
    val linkedRecordId: String = "",
    val rawVariantId: String = "",
    val rawVariantName: String = "",
    val productId: String = "",
    val productName: String = "",
    val dateMillis: Long = 0L,
    val quantityGrams: Long = 0L,
    val packets: Long = 0L,
    val amountPaise: Long = 0L,
    val reason: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CashFlowRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val flowType: String = CashFlowType.CAPITAL_IN.name,
    val account: String = "CASH",
    val dateMillis: Long = 0L,
    val amountPaise: Long = 0L,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val correctionVersion: Long = 0L,
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SeasonRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val startDateMillis: Long = 0L,
    val endDateMillis: Long = 0L,
    val closed: Boolean = false,
    val closedAtMillis: Long = 0L,
    val closedByMemberName: String = "",
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SeasonReportSnapshot(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val seasonId: String = "",
    val seasonName: String = "",
    val version: Long = 1L,
    val startDateMillis: Long = 0L,
    val endDateMillis: Long = 0L,
    val totalSalesPaise: Long = 0L,
    val totalPurchasesPaise: Long = 0L,
    val cogsPaise: Long = 0L,
    val grossProfitPaise: Long = 0L,
    val totalExpensesPaise: Long = 0L,
    val netProfitPaise: Long = 0L,
    val totalReceivablePaise: Long = 0L,
    val totalPayablePaise: Long = 0L,
    val closingRawStockGrams: Long = 0L,
    val closingRawStockValuePaise: Long = 0L,
    val closingFinishedValuePaise: Long = 0L,
    val note: String = "",
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    val reason: String = "",
    /** Immutable correction evidence. Values are stored as display-safe strings so old audit logs remain readable. */
    val originalSnapshot: Map<String, String> = emptyMap(),
    val correctedSnapshot: Map<String, String> = emptyMap(),
    val relatedTransactionIds: List<String> = emptyList(),
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TransactionCorrectionRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val entityType: String = "",
    val entityId: String = "",
    val expectedVersion: Long = 0L,
    val appliedVersion: Long = 0L,
    val requestHash: String = "",
    val relatedTransactionIds: List<String> = emptyList(),
    val originalSnapshot: Map<String, String> = emptyMap(),
    val correctedSnapshot: Map<String, String> = emptyMap(),
    val reason: String = "",
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TransactionCorrectionDiagnostic(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val correctionId: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val message: String = "",
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DashboardPreferenceRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val uid: String = "",
    val panelOrder: List<String> = emptyList(),
    val hiddenPanels: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SyncQueueEvent(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val tabName: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val syncStatus: String = SyncStatus.PENDING.name,
    val retryCount: Long = 0L,
    val lastError: String = "",
    val lastSyncedAtMillis: Long = 0L,
    val payloadSummary: String = "",
    val createdByUid: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
