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
    FIFO, WEIGHTED_AVG;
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

enum class PaymentDirection {
    SUPPLIER_PAYMENT, RETAILER_RECEIPT;
    companion object {
        fun fromRaw(raw: String?): PaymentDirection = entries.firstOrNull { it.name == raw } ?: RETAILER_RECEIPT
    }
}

enum class PaymentMode {
    CASH, UPI, BANK_TRANSFER, CHEQUE, OTHER;
    companion object {
        fun fromRaw(raw: String?): PaymentMode = entries.firstOrNull { it.name == raw } ?: CASH
    }
}

enum class ExpenseBucket {
    DIRECT_PURCHASE, PACKING, SELLING_DISTRIBUTION, OPERATING, OTHER;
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
    FINISHED_PRODUCED,
    SALE_DISPATCHED,
    SALES_RETURN,
    PURCHASE_RETURN,
    WASTAGE,
    STOCK_ADJUSTMENT,
    OPENING_STOCK;
    companion object {
        fun fromRaw(raw: String?): MovementType = entries.firstOrNull { it.name == raw } ?: STOCK_ADJUSTMENT
    }
}

enum class ReturnType {
    PURCHASE_RETURN, SALE_RETURN;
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
    "Transportation",
    "Loading / Unloading",
    "Labour",
    "Packaging Material",
    "Electricity",
    "Rent",
    "Commission",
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
data class ProductRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val category: String = "Mungfali",
    val packetWeightGrams: Long = 500L,
    val packagingType: String = "Pouch",
    val packagingCostPerPacketPaise: Long = 0L,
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
    val discountPaise: Long = 0L,
    val finalAmountPaise: Long = 0L,
    val landedCostPaise: Long = 0L,
    val paidNowPaise: Long = 0L,
    val paymentMode: String = PaymentMode.CASH.name,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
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
data class PackingBatchRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val batchCode: String = "",
    val dateMillis: Long = 0L,
    val rawLotPurchaseId: String = "",
    val rawConsumedGrams: Long = 0L,
    val productId: String = "",
    val productName: String = "",
    val packetWeightGrams: Long = 0L,
    val packetsProduced: Long = 0L,
    val finishedNetGrams: Long = 0L,
    val wastageGrams: Long = 0L,
    val rawMaterialCostPaise: Long = 0L,
    val packagingCostPaise: Long = 0L,
    val labourCostPaise: Long = 0L,
    val otherPackingCostPaise: Long = 0L,
    val totalBatchCostPaise: Long = 0L,
    val costPerPacketPaise: Long = 0L,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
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
    val invoiceNumber: String = "",
    val retailerId: String = "",
    val retailerName: String = "",
    val dateMillis: Long = 0L,
    val items: List<SaleLineItem> = emptyList(),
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
    val referenceNumber: String = "",
    val linkedInvoiceId: String = "",
    val allocatedAmountPaise: Long = 0L,
    val notes: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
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
    val includedInBatchCost: Boolean = false,
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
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
    val productId: String = "",
    val productName: String = "",
    val dateMillis: Long = 0L,
    val quantityGrams: Long = 0L,
    val packets: Long = 0L,
    val amountPaise: Long = 0L,
    val reason: String = "",
    val status: String = EntryStatus.POSTED.name,
    val reversalReason: String = "",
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
    val createdByUid: String = "",
    val createdByMemberId: String = "",
    val createdByMemberName: String = "",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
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
