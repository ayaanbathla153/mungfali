package com.example.domain

import com.example.model.*

/**
 * Typed correction plan builders for Phase 1B, 1C, and 1D.
 * UI forms must pass typed domain values through these adapters; raw maps never reach the executor.
 */
object TransactionCorrectionAdapters {

    fun buildPurchaseCorrection(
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
        correctionId: String = Formatters.generateId("cor"),
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): TransactionCorrectionPlan {
        require(calc.acceptedGrams > 0L) { "Accepted quantity must be greater than zero." }
        require(calc.ratePerKgPaise >= 0L) { "Rate cannot be negative." }
        val safePaidNow = maxOf(0L, paidNowPaise)
        val cleanBill = billNumber.trim().take(64)

        val replacement = mapOf<String, Any>(
            "billNumber" to cleanBill,
            "supplierId" to supplier.id,
            "supplierName" to supplier.name,
            "rawVariantId" to rawVariantId.take(128),
            "rawVariantName" to rawVariantName.take(120),
            "dateMillis" to dateMillis,
            "grossGrams" to calc.grossGrams,
            "deductionGrams" to calc.deductionGrams,
            "acceptedGrams" to calc.acceptedGrams,
            "inputUnit" to inputUnit.name,
            "rateBasis" to rateBasis.name,
            "rateInputPaise" to rateInputPaise,
            "ratePerKgPaise" to calc.ratePerKgPaise,
            "bagCount" to maxOf(0L, bagCount),
            "basicAmountPaise" to calc.basicAmountPaise,
            "additionalCostPaise" to calc.additionalCostPaise,
            "additionalCostPaidSeparately" to calc.additionalCostPaidSeparately,
            "discountPaise" to calc.discountPaise,
            "finalAmountPaise" to calc.finalAmountPaise,
            "landedCostPaise" to calc.landedCostPaise,
            "paidNowPaise" to safePaidNow,
            "paymentMode" to paymentMode.name,
            "notes" to notes.trim().take(500)
        )

        val movEffect = CorrectionLinkedEffect(
            collection = "inventoryMovements",
            documentId = "mov_pur_${original.id}",
            operation = CorrectionEffectOperation.UPSERT,
            replacement = mapOf(
                "dateMillis" to dateMillis,
                "stockType" to StockType.RAW.name,
                "movementType" to MovementType.PURCHASE_RECEIVED.name,
                "productId" to rawVariantId.take(128),
                "productName" to rawVariantName.ifBlank { "Raw Mungfali" }.take(120),
                "quantityGramsDelta" to calc.acceptedGrams,
                "packetsDelta" to 0L,
                "costPaise" to calc.landedCostPaise,
                "linkedRecordId" to original.id,
                "reason" to "Purchase from ${supplier.name}".take(300)
            )
        )

        val payEffect = if (safePaidNow > 0L) {
            CorrectionLinkedEffect(
                collection = "payments",
                documentId = "pay_pur_${original.id}",
                operation = CorrectionEffectOperation.UPSERT,
                replacement = mapOf(
                    "direction" to PaymentDirection.SUPPLIER_PAYMENT.name,
                    "partyId" to supplier.id,
                    "partyName" to supplier.name,
                    "dateMillis" to dateMillis,
                    "amountPaise" to safePaidNow,
                    "mode" to paymentMode.name,
                    "account" to PaymentAccount.fromMode(paymentMode).name,
                    "referenceNumber" to cleanBill.take(80),
                    "linkedInvoiceId" to original.id,
                    "allocatedAmountPaise" to minOf(safePaidNow, calc.finalAmountPaise),
                    "notes" to "Paid with purchase"
                )
            )
        } else {
            CorrectionLinkedEffect(
                collection = "payments",
                documentId = "pay_pur_${original.id}",
                operation = CorrectionEffectOperation.REVERSE,
                replacement = emptyMap()
            )
        }

        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.PURCHASE,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = listOf(movEffect, payEffect)
        )
    }

    fun buildPackedSaleCorrection(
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
        correctionId: String = Formatters.generateId("cor"),
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): TransactionCorrectionPlan {
        require(SaleType.fromRaw(original.saleType) == SaleType.PACKED) { "Only packed sales can use the packed sale correction adapter." }
        require(pricedItemsWithCogs.isNotEmpty()) { "Add at least one product to save a packed sale." }
        require(calc.totalPackets > 0L) { "Total packets must be > 0." }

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

        val replacement = mapOf<String, Any>(
            "retailerId" to retailer.id,
            "retailerName" to retailer.name,
            "dateMillis" to dateMillis,
            "items" to itemMaps,
            "totalPackets" to calc.totalPackets,
            "totalWeightGrams" to calc.totalWeightGrams,
            "grossAmountPaise" to calc.grossAmountPaise,
            "discountPaise" to calc.discountPaise,
            "deliveryChargePaise" to calc.deliveryChargePaise,
            "taxPaise" to calc.taxPaise,
            "netSaleAmountPaise" to calc.netSaleAmountPaise,
            "grandTotalPaise" to calc.grandTotalPaise,
            "receivedNowPaise" to calc.receivedNowPaise,
            "paymentMode" to paymentMode.name,
            "cogsPaise" to totalCogs,
            "negativeStockOverride" to negativeStockOverride,
            "notes" to notes.trim().take(500)
        )

        val newMovementIds = pricedItemsWithCogs.indices.map { idx -> "mov_sal_${original.id}_$idx" }.toSet()
        val movementEffects = pricedItemsWithCogs.mapIndexed { idx, item ->
            CorrectionLinkedEffect(
                collection = "inventoryMovements",
                documentId = "mov_sal_${original.id}_$idx",
                operation = CorrectionEffectOperation.UPSERT,
                replacement = mapOf(
                    "dateMillis" to dateMillis,
                    "stockType" to StockType.FINISHED.name,
                    "movementType" to MovementType.SALE_DISPATCHED.name,
                    "productId" to item.productId,
                    "productName" to item.productName,
                    "quantityGramsDelta" to -(item.packets * item.packetWeightGrams),
                    "packetsDelta" to -item.packets,
                    "costPaise" to -item.lineCogsPaise,
                    "linkedRecordId" to original.id,
                    "reason" to "Sale ${original.invoiceNumber} to ${retailer.name}".take(300)
                )
            )
        } + existingLinkedMovements
            .filter { it.linkedRecordId == original.id && it.id !in newMovementIds }
            .map { oldMov ->
                CorrectionLinkedEffect(
                    collection = "inventoryMovements",
                    documentId = oldMov.id,
                    operation = CorrectionEffectOperation.REVERSE,
                    replacement = emptyMap()
                )
            }

        val payEffect = salePaymentEffect(original.id, original.invoiceNumber, retailer, dateMillis, calc, paymentMode, isRaw = false)

        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.SALE,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = movementEffects + payEffect
        )
    }

    fun buildRawSaleCorrection(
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
        correctionId: String = Formatters.generateId("cor"),
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): TransactionCorrectionPlan {
        require(SaleType.fromRaw(original.saleType) == SaleType.RAW) { "Only raw sales can use the raw sale correction adapter." }
        require(calc.rawQuantityGrams > 0L) { "Raw sale quantity must be > 0." }

        val safeCogs = maxOf(0L, rawCogsPaise)
        val replacement = mapOf<String, Any>(
            "retailerId" to retailer.id,
            "retailerName" to retailer.name,
            "dateMillis" to dateMillis,
            "rawQuantityGrams" to calc.rawQuantityGrams,
            "rawVariantId" to rawVariantId.take(128),
            "rawVariantName" to rawVariantName.take(120),
            "rawRateBasis" to rawRateBasis.name,
            "rawRateInputPaise" to maxOf(0L, rawRateInputPaise),
            "rawRatePerKgPaise" to calc.rawRatePerKgPaise,
            "totalWeightGrams" to calc.rawQuantityGrams,
            "grossAmountPaise" to calc.grossAmountPaise,
            "discountPaise" to calc.discountPaise,
            "deliveryChargePaise" to calc.deliveryChargePaise,
            "taxPaise" to calc.taxPaise,
            "netSaleAmountPaise" to calc.netSaleAmountPaise,
            "grandTotalPaise" to calc.grandTotalPaise,
            "receivedNowPaise" to calc.receivedNowPaise,
            "paymentMode" to paymentMode.name,
            "cogsPaise" to safeCogs,
            "negativeStockOverride" to negativeStockOverride,
            "notes" to notes.trim().take(500)
        )

        val movEffect = CorrectionLinkedEffect(
            collection = "inventoryMovements",
            documentId = "mov_rsal_${original.id}",
            operation = CorrectionEffectOperation.UPSERT,
            replacement = mapOf(
                "dateMillis" to dateMillis,
                "stockType" to StockType.RAW.name,
                "movementType" to MovementType.RAW_SALE_DISPATCHED.name,
                "productId" to rawVariantId.take(128),
                "productName" to rawVariantName.ifBlank { "Raw Mungfali" }.take(120),
                "quantityGramsDelta" to -calc.rawQuantityGrams,
                "packetsDelta" to 0L,
                "costPaise" to -safeCogs,
                "linkedRecordId" to original.id,
                "reason" to "Raw Sale ${original.invoiceNumber} to ${retailer.name}".take(300)
            )
        )

        val payEffect = salePaymentEffect(original.id, original.invoiceNumber, retailer, dateMillis, calc, paymentMode, isRaw = true)

        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.SALE,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = listOf(movEffect, payEffect)
        )
    }

    private fun salePaymentEffect(
        saleId: String,
        invoiceNumber: String,
        retailer: PartyRecord,
        dateMillis: Long,
        calc: SaleCalcResult,
        paymentMode: PaymentMode,
        isRaw: Boolean
    ): CorrectionLinkedEffect {
        return if (calc.receivedNowPaise > 0L) {
            CorrectionLinkedEffect(
                collection = "payments",
                documentId = "pay_sal_$saleId",
                operation = CorrectionEffectOperation.UPSERT,
                replacement = mapOf(
                    "direction" to PaymentDirection.RETAILER_RECEIPT.name,
                    "partyId" to retailer.id,
                    "partyName" to retailer.name,
                    "dateMillis" to dateMillis,
                    "amountPaise" to calc.receivedNowPaise,
                    "mode" to paymentMode.name,
                    "account" to PaymentAccount.fromMode(paymentMode).name,
                    "referenceNumber" to invoiceNumber.trim().take(80),
                    "linkedInvoiceId" to saleId,
                    "allocatedAmountPaise" to minOf(calc.receivedNowPaise, calc.grandTotalPaise),
                    "notes" to if (isRaw) "Received with raw sale $invoiceNumber" else "Received with invoice $invoiceNumber"
                )
            )
        } else {
            CorrectionLinkedEffect(
                collection = "payments",
                documentId = "pay_sal_$saleId",
                operation = CorrectionEffectOperation.REVERSE,
                replacement = emptyMap()
            )
        }
    }

    fun buildExpenseCorrection(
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
        correctionId: String = Formatters.generateId("cor")
    ): TransactionCorrectionPlan {
        require(amountPaise > 0L) { "Expense amount must be greater than zero." }
        val cleanCategory = category.trim().take(80)
        require(cleanCategory.isNotEmpty()) { "Expense category is required." }

        val postedPayments = existingExpensePayments.filter {
            it.expenseId == original.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED
        }
        val initPaymentId = "epay_init_${original.id}"
        val nonInitPayments = postedPayments.filter { it.id != initPaymentId }

        val linkedEffects = mutableListOf<CorrectionLinkedEffect>()
        val finalPaidAmount: Long

        if (nonInitPayments.isNotEmpty()) {
            val totalPaid = postedPayments.sumOf { it.amountPaise }
            require(amountPaise >= totalPaid) {
                "Expense amount cannot be less than already paid (${Formatters.formatRupees(totalPaid)}). Edit or delete linked payments first."
            }
            finalPaidAmount = totalPaid
            postedPayments.forEach { pay ->
                linkedEffects += CorrectionLinkedEffect(
                    collection = "expensePayments",
                    documentId = pay.id,
                    operation = CorrectionEffectOperation.UPDATE_EXISTING,
                    replacement = mapOf(
                        "expenseCategory" to cleanCategory,
                        "partyId" to partyId.take(128),
                        "partyName" to partyName.take(120)
                    )
                )
            }
        } else {
            val safePaidNow = (paidNowPaise ?: original.paidAmountPaise).coerceIn(0L, amountPaise)
            finalPaidAmount = safePaidNow
            if (safePaidNow > 0L) {
                linkedEffects += CorrectionLinkedEffect(
                    collection = "expensePayments",
                    documentId = initPaymentId,
                    operation = CorrectionEffectOperation.UPSERT,
                    replacement = mapOf(
                        "expenseId" to original.id,
                        "expenseCategory" to cleanCategory,
                        "partyId" to partyId.take(128),
                        "partyName" to partyName.take(120),
                        "dateMillis" to paymentDateMillis,
                        "amountPaise" to safePaidNow,
                        "mode" to mode.name,
                        "account" to PaymentAccount.fromMode(mode).name,
                        "referenceNumber" to paymentReference.trim().take(80),
                        "description" to description.trim().ifBlank { "Payment for $cleanCategory" }.take(300)
                    )
                )
            } else {
                linkedEffects += CorrectionLinkedEffect(
                    collection = "expensePayments",
                    documentId = initPaymentId,
                    operation = CorrectionEffectOperation.REVERSE,
                    replacement = emptyMap()
                )
            }
        }

        val payStatus = when {
            finalPaidAmount >= amountPaise -> ExpensePaymentStatus.PAID
            finalPaidAmount > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
            else -> ExpensePaymentStatus.UNPAID
        }

        val replacement = mapOf<String, Any>(
            "dateMillis" to dateMillis,
            "category" to cleanCategory,
            "costBucket" to costBucket.name,
            "amountPaise" to amountPaise,
            "mode" to mode.name,
            "description" to description.trim().take(300),
            "partyId" to partyId.take(128),
            "partyName" to partyName.take(120),
            "includedInBatchCost" to includedInBatchCost,
            "paymentStatus" to payStatus.name,
            "paidAmountPaise" to finalPaidAmount
        )

        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.EXPENSE,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = linkedEffects
        )
    }

    fun buildPaymentCorrection(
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
        correctionId: String = Formatters.generateId("cor")
    ): TransactionCorrectionPlan {
        require(amountPaise > 0L) { "Payment amount must be greater than zero." }
        val safeAllocated = allocatedAmountPaise.coerceIn(0L, amountPaise)
        val replacement = mapOf<String, Any>(
            "partyId" to party.id,
            "partyName" to party.name,
            "dateMillis" to dateMillis,
            "amountPaise" to amountPaise,
            "mode" to mode.name,
            "account" to PaymentAccount.fromMode(mode).name,
            "referenceNumber" to referenceNumber.trim().take(80),
            "linkedInvoiceId" to linkedInvoiceId.trim().take(128),
            "allocatedAmountPaise" to safeAllocated,
            "notes" to notes.trim().take(500)
        )
        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.PAYMENT,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = emptyList()
        )
    }

    fun buildExpensePaymentCorrection(
        original: ExpensePaymentRecord,
        parentExpense: ExpenseRecord,
        allExpensePayments: List<ExpensePaymentRecord>,
        amountPaise: Long,
        paymentDateMillis: Long,
        mode: PaymentMode,
        referenceNumber: String,
        description: String,
        reason: String,
        correctionId: String = Formatters.generateId("cor")
    ): TransactionCorrectionPlan {
        require(amountPaise > 0L) { "Payment amount must be greater than zero." }
        val otherPaid = allExpensePayments
            .filter { it.expenseId == parentExpense.id && it.id != original.id && EntryStatus.fromRaw(it.status) == EntryStatus.POSTED }
            .sumOf { it.amountPaise }
        val maxAllowed = maxOf(0L, parentExpense.amountPaise - otherPaid)
        require(amountPaise <= maxAllowed) {
            "Payment exceeds remaining expense balance (${Formatters.formatRupees(maxAllowed)})."
        }
        val newTotalPaid = otherPaid + amountPaise
        val newStatus = when {
            newTotalPaid >= parentExpense.amountPaise -> ExpensePaymentStatus.PAID
            newTotalPaid > 0L -> ExpensePaymentStatus.PARTIALLY_PAID
            else -> ExpensePaymentStatus.UNPAID
        }
        val replacement = mapOf<String, Any>(
            "dateMillis" to paymentDateMillis,
            "amountPaise" to amountPaise,
            "mode" to mode.name,
            "account" to PaymentAccount.fromMode(mode).name,
            "referenceNumber" to referenceNumber.trim().take(80),
            "description" to description.trim().ifBlank { "Payment for ${parentExpense.category}" }.take(300)
        )
        val parentEffect = CorrectionLinkedEffect(
            collection = "expenses",
            documentId = parentExpense.id,
            operation = CorrectionEffectOperation.UPDATE_EXISTING,
            replacement = mapOf(
                "paymentStatus" to newStatus.name,
                "paidAmountPaise" to newTotalPaid
            )
        )
        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.EXPENSE_PAYMENT,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = listOf(parentEffect)
        )
    }

    fun buildReturnCorrection(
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
        correctionId: String = Formatters.generateId("cor")
    ): TransactionCorrectionPlan {
        require(amountPaise > 0L) { "Return amount must be > 0." }
        require(returnReason.trim().isNotEmpty()) { "Reason is mandatory for returns." }
        val returnType = ReturnType.fromRaw(original.returnType)
        val safeGrams = maxOf(0L, quantityGrams)
        val safePackets = maxOf(0L, packets)
        val cleanReturnReason = returnReason.trim().take(300)

        val replacement = mapOf<String, Any>(
            "partyId" to party.id,
            "partyName" to party.name,
            "linkedRecordId" to linkedRecordId.take(128),
            "productId" to product?.id.orEmpty(),
            "productName" to product?.name.orEmpty(),
            "dateMillis" to dateMillis,
            "quantityGrams" to safeGrams,
            "packets" to safePackets,
            "amountPaise" to amountPaise,
            "reason" to cleanReturnReason
        )

        val movReplacement = mutableMapOf<String, Any>(
            "dateMillis" to dateMillis,
            "linkedRecordId" to original.id,
            "reason" to cleanReturnReason
        )
        when (returnType) {
            ReturnType.PURCHASE_RETURN -> {
                movReplacement["stockType"] = StockType.RAW.name
                movReplacement["movementType"] = MovementType.PURCHASE_RETURN.name
                movReplacement["productId"] = ""
                movReplacement["productName"] = "Raw Mungfali"
                movReplacement["quantityGramsDelta"] = -safeGrams
                movReplacement["packetsDelta"] = 0L
                movReplacement["costPaise"] = -amountPaise
            }
            ReturnType.RAW_SALE_RETURN -> {
                movReplacement["stockType"] = StockType.RAW.name
                movReplacement["movementType"] = MovementType.RAW_SALES_RETURN.name
                movReplacement["productId"] = ""
                movReplacement["productName"] = "Raw Mungfali"
                movReplacement["quantityGramsDelta"] = safeGrams
                movReplacement["packetsDelta"] = 0L
                movReplacement["costPaise"] = amountPaise
            }
            ReturnType.SALE_RETURN -> {
                movReplacement["stockType"] = StockType.FINISHED.name
                movReplacement["movementType"] = MovementType.SALES_RETURN.name
                movReplacement["productId"] = product?.id.orEmpty()
                movReplacement["productName"] = product?.name.orEmpty()
                movReplacement["quantityGramsDelta"] = safePackets * (product?.packetWeightGrams ?: 0L)
                movReplacement["packetsDelta"] = safePackets
                movReplacement["costPaise"] = amountPaise
            }
        }

        val movEffect = CorrectionLinkedEffect(
            collection = "inventoryMovements",
            documentId = "mov_rtn_${original.id}",
            operation = CorrectionEffectOperation.UPSERT,
            replacement = movReplacement
        )

        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.RETURN,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = listOf(movEffect)
        )
    }

    fun buildStockAdjustmentCorrection(
        original: InventoryMovementRecord,
        stockType: StockType,
        product: ProductRecord?,
        dateMillis: Long,
        quantityGramsDelta: Long,
        packetsDelta: Long,
        costPaise: Long,
        adjustmentReason: String,
        reason: String,
        correctionId: String = Formatters.generateId("cor")
    ): TransactionCorrectionPlan {
        require(MovementType.fromRaw(original.movementType) == MovementType.STOCK_ADJUSTMENT) {
            "Only standalone stock adjustments can be edited directly."
        }
        require(adjustmentReason.trim().length >= 3) { "A clear reason is mandatory for stock adjustments." }
        require(quantityGramsDelta != 0L || packetsDelta != 0L) { "Adjustment quantity cannot be zero." }
        val replacement = mapOf<String, Any>(
            "dateMillis" to dateMillis,
            "stockType" to stockType.name,
            "productId" to product?.id.orEmpty(),
            "productName" to (product?.name ?: "Raw Mungfali"),
            "quantityGramsDelta" to quantityGramsDelta,
            "packetsDelta" to packetsDelta,
            "costPaise" to costPaise,
            "reason" to adjustmentReason.trim().take(300)
        )
        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.STOCK_ADJUSTMENT,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = emptyList()
        )
    }

    fun buildCashFlowCorrection(
        original: CashFlowRecord,
        flowType: CashFlowType,
        account: String,
        dateMillis: Long,
        amountPaise: Long,
        notes: String,
        reason: String,
        correctionId: String = Formatters.generateId("cor")
    ): TransactionCorrectionPlan {
        require(amountPaise > 0L) { "Amount must be greater than zero." }
        val safeAccount = if (account == "BANK") "BANK" else "CASH"
        val replacement = mapOf<String, Any>(
            "flowType" to flowType.name,
            "account" to safeAccount,
            "dateMillis" to dateMillis,
            "amountPaise" to amountPaise,
            "notes" to notes.trim().take(300)
        )
        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.CASH_FLOW,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = emptyList()
        )
    }

    fun buildPackingCorrection(
        original: PackingBatchRecord,
        dateMillis: Long,
        rawLotPurchaseId: String,
        calc: PackingCalcResult,
        varianceReason: String,
        notes: String,
        existingLinkedMovements: List<InventoryMovementRecord>,
        reason: String,
        correctionId: String = Formatters.generateId("cor"),
        rawVariantId: String = original.rawVariantId,
        rawVariantName: String = original.rawVariantName
    ): TransactionCorrectionPlan {
        val goodPackets = calc.variants.sumOf { it.packetsProduced }
        require(calc.rawConsumedGrams > 0L) { "Net raw consumed quantity must be > 0." }
        require(goodPackets > 0L) { "At least one good packet must be produced." }
        require(calc.variants.isNotEmpty()) { "Add at least one output product variant." }

        val single = calc.variants.singleOrNull()
        val primaryProductId = single?.productId ?: "MULTI"
        val primaryProductName = (single?.productName ?: "Multi (${calc.variants.size} sizes)").take(120)
        val primaryWeight = single?.packetWeightGrams ?: 0L

        val variantMaps = calc.variants.map { v ->
            mapOf(
                "productId" to v.productId,
                "productName" to v.productName,
                "packetWeightGrams" to v.packetWeightGrams,
                "packetsProduced" to v.packetsProduced,
                "defectivePackets" to 0L,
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

        val replacement = mapOf<String, Any>(
            "dateMillis" to dateMillis,
            "rawLotPurchaseId" to rawLotPurchaseId.take(128),
            "rawVariantId" to rawVariantId.take(128),
            "rawVariantName" to rawVariantName.take(120),
            "rawConsumedGrams" to calc.rawConsumedGrams,
            "productId" to primaryProductId,
            "productName" to primaryProductName,
            "packetWeightGrams" to primaryWeight,
            "packetsProduced" to goodPackets,
            "finishedNetGrams" to calc.finishedNetGrams,
            "wastageGrams" to calc.wastageGrams,
            "rawMaterialCostPaise" to calc.rawMaterialCostPaise,
            "packagingCostPaise" to calc.packagingCostPaise,
            "labourCostPaise" to calc.labourCostPaise,
            "otherPackingCostPaise" to calc.otherPackingCostPaise,
            "totalBatchCostPaise" to calc.totalBatchCostPaise,
            "costPerPacketPaise" to calc.costPerPacketPaise,
            "variants" to variantMaps,
            "expectedRawGrams" to calc.expectedRawGrams,
            "extraRawUsageGrams" to calc.extraRawUsageGrams,
            "recoverableUnusedRawGrams" to calc.recoverableUnusedRawGrams,
            "spillageLossGrams" to calc.spillageLossGrams,
            "otherLossGrams" to calc.otherLossGrams,
            "defectivePacketsTotal" to 0L,
            "rawCostOverridden" to calc.rawCostOverridden,
            "varianceGrams" to calc.varianceGrams,
            "varianceReason" to varianceReason.trim().take(300),
            "notes" to notes.trim().take(500)
        )

        val linkedEffects = mutableListOf<CorrectionLinkedEffect>()
        val activeMovementIds = mutableSetOf<String>()

        val rawMovId = "mov_raw_${original.id}"
        activeMovementIds += rawMovId
        linkedEffects += CorrectionLinkedEffect(
            collection = "inventoryMovements",
            documentId = rawMovId,
            operation = CorrectionEffectOperation.UPSERT,
            replacement = mapOf(
                "dateMillis" to dateMillis,
                "stockType" to StockType.RAW.name,
                "movementType" to MovementType.PACKING_CONSUMPTION.name,
                "productId" to rawVariantId.take(128),
                "productName" to rawVariantName.ifBlank { "Raw Mungfali" }.take(120),
                "quantityGramsDelta" to -calc.rawConsumedGrams,
                "packetsDelta" to 0L,
                "costPaise" to -calc.rawMaterialCostPaise,
                "linkedRecordId" to original.id,
                "reason" to "Packed $primaryProductName ($goodPackets pkts; Gross ${Formatters.formatWeight(calc.grossIssuedRawGrams)} - Recov ${Formatters.formatWeight(calc.recoverableUnusedRawGrams)})".take(300)
            )
        )

        calc.variants.forEachIndexed { idx, v ->
            if (v.packetsProduced > 0L) {
                val finId = "mov_fin_${original.id}_$idx"
                activeMovementIds += finId
                linkedEffects += CorrectionLinkedEffect(
                    collection = "inventoryMovements",
                    documentId = finId,
                    operation = CorrectionEffectOperation.UPSERT,
                    replacement = mapOf(
                        "dateMillis" to dateMillis,
                        "stockType" to StockType.FINISHED.name,
                        "movementType" to MovementType.FINISHED_PRODUCED.name,
                        "productId" to v.productId,
                        "productName" to v.productName,
                        "quantityGramsDelta" to v.packetsProduced * v.packetWeightGrams,
                        "packetsDelta" to v.packetsProduced,
                        "costPaise" to v.allocatedTotalCostPaise,
                        "linkedRecordId" to original.id,
                        "reason" to "Batch ${original.batchCode} produced (${v.packetsProduced} pkts @ ${Formatters.formatRupees(v.costPerPacketPaise)}/pkt)".take(300)
                    )
                )
            }
        }

        val recId = "mov_rec_${original.id}"
        activeMovementIds += recId
        linkedEffects += if (calc.recoverableUnusedRawGrams > 0L) {
            CorrectionLinkedEffect(
                collection = "inventoryMovements",
                documentId = recId,
                operation = CorrectionEffectOperation.UPSERT,
                replacement = mapOf(
                    "dateMillis" to dateMillis,
                    "stockType" to StockType.RAW.name,
                    "movementType" to MovementType.PACKING_RECOVERABLE_RETURN.name,
                    "productId" to "",
                    "productName" to "Raw Mungfali",
                    "quantityGramsDelta" to 0L,
                    "packetsDelta" to 0L,
                    "costPaise" to 0L,
                    "linkedRecordId" to original.id,
                    "reason" to "Recoverable unused raw ${Formatters.formatWeight(calc.recoverableUnusedRawGrams)} returned to godown (${original.batchCode})".take(300)
                )
            )
        } else {
            CorrectionLinkedEffect("inventoryMovements", recId, emptyMap(), CorrectionEffectOperation.REVERSE)
        }

        val wstId = "mov_wst_${original.id}"
        activeMovementIds += wstId
        linkedEffects += if (calc.wastageGrams > 0L) {
            CorrectionLinkedEffect(
                collection = "inventoryMovements",
                documentId = wstId,
                operation = CorrectionEffectOperation.UPSERT,
                replacement = mapOf(
                    "dateMillis" to dateMillis,
                    "stockType" to StockType.RAW.name,
                    "movementType" to MovementType.WASTAGE.name,
                    "productId" to primaryProductId,
                    "productName" to primaryProductName,
                    "quantityGramsDelta" to 0L,
                    "packetsDelta" to 0L,
                    "costPaise" to 0L,
                    "linkedRecordId" to original.id,
                    "reason" to "Process loss ${Formatters.formatWeight(calc.wastageGrams)} (Spillage ${Formatters.formatWeight(calc.spillageLossGrams)}, Other ${Formatters.formatWeight(calc.otherLossGrams)}) in ${original.batchCode}".take(300)
                )
            )
        } else {
            CorrectionLinkedEffect("inventoryMovements", wstId, emptyMap(), CorrectionEffectOperation.REVERSE)
        }

        val defId = "mov_def_${original.id}"
        activeMovementIds += defId
        linkedEffects += CorrectionLinkedEffect("inventoryMovements", defId, emptyMap(), CorrectionEffectOperation.REVERSE)

        existingLinkedMovements
            .filter { it.linkedRecordId == original.id && it.id !in activeMovementIds }
            .forEach { oldMov ->
                linkedEffects += CorrectionLinkedEffect("inventoryMovements", oldMov.id, emptyMap(), CorrectionEffectOperation.REVERSE)
            }

        return TransactionCorrectionPlan(
            type = CorrectableTransactionType.PACKING,
            transactionId = original.id,
            expectedVersion = original.correctionVersion,
            correctionId = correctionId,
            reason = reason.trim(),
            replacement = replacement,
            linkedEffects = linkedEffects
        )
    }
}
