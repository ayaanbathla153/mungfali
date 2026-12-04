package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.domain.ExpensePaymentSummary
import com.example.model.*
import com.example.ui.screens.EntryDetailModal
import com.example.ui.theme.MungfaliKhataTheme
import com.example.viewmodel.BusinessWorkspaceData
import com.example.viewmodel.RecentActivityItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EntriesEditDeleteUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = 1760000000000L
    private val supplier = PartyRecord(id = "sup_1", businessId = "biz_1", name = "Kisan Mandi")
    private val retailer = PartyRecord(id = "ret_1", businessId = "biz_1", name = "Gupta Kirana")
    private val product = ProductRecord(id = "prd_1", businessId = "biz_1", name = "Mungfali 500g", packetWeightGrams = 500L)

    private val purchase = PurchaseRecord(
        id = "pur_1", businessId = "biz_1", supplierId = supplier.id, supplierName = supplier.name,
        dateMillis = now, acceptedGrams = 50_000L, ratePerKgPaise = 90_00L, finalAmountPaise = 4_500_00L, status = EntryStatus.POSTED.name
    )
    private val packedSale = SaleRecord(
        id = "sal_1", businessId = "biz_1", saleType = SaleType.PACKED.name, invoiceNumber = "INV-1",
        retailerId = retailer.id, retailerName = retailer.name, dateMillis = now,
        items = listOf(SaleLineItem(product.id, product.name, 500L, 10L, 70_00L, 700_00L, 500_00L)),
        totalPackets = 10L, totalWeightGrams = 5_000L, grandTotalPaise = 700_00L, status = EntryStatus.POSTED.name
    )
    private val rawSale = SaleRecord(
        id = "rsal_1", businessId = "biz_1", saleType = SaleType.RAW.name, invoiceNumber = "INV-R1",
        retailerId = retailer.id, retailerName = retailer.name, dateMillis = now,
        rawQuantityGrams = 20_000L, rawRatePerKgPaise = 110_00L, totalWeightGrams = 20_000L,
        grandTotalPaise = 2_200_00L, status = EntryStatus.POSTED.name
    )
    private val expense = ExpenseRecord(
        id = "exp_1", businessId = "biz_1", dateMillis = now, category = "Transport",
        costBucket = ExpenseBucket.OPERATING.name, amountPaise = 500_00L, mode = PaymentMode.CASH.name,
        paymentStatus = ExpensePaymentStatus.PAID.name, paidAmountPaise = 500_00L, status = EntryStatus.POSTED.name
    )
    private val supplierPayment = PaymentRecord(
        id = "pay_out_1", businessId = "biz_1", direction = PaymentDirection.SUPPLIER_PAYMENT.name,
        partyId = supplier.id, partyName = supplier.name, dateMillis = now, amountPaise = 1_000_00L,
        mode = PaymentMode.CASH.name, status = EntryStatus.POSTED.name
    )
    private val customerReceipt = PaymentRecord(
        id = "pay_in_1", businessId = "biz_1", direction = PaymentDirection.RETAILER_RECEIPT.name,
        partyId = retailer.id, partyName = retailer.name, dateMillis = now, amountPaise = 700_00L,
        mode = PaymentMode.UPI.name, status = EntryStatus.POSTED.name
    )
    private val expensePayment = ExpensePaymentRecord(
        id = "epay_1", businessId = "biz_1", expenseId = expense.id, expenseCategory = expense.category,
        dateMillis = now, amountPaise = 500_00L, mode = PaymentMode.CASH.name, status = EntryStatus.POSTED.name
    )
    private val returnRecord = ReturnRecord(
        id = "rtn_1", businessId = "biz_1", returnType = ReturnType.SALE_RETURN.name,
        partyId = retailer.id, partyName = retailer.name, productId = product.id, productName = product.name,
        dateMillis = now, quantityGrams = 1_000L, packets = 2L, amountPaise = 140_00L, reason = "Damaged", status = EntryStatus.POSTED.name
    )
    private val stockAdjustment = InventoryMovementRecord(
        id = "adj_1", businessId = "biz_1", dateMillis = now, stockType = StockType.RAW.name,
        movementType = MovementType.STOCK_ADJUSTMENT.name, productName = "Raw Mungfali",
        quantityGramsDelta = -1_000L, reason = "Moisture loss", status = EntryStatus.POSTED.name
    )
    private val transferFlow = CashFlowRecord(
        id = "cf_1", businessId = "biz_1", flowType = CashFlowType.CASH_TO_BANK.name,
        account = "CASH", dateMillis = now, amountPaise = 2_000_00L, status = EntryStatus.POSTED.name
    )
    private val capitalFlow = CashFlowRecord(
        id = "cf_2", businessId = "biz_1", flowType = CashFlowType.CAPITAL_IN.name,
        account = "CASH", dateMillis = now, amountPaise = 10_000_00L, status = EntryStatus.POSTED.name
    )
    private val packingBatch = PackingBatchRecord(
        id = "pck_1", businessId = "biz_1", batchCode = "PK-1", dateMillis = now,
        rawConsumedGrams = 5_000L, productId = product.id, productName = product.name,
        packetWeightGrams = 500L, packetsProduced = 10L, finishedNetGrams = 5_000L,
        totalBatchCostPaise = 50_000L, costPerPacketPaise = 5_000L, status = EntryStatus.POSTED.name
    )

    private val workspace = BusinessWorkspaceData(
        business = Business(id = "biz_1", name = "Test Biz", ownerUid = "owner_1", memberUids = listOf("owner_1"), adminUids = listOf("owner_1")),
        suppliers = listOf(supplier),
        retailers = listOf(retailer),
        products = listOf(product),
        purchases = listOf(purchase),
        packingBatches = listOf(packingBatch),
        sales = listOf(packedSale, rawSale),
        payments = listOf(supplierPayment, customerReceipt),
        expenses = listOf(expense),
        expensePayments = listOf(expensePayment),
        movements = listOf(stockAdjustment),
        returns = listOf(returnRecord),
        cashFlows = listOf(transferFlow, capitalFlow),
        isLoading = false
    )

    private fun itemFor(id: String, type: String, title: String, reversed: Boolean = false) = RecentActivityItem(
        id = id, type = type, title = title, subtitle = "Details",
        amountDisplay = "₹100", dateMillis = now, operatorName = "Owner",
        reversed = reversed, rawAmountPaise = 10_000L
    )

    @Test
    fun `owner sees Edit and Delete for all 12 transaction types and Edit triggers callback`() {
        val cases = listOf(
            itemFor("pur_1", "PURCHASE", "Kisan Mandi"),
            itemFor("sal_1", "SALE", "Gupta Kirana"),
            itemFor("rsal_1", "SALE", "Gupta Kirana Raw"),
            itemFor("exp_1", "EXPENSE", "Transport"),
            itemFor("pay_out_1", "PAYMENT_OUT", "Kisan Mandi"),
            itemFor("pay_in_1", "PAYMENT_IN", "Gupta Kirana"),
            itemFor("epay_1", "EXPENSE_PAYMENT", "Transport"),
            itemFor("rtn_1", "RETURN", "Gupta Kirana"),
            itemFor("adj_1", "STOCK_ADJUSTMENT", "Raw Mungfali"),
            itemFor("cf_1", "CASH_FLOW", "Cash to Bank"),
            itemFor("cf_2", "CASH_FLOW", "Capital In"),
            itemFor("pck_1", "PACKING", "Mungfali 500g")
        )

        var currentIndex by mutableIntStateOf(0)
        var lastEditedType = ""

        composeRule.setContent {
            MungfaliKhataTheme {
                val activeItem = cases[currentIndex]
                EntryDetailModal(
                    item = activeItem,
                    workspace = workspace,
                    expenseSummary = if (activeItem.type == "EXPENSE") {
                        ExpensePaymentSummary(expense, 500_00L, 0L, ExpensePaymentStatus.PAID, listOf(expensePayment))
                    } else null,
                    isOwner = true,
                    canWrite = true,
                    onShareSalePdf = {},
                    onRepeatPurchase = {},
                    onEditPurchase = { lastEditedType = "PURCHASE:${it.id}" },
                    onRepeatSale = {},
                    onEditSale = { lastEditedType = "SALE:${it.id}" },
                    onEditExpense = { lastEditedType = "EXPENSE:${it.id}" },
                    onEditPayment = { lastEditedType = "PAYMENT:${it.id}" },
                    onEditPackingBatch = { lastEditedType = "PACKING:${it.id}" },
                    onPayExpense = { _, _, _, _, _, _, _ -> },
                    onResolveLegacyExpense = { _, _, _, _ -> },
                    onReverse = { _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        cases.forEachIndexed { idx, item ->
            currentIndex = idx
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("entry_detail_edit_button").assertIsDisplayed()
            composeRule.onNodeWithTag("entry_detail_delete_button").assertIsDisplayed()

            // For form-backed edits, clicking Edit opens the form callback with the exact ID
            if (item.type in setOf("PURCHASE", "SALE", "EXPENSE", "PAYMENT_OUT", "PAYMENT_IN", "PACKING")) {
                composeRule.onNodeWithTag("entry_detail_edit_button").performClick()
                assertTrue("Expected edit callback for ${item.id}, got $lastEditedType", lastEditedType.endsWith(item.id))
            }
        }
    }

    @Test
    fun `clicking Delete opens confirmation and invokes logical reversal`() {
        var reversedCol = ""
        var reversedId = ""
        var reversedReason = ""

        composeRule.setContent {
            MungfaliKhataTheme {
                EntryDetailModal(
                    item = itemFor("pur_1", "PURCHASE", "Kisan Mandi"),
                    workspace = workspace,
                    expenseSummary = null,
                    isOwner = true,
                    canWrite = true,
                    onShareSalePdf = {},
                    onRepeatPurchase = {},
                    onRepeatSale = {},
                    onEditPackingBatch = {},
                    onPayExpense = { _, _, _, _, _, _, _ -> },
                    onResolveLegacyExpense = { _, _, _, _ -> },
                    onReverse = { col, id, reason ->
                        reversedCol = col
                        reversedId = id
                        reversedReason = reason
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("entry_detail_delete_button").performClick()
        composeRule.onNodeWithText("Reason for deletion *").performScrollTo().performTextInput("Wrong bill")
        composeRule.onNodeWithTag("entry_detail_confirm_delete_button").performScrollTo().performClick()

        assertEquals("purchases", reversedCol)
        assertEquals("pur_1", reversedId)
        assertEquals("Wrong bill", reversedReason)
    }

    @Test
    fun `reversed entry hides Edit and Delete and shows Restore for owner`() {
        composeRule.setContent {
            MungfaliKhataTheme {
                EntryDetailModal(
                    item = itemFor("pur_1", "PURCHASE", "Kisan Mandi", reversed = true),
                    workspace = workspace,
                    expenseSummary = null,
                    isOwner = true,
                    canWrite = true,
                    onShareSalePdf = {},
                    onRepeatPurchase = {},
                    onRepeatSale = {},
                    onEditPackingBatch = {},
                    onPayExpense = { _, _, _, _, _, _, _ -> },
                    onResolveLegacyExpense = { _, _, _, _ -> },
                    onReverse = { _, _, _ -> },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("entry_detail_edit_button").assertDoesNotExist()
        composeRule.onNodeWithTag("entry_detail_delete_button").assertDoesNotExist()
        composeRule.onNodeWithTag("entry_detail_restore_button").assertIsDisplayed()
    }
}
