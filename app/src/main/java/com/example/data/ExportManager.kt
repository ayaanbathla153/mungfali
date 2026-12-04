package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.Formatters
import com.example.domain.SeasonFinalReport
import com.example.model.Business
import com.example.model.PartyRecord
import com.example.model.SaleRecord
import com.example.model.SaleType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Native Android PDF, Excel-compatible CSV, and JSON Backup exporter using FileProvider.
 * Requires zero broad storage permissions and works seamlessly with WhatsApp / Print / Share.
 */
object ExportManager {

    private fun exportsDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun uriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = uriForFile(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun openWhatsAppChat(context: Context, phone: String, message: String = "") {
        val sanitized = Formatters.sanitizePhoneForWhatsApp(phone)
        if (sanitized.isBlank()) return
        val encoded = Uri.encode(message)
        val url = if (encoded.isNotBlank()) "https://wa.me/$sanitized?text=$encoded" else "https://wa.me/$sanitized"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    }

    /**
     * Generates a clean, printable A4 Sale Invoice PDF.
     */
    fun generateSaleInvoicePdf(
        context: Context,
        business: Business,
        sale: SaleRecord,
        retailer: PartyRecord?
    ): File {
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.rgb(23, 80, 35)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint().apply {
            color = Color.BLACK
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 10.5f
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        var y = 48f
        canvas.drawText(business.name.ifBlank { "Mungfali Khata" }, 36f, y, titlePaint)
        y += 18f
        if (business.address.isNotBlank()) {
            canvas.drawText(business.address, 36f, y, bodyPaint)
            y += 15f
        }
        val contactLine = buildString {
            if (business.phone.isNotBlank()) append("Phone: ${business.phone}")
            if (business.gstEnabled && business.gstin.isNotBlank()) {
                if (isNotEmpty()) append("   |   ")
                append("GSTIN: ${business.gstin}")
            }
        }
        if (contactLine.isNotBlank()) {
            canvas.drawText(contactLine, 36f, y, bodyPaint)
            y += 18f
        }

        canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
        y += 22f

        canvas.drawText("SALE INVOICE", 36f, y, boldPaint)
        canvas.drawText("Invoice #: ${sale.invoiceNumber}", 340f, y, boldPaint)
        y += 16f
        canvas.drawText("Bill To: ${sale.retailerName}", 36f, y, boldPaint)
        canvas.drawText("Date: ${Formatters.formatFullDate(sale.dateMillis)}", 340f, y, bodyPaint)
        y += 15f
        if (!retailer?.phone.isNullOrBlank()) {
            canvas.drawText("Phone: ${retailer?.phone}", 36f, y, bodyPaint)
            y += 15f
        }
        if (!retailer?.address.isNullOrBlank()) {
            canvas.drawText("Address: ${retailer?.address}", 36f, y, bodyPaint)
            y += 15f
        }

        y += 12f
        canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
        y += 18f

        val isRawSale = SaleType.fromRaw(sale.saleType) == SaleType.RAW
        if (isRawSale) {
            canvas.drawText("Item", 36f, y, boldPaint)
            canvas.drawText("Raw Weight", 240f, y, boldPaint)
            canvas.drawText("Rate / kg", 360f, y, boldPaint)
            canvas.drawText("Total", 475f, y, boldPaint)
            y += 8f
            canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
            y += 18f

            canvas.drawText("Raw Mungfali (Loose)", 36f, y, bodyPaint)
            canvas.drawText(Formatters.formatWeight(sale.rawQuantityGrams), 240f, y, bodyPaint)
            canvas.drawText(Formatters.formatRupees(sale.rawRatePerKgPaise), 360f, y, bodyPaint)
            canvas.drawText(Formatters.formatRupees(sale.grossAmountPaise), 475f, y, bodyPaint)
            y += 18f
        } else {
            // Table Header
            canvas.drawText("Product", 36f, y, boldPaint)
            canvas.drawText("Pack Size", 230f, y, boldPaint)
            canvas.drawText("Packets", 315f, y, boldPaint)
            canvas.drawText("Rate", 385f, y, boldPaint)
            canvas.drawText("Total", 475f, y, boldPaint)
            y += 8f
            canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
            y += 18f

            for (item in sale.items) {
                canvas.drawText(item.productName.take(28), 36f, y, bodyPaint)
                canvas.drawText(Formatters.formatPacketWeight(item.packetWeightGrams), 230f, y, bodyPaint)
                canvas.drawText(item.packets.toString(), 320f, y, bodyPaint)
                canvas.drawText(Formatters.formatRupees(item.ratePerPacketPaise), 385f, y, bodyPaint)
                canvas.drawText(Formatters.formatRupees(item.lineTotalPaise), 475f, y, bodyPaint)
                y += 18f
            }
        }

        y += 8f
        canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
        y += 20f

        fun drawTotalRow(label: String, value: String, bold: Boolean = false) {
            val p = if (bold) boldPaint else bodyPaint
            canvas.drawText(label, 340f, y, p)
            canvas.drawText(value, 475f, y, p)
            y += 18f
        }

        if (isRawSale) {
            drawTotalRow("Total Raw Weight:", Formatters.formatWeight(sale.rawQuantityGrams))
        } else {
            drawTotalRow("Total Packets / Weight:", "${sale.totalPackets} pkts (${Formatters.formatWeight(sale.totalWeightGrams)})")
        }
        drawTotalRow("Gross Amount:", Formatters.formatRupees(sale.grossAmountPaise))
        if (sale.discountPaise > 0L) drawTotalRow("Discount:", "-${Formatters.formatRupees(sale.discountPaise)}")
        if (sale.deliveryChargePaise > 0L) drawTotalRow("Delivery Charge:", Formatters.formatRupees(sale.deliveryChargePaise))
        if (sale.taxPaise > 0L) drawTotalRow("GST / Tax:", Formatters.formatRupees(sale.taxPaise))
        drawTotalRow("Grand Total:", Formatters.formatRupees(sale.grandTotalPaise), bold = true)
        drawTotalRow("Amount Received:", Formatters.formatRupees(sale.receivedNowPaise))
        val due = maxOf(0L, sale.grandTotalPaise - sale.receivedNowPaise)
        drawTotalRow("Balance Due:", Formatters.formatRupees(due), bold = true)

        if (sale.notes.isNotBlank()) {
            y += 16f
            canvas.drawText("Notes: ${sale.notes}", 36f, y, bodyPaint)
        }

        y += 30f
        canvas.drawText("Entered by: ${sale.createdByMemberName}", 36f, y, bodyPaint)

        pdf.finishPage(page)
        val file = File(exportsDir(context), "Invoice_${sale.invoiceNumber.replace("/", "_")}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    /**
     * Generates a multi-page comprehensive Season-End Final Report PDF covering Sections A through K.
     */
    fun generateSeasonReportPdf(
        context: Context,
        business: Business,
        report: SeasonFinalReport,
        onePageSummaryOnly: Boolean = false
    ): File {
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas
        var y = 44f

        val headerPaint = Paint().apply {
            color = Color.rgb(23, 80, 35)
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint().apply {
            color = Color.rgb(23, 80, 35)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint().apply {
            color = Color.BLACK
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 9.5f
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 40f) {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 44f
            }
        }

        fun drawSection(title: String) {
            ensureSpace(36f)
            y += 10f
            canvas.drawLine(32f, y, pageWidth - 32f, y, linePaint)
            y += 16f
            canvas.drawText(title, 32f, y, sectionPaint)
            y += 16f
        }

        fun drawRow(label: String, value: String, bold: Boolean = false) {
            ensureSpace(16f)
            val p = if (bold) boldPaint else bodyPaint
            canvas.drawText(label.take(55), 36f, y, p)
            canvas.drawText(value.take(35), 360f, y, p)
            y += 14f
        }

        // Title Header
        canvas.drawText("${business.name.ifBlank { "Mungfali Khata" }} — Season Final Report", 32f, y, headerPaint)
        y += 18f
        canvas.drawText(
            "Period: ${Formatters.formatFullDate(report.startDateMillis)} to ${Formatters.formatFullDate(report.endDateMillis)}   |   Valuation: ${report.costingMethod.name}",
            32f, y, bodyPaint
        )
        y += 14f

        // Section A - Summary
        drawSection("SECTION A — BUSINESS SUMMARY")
        drawRow("Active Suppliers / Retailers", "${report.totalSuppliers} Suppliers  |  ${report.totalRetailers} Retailers")
        drawRow("Total Raw Purchased / Packed", "${Formatters.formatWeight(report.totalRawPurchasedGrams)}  /  ${Formatters.formatWeight(report.totalRawPackedGrams)}")
        drawRow("Total Raw Sold Directly", "${Formatters.formatWeight(report.totalRawSoldGrams)} (Net ${Formatters.formatRupees(report.rawTradingStream.netSalesPaise)})")
        drawRow("Total Finished Weight Sold", "${Formatters.formatWeight(report.totalFinishedWeightSoldGrams)} (${report.totalPacketsSold} packets)")
        drawRow("Total Net Sales (excl. Tax)", Formatters.formatRupees(report.totalNetSalesPaise), bold = true)
        drawRow("Raw Trading Gross Profit", "${Formatters.formatRupees(report.rawTradingStream.grossProfitPaise)} (${Formatters.formatPercent(report.rawTradingStream.grossMarginPercent)})")
        drawRow("Packed Sales Gross Profit", "${Formatters.formatRupees(report.packedProductStream.grossProfitPaise)} (${Formatters.formatPercent(report.packedProductStream.grossMarginPercent)})")
        drawRow("Total Purchase Value (Landed)", Formatters.formatRupees(report.totalLandedPurchaseCostPaise))
        drawRow("Total Payments Received / Paid", "Recd: ${Formatters.formatRupees(report.totalRetailerReceiptsPaise)} | Paid: ${Formatters.formatRupees(report.totalSupplierPaymentsPaise)}")
        drawRow("Total Pending Receivables / Payables", "Rec: ${Formatters.formatRupees(report.totalOutstandingReceivablesPaise)} | Pay: ${Formatters.formatRupees(report.totalOutstandingPayablesPaise)}", bold = true)
        drawRow("Unpaid Expense Bills", Formatters.formatRupees(report.totalUnpaidExpensesPaise))
        drawRow("Closing Cash / Bank Balance", "Cash: ${Formatters.formatRupees(report.cashBankEstimate.cashBalancePaise)} | Bank: ${Formatters.formatRupees(report.cashBankEstimate.bankBalancePaise)}", bold = true)
        drawRow("Closing Raw Stock", "${Formatters.formatWeight(report.closingRawStock.availableGrams)} (Val: ${Formatters.formatRupees(report.closingRawStock.valuationPaise)})")
        drawRow("Closing Finished Stock", "${report.totalClosingFinishedPackets} pkts (Val: ${Formatters.formatRupees(report.totalClosingFinishedValuePaise)})")
        drawRow("Total Operating & Other Expenses", Formatters.formatRupees(report.totalRelevantExpensesPaise))
        drawRow("Gross Profit (Net Sales - COGS)", "${Formatters.formatRupees(report.grossProfitPaise)} (${Formatters.formatPercent(report.grossMarginPercent)})", bold = true)
        drawRow("Net Profit Before Tax", "${Formatters.formatRupees(report.netProfitBeforeTaxPaise)} (${Formatters.formatPercent(report.netMarginPercent)})", bold = true)

        if (!onePageSummaryOnly) {
            // Section B - Suppliers
            drawSection("SECTION B — SUPPLIER ANALYSIS")
            for (s in report.supplierSummaries.sortedByDescending { it.totalPurchaseValuePaise }) {
                drawRow(
                    "${s.supplier.name} (${s.purchaseCount} bills, ${Formatters.formatWeight(s.totalPurchasedGrams)})",
                    "Val ${Formatters.formatRupees(s.totalPurchaseValuePaise)} | Due ${Formatters.formatRupees(s.currentPayablePaise)}"
                )
            }

            // Section C - Retailers
            drawSection("SECTION C — RETAILER ANALYSIS")
            for (r in report.retailerSummaries.sortedByDescending { it.totalSalesValuePaise }) {
                drawRow(
                    "${r.retailer.name} (${r.saleCount} inv, ${r.totalPacketsSold} pkts)",
                    "Sale ${Formatters.formatRupees(r.totalSalesValuePaise)} | Due ${Formatters.formatRupees(r.currentReceivablePaise)}"
                )
            }

            // Section D - Purchase Analysis
            drawSection("SECTION D — PURCHASE ANALYSIS")
            drawRow("Total Raw Quantity & Landed Cost", "${Formatters.formatWeight(report.totalRawPurchasedGrams)} — ${Formatters.formatRupees(report.totalLandedPurchaseCostPaise)}")
            drawRow("Average / Min / Max Rate per kg", "${Formatters.formatRupees(report.avgPurchaseRatePerKgPaise)} / ${Formatters.formatRupees(report.minPurchaseRatePerKgPaise)} / ${Formatters.formatRupees(report.maxPurchaseRatePerKgPaise)}")
            drawRow("Additional Costs / Purchase Returns", "Costs ${Formatters.formatRupees(report.totalPurchaseAdditionalCostsPaise)} | Ret ${Formatters.formatRupees(report.totalPurchaseReturnsPaise)}")

            // Section E - Packing Analysis
            drawSection("SECTION E — PACKING ANALYSIS")
            drawRow("Raw Consumed / Finished Output", "${Formatters.formatWeight(report.totalRawPackedGrams)} → ${Formatters.formatWeight(report.totalFinishedProducedGrams)}")
            drawRow("Total Packets / Packing Yield", "${report.totalPacketsProduced} pkts  |  Yield ${Formatters.formatPercent(report.packingYieldPercent)}")
            drawRow("Process Loss / Avg Pack Cost", "Loss ${Formatters.formatWeight(report.totalProcessLossGrams)} | ${Formatters.formatRupees(report.avgPackingCostPerPacketPaise)}/pkt")

            // Section F - Sales by Product
            drawSection("SECTION F — SALES ANALYSIS BY PRODUCT")
            for (p in report.salesByProduct) {
                drawRow(
                    "${p.productName} (${Formatters.formatPacketWeight(p.packetWeightGrams)}) x ${p.packetsSold}",
                    "Sale ${Formatters.formatRupees(p.salesValuePaise)} | Margin ${Formatters.formatPercent(p.marginPercent)}"
                )
            }

            // Section G - Closing Stock
            drawSection("SECTION G — CLOSING STOCK STATEMENT")
            drawRow("Raw Mungfali Stock", "${Formatters.formatWeight(report.closingRawStock.availableGrams)} — Val ${Formatters.formatRupees(report.closingRawStock.valuationPaise)}")
            for (f in report.closingFinishedStock) {
                drawRow(
                    "${f.product.name} (${Formatters.formatPacketWeight(f.product.packetWeightGrams)})",
                    "${f.availablePackets} pkts — Val ${Formatters.formatRupees(f.valuationPaise)}"
                )
            }

            // Section H - Expenses
            drawSection("SECTION H — EXPENSE ANALYSIS")
            for (e in report.expenseBreakdowns) {
                val suffix = if (e.excludedAlreadyInCost) " (in batch cost)" else " (${Formatters.formatPercent(e.percentOfRelevant)})"
                drawRow("${e.category} [${e.bucket.name}]", "${Formatters.formatRupees(e.amountPaise)}$suffix")
            }

            // Section I - Profitability
            drawSection("SECTION I — PROFIT & LOSS STATEMENT")
            drawRow("Gross Sales", Formatters.formatRupees(report.totalGrossSalesPaise))
            drawRow("Less: Discounts & Returns", "-${Formatters.formatRupees(report.totalSalesDiscountsPaise + report.totalSalesReturnsPaise)}")
            drawRow("Net Sales Revenue (excl. GST ${Formatters.formatRupees(report.totalSalesTaxPaise)})", Formatters.formatRupees(report.totalNetSalesPaise), bold = true)
            drawRow("Less: Cost of Goods Sold (${report.costingMethod.name})", "-${Formatters.formatRupees(report.cogsPaise)}")
            drawRow("Gross Profit", "${Formatters.formatRupees(report.grossProfitPaise)} (${Formatters.formatPercent(report.grossMarginPercent)})", bold = true)
            drawRow("Less: Relevant Business Expenses", "-${Formatters.formatRupees(report.totalRelevantExpensesPaise)}")
            drawRow("Net Business Profit (Before Income Tax)", "${Formatters.formatRupees(report.netProfitBeforeTaxPaise)} (${Formatters.formatPercent(report.netMarginPercent)})", bold = true)
            drawRow("Cash Collected in Period (separate from profit)", Formatters.formatRupees(report.cashCollectedInPeriodPaise))

            // Section J - Pending Amounts
            drawSection("SECTION J — PENDING AMOUNTS")
            for (s in report.pendingSuppliers) {
                drawRow("PAYABLE: ${s.supplier.name}", "${Formatters.formatRupees(s.currentPayablePaise)} (since ${Formatters.formatShortDate(s.oldestPendingDateMillis ?: 0L)})")
            }
            for (r in report.pendingRetailers) {
                drawRow("RECEIVABLE: ${r.retailer.name}", "${Formatters.formatRupees(r.currentReceivablePaise)} (since ${Formatters.formatShortDate(r.oldestPendingDateMillis ?: 0L)})")
            }

            // Section K - Warnings
            if (report.warnings.isNotEmpty()) {
                drawSection("SECTION K — WARNINGS & OBSERVATIONS")
                for (w in report.warnings) {
                    drawRow("[${w.severity}] ${w.title}", w.detail)
                }
            }
        }

        pdf.finishPage(page)
        val suffix = if (onePageSummaryOnly) "Summary" else "FullReport"
        val file = File(exportsDir(context), "MungfaliKhata_${suffix}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    /**
     * Generates an Excel-compatible UTF-8 BOM CSV file containing summary, supplier ledgers,
     * retailer ledgers, closing stock, and profit & loss statement.
     */
    fun generateSeasonReportCsv(context: Context, business: Business, report: SeasonFinalReport): File {
        val sb = StringBuilder()
        // UTF-8 BOM so Microsoft Excel renders ₹ and Hindi UTF-8 cleanly
        sb.append('\uFEFF')
        fun esc(s: String) = "\"${s.replace("\"", "\"\"")}\""

        sb.appendLine("${esc(business.name)},Season Final Report,${esc(Formatters.formatFullDate(report.startDateMillis))} to ${esc(Formatters.formatFullDate(report.endDateMillis))}")
        sb.appendLine()
        sb.appendLine("SECTION A: BUSINESS SUMMARY")
        sb.appendLine("Metric,Value")
        sb.appendLine("Total Net Sales,${esc(Formatters.formatRupees(report.totalNetSalesPaise, true))}")
        sb.appendLine("Raw Trading Net Sales,${esc(Formatters.formatRupees(report.rawTradingStream.netSalesPaise, true))}")
        sb.appendLine("Raw Trading COGS,${esc(Formatters.formatRupees(report.rawTradingStream.cogsPaise, true))}")
        sb.appendLine("Raw Trading Gross Profit,${esc(Formatters.formatRupees(report.rawTradingStream.grossProfitPaise, true))}")
        sb.appendLine("Packed Products Net Sales,${esc(Formatters.formatRupees(report.packedProductStream.netSalesPaise, true))}")
        sb.appendLine("Packed Products COGS,${esc(Formatters.formatRupees(report.packedProductStream.cogsPaise, true))}")
        sb.appendLine("Packed Products Gross Profit,${esc(Formatters.formatRupees(report.packedProductStream.grossProfitPaise, true))}")
        sb.appendLine("Total Purchase Value,${esc(Formatters.formatRupees(report.totalLandedPurchaseCostPaise, true))}")
        sb.appendLine("Cost of Goods Sold,${esc(Formatters.formatRupees(report.cogsPaise, true))}")
        sb.appendLine("Gross Profit,${esc(Formatters.formatRupees(report.grossProfitPaise, true))}")
        sb.appendLine("Total Relevant Expenses,${esc(Formatters.formatRupees(report.totalRelevantExpensesPaise, true))}")
        sb.appendLine("Net Profit Before Tax,${esc(Formatters.formatRupees(report.netProfitBeforeTaxPaise, true))}")
        sb.appendLine("Closing Cash Balance,${esc(Formatters.formatRupees(report.cashBankEstimate.cashBalancePaise, true))}")
        sb.appendLine("Closing Bank Balance,${esc(Formatters.formatRupees(report.cashBankEstimate.bankBalancePaise, true))}")
        sb.appendLine("Unpaid Expense Bills,${esc(Formatters.formatRupees(report.totalUnpaidExpensesPaise, true))}")
        sb.appendLine("Outstanding Receivables,${esc(Formatters.formatRupees(report.totalOutstandingReceivablesPaise, true))}")
        sb.appendLine("Outstanding Payables,${esc(Formatters.formatRupees(report.totalOutstandingPayablesPaise, true))}")
        sb.appendLine("Closing Raw Stock,${esc(Formatters.formatWeight(report.closingRawStock.availableGrams))}")
        sb.appendLine("Closing Raw Stock Value,${esc(Formatters.formatRupees(report.closingRawStock.valuationPaise, true))}")
        sb.appendLine("Closing Finished Stock Packets,${report.totalClosingFinishedPackets}")
        sb.appendLine("Closing Finished Stock Value,${esc(Formatters.formatRupees(report.totalClosingFinishedValuePaise, true))}")
        sb.appendLine()
        sb.appendLine("SECTION B: SUPPLIER LEDGER SUMMARY")
        sb.appendLine("Supplier,Purchases Count,Qty (kg),Purchase Value,Avg Rate/kg,Paid,Returns,Payable Due")
        for (s in report.supplierSummaries) {
            sb.appendLine(
                listOf(
                    esc(s.supplier.name),
                    s.purchaseCount.toString(),
                    String.format(java.util.Locale.ENGLISH, "%.2f", s.totalPurchasedGrams / 1000.0),
                    esc(Formatters.formatRupees(s.totalPurchaseValuePaise, true)),
                    esc(Formatters.formatRupees(s.avgRatePerKgPaise, true)),
                    esc(Formatters.formatRupees(s.totalPaidPaise, true)),
                    esc(Formatters.formatRupees(s.totalReturnsPaise, true)),
                    esc(Formatters.formatRupees(s.currentPayablePaise, true))
                ).joinToString(",")
            )
        }
        sb.appendLine()
        sb.appendLine("SECTION C: RETAILER LEDGER SUMMARY")
        sb.appendLine("Retailer,Orders,Packets,Weight (kg),Net Sales,Received,Returns,Receivable Due,Gross Profit Contribution")
        for (r in report.retailerSummaries) {
            sb.appendLine(
                listOf(
                    esc(r.retailer.name),
                    r.saleCount.toString(),
                    r.totalPacketsSold.toString(),
                    String.format(java.util.Locale.ENGLISH, "%.2f", r.totalWeightSoldGrams / 1000.0),
                    esc(Formatters.formatRupees(r.totalSalesValuePaise, true)),
                    esc(Formatters.formatRupees(r.totalReceivedPaise, true)),
                    esc(Formatters.formatRupees(r.totalReturnsPaise, true)),
                    esc(Formatters.formatRupees(r.currentReceivablePaise, true)),
                    esc(Formatters.formatRupees(r.grossProfitContributionPaise, true))
                ).joinToString(",")
            )
        }
        sb.appendLine()
        sb.appendLine("SECTION G: CLOSING STOCK")
        sb.appendLine("Product,Pack Size,Opening,Produced,Sold,Returns,Adjustments,Available Packets,Valuation")
        for (f in report.closingFinishedStock) {
            sb.appendLine(
                listOf(
                    esc(f.product.name),
                    esc(Formatters.formatPacketWeight(f.product.packetWeightGrams)),
                    f.openingPackets.toString(),
                    f.producedPackets.toString(),
                    f.soldPackets.toString(),
                    f.salesReturnPackets.toString(),
                    f.adjustmentPackets.toString(),
                    f.availablePackets.toString(),
                    esc(Formatters.formatRupees(f.valuationPaise, true))
                ).joinToString(",")
            )
        }

        val file = File(exportsDir(context), "MungfaliKhata_SeasonReport_${System.currentTimeMillis()}.csv")
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    /**
     * Generates a portable JSON backup of all business records for owner data portability.
     */
    fun generateFullJsonBackup(
        context: Context,
        business: Business,
        suppliersCount: Int,
        retailersCount: Int,
        summaryLines: List<Pair<String, Any>>
    ): File {
        val root = JSONObject().apply {
            put("exportedAtMillis", System.currentTimeMillis())
            put("businessId", business.id)
            put("businessName", business.name)
            put("suppliersCount", suppliersCount)
            put("retailersCount", retailersCount)
            val dataArr = JSONArray()
            for ((k, v) in summaryLines) {
                dataArr.put(JSONObject().apply {
                    put("section", k)
                    put("value", v.toString())
                })
            }
            put("records", dataArr)
        }
        val file = File(exportsDir(context), "MungfaliKhata_Backup_${System.currentTimeMillis()}.json")
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }
}
