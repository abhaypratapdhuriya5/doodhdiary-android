package com.example.utilities

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.models.MilkEntry
import com.example.models.PaymentAllocation
import com.example.models.PaymentRecord
import java.io.File
import java.io.FileOutputStream

/**
 * Generates professional banking-style PDF statements and accurate CSV exports
 * with Android Share Sheet integration via FileProvider.
 */
object ExportManager {

    fun generateMilkCsvString(entries: List<MilkEntry>): String {
        val sb = StringBuilder(entries.size * 48 + 64)
        sb.appendLine("Date,Quantity (L),Rate (INR/L),Amount (INR),Notes")
        entries.sortedBy { it.date }.forEach { entry ->
            val dateDisplay = DairyDate.formatIsoDisplay(entry.date)
            val qty = MoneyMath.formatLitres(entry.quantityMl, includeUnit = false)
            val rate = MoneyMath.formatPaisePlain(entry.ratePaisePerLitre)
            val amount = MoneyMath.formatPaisePlain(entry.amountPaise)
            val notes = escapeCsv(entry.notes)
            sb.append(dateDisplay).append(',')
                .append(qty).append(',')
                .append(rate).append(',')
                .append(amount).append(',')
                .appendLine(notes)
        }
        return sb.toString()
    }

    fun generatePaymentsCsvString(
        payments: List<PaymentRecord>,
        allocations: List<PaymentAllocation>
    ): String {
        val allocByPayment = allocations.groupBy { it.paymentId }
        val sb = StringBuilder(payments.size * 96 + 80)
        sb.appendLine("Payment Date,Amount Received (INR),Periods Settled,Allocated Total (INR),Note")
        payments.sortedBy { it.paymentDate }.forEach { payment ->
            val dateDisplay = DairyDate.formatIsoDisplay(payment.paymentDate)
            val amt = MoneyMath.formatPaisePlain(payment.amountPaise)
            val allocs = allocByPayment[payment.paymentId].orEmpty()
            val periodsDesc = if (allocs.isEmpty()) {
                "Unallocated Advance"
            } else {
                allocs.joinToString("; ") { a ->
                    val s = DairyDate.formatIsoDisplay(a.periodStart)
                    val e = DairyDate.formatIsoDisplay(a.periodEnd)
                    val label = a.periodName.ifBlank { a.periodType }
                    "$label ($s - $e): INR ${MoneyMath.formatPaisePlain(a.allocatedAmountPaise)}"
                }
            }
            var allocatedSumPaise = 0L
            for (a in allocs) allocatedSumPaise += a.allocatedAmountPaise
            sb.append(dateDisplay).append(',')
                .append(amt).append(',')
                .append(escapeCsv(periodsDesc)).append(',')
                .append(MoneyMath.formatPaisePlain(allocatedSumPaise)).append(',')
                .appendLine(escapeCsv(payment.note))
        }
        return sb.toString()
    }

    fun exportMilkCsvFile(context: Context, analytics: ReportAnalytics): File {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = "DoodhDiary_Milk_${analytics.startDate.toIsoString()}_to_${analytics.endDate.toIsoString()}.csv"
        val file = File(exportsDir, fileName)
        file.bufferedWriter().use { writer ->
            writer.write(generateMilkCsvString(analytics.filteredEntries))
        }
        return file
    }

    fun exportPaymentsCsvFile(
        context: Context,
        analytics: ReportAnalytics,
        allocations: List<PaymentAllocation>
    ): File {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = "DoodhDiary_Payments_${analytics.startDate.toIsoString()}_to_${analytics.endDate.toIsoString()}.csv"
        val file = File(exportsDir, fileName)
        file.bufferedWriter().use { writer ->
            writer.write(generatePaymentsCsvString(analytics.relevantPaymentsForStatement, allocations))
        }
        return file
    }

    fun exportPdfStatement(
        context: Context,
        analytics: ReportAnalytics,
        allocations: List<PaymentAllocation>,
        accountEmail: String?
    ): File {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = "DoodhDiary_Statement_${analytics.startDate.toIsoString()}_to_${analytics.endDate.toIsoString()}.pdf"
        val file = File(exportsDir, fileName)

        val pdf = PdfDocument()
        val pageWidth = 595 // A4 points
        val pageHeight = 842
        val margin = 36f

        val forestPaint = Paint().apply { color = Color.parseColor("#143B2B") }
        val creamBgPaint = Paint().apply { color = Color.parseColor("#F3EFE6") }
        val linePaint = Paint().apply {
            color = Color.parseColor("#D8D2C5")
            strokeWidth = 1f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D9E8E0")
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#143B2B")
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181D1A")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A312D")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val pendingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B63E26")
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 0f

        fun newPage() {
            pdf.finishPage(page)
            pageNumber++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            canvas = page.canvas
            y = margin + 12f
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - margin) {
                newPage()
            }
        }

        // Executive Header Banner
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 92f, forestPaint)
        canvas.drawText("DoodhDiary – Smart Dairy Hisab", margin, 38f, titlePaint)
        canvas.drawText(
            "Statement Period: ${analytics.startDate.toDisplayString()} to ${analytics.endDate.toDisplayString()}",
            margin,
            58f,
            subtitlePaint
        )
        if (!accountEmail.isNullOrBlank()) {
            canvas.drawText("Account: $accountEmail  |  Generated: ${DairyDate.today().toDisplayString()}", margin, 74f, subtitlePaint)
        }
        y = 112f

        // Summary Box
        canvas.drawRect(margin, y, pageWidth - margin, y + 78f, creamBgPaint)
        val col1 = margin + 14f
        val col2 = margin + 150f
        val col3 = margin + 286f
        val col4 = margin + 412f

        canvas.drawText("TOTAL MILK", col1, y + 22f, bodyPaint)
        canvas.drawText(MoneyMath.formatLitres(analytics.totalMilkMl), col1, y + 40f, boldPaint)
        canvas.drawText("Avg: ${MoneyMath.formatLitres(analytics.averageMlPerDay)}/day", col1, y + 58f, bodyPaint)

        canvas.drawText("TOTAL EARNINGS", col2, y + 22f, bodyPaint)
        canvas.drawText(MoneyMath.formatRupees(analytics.totalEarningsPaise), col2, y + 40f, boldPaint)
        canvas.drawText("Avg Rate: ${MoneyMath.formatRupees(analytics.weightedAverageRatePaise)}/L", col2, y + 58f, bodyPaint)

        canvas.drawText("ALLOCATED / CASH", col3, y + 22f, bodyPaint)
        canvas.drawText(MoneyMath.formatRupees(analytics.totalAllocatedForRangePaise), col3, y + 40f, boldPaint)
        canvas.drawText("Cash: ${MoneyMath.formatRupees(analytics.totalPaymentsReceivedPaise)}", col3, y + 58f, bodyPaint)

        canvas.drawText("PENDING AMOUNT", col4, y + 22f, bodyPaint)
        canvas.drawText(MoneyMath.formatRupees(analytics.totalOutstandingPaise), col4, y + 40f, pendingPaint)
        if (analytics.totalAdvanceCreditPaise > 0L) {
            canvas.drawText("Advance: ${MoneyMath.formatRupees(analytics.totalAdvanceCreditPaise)}", col4, y + 58f, bodyPaint)
        }

        y += 102f

        // Date-wise Milk Records Table
        canvas.drawText("Date-Wise Milk Records (${analytics.filteredEntries.size})", margin, y, sectionPaint)
        y += 16f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 14f
        canvas.drawText("Date", margin, y, boldPaint)
        canvas.drawText("Quantity", margin + 110f, y, boldPaint)
        canvas.drawText("Rate / L", margin + 200f, y, boldPaint)
        canvas.drawText("Amount", margin + 290f, y, boldPaint)
        canvas.drawText("Notes", margin + 390f, y, boldPaint)
        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 14f

        analytics.filteredEntries.sortedBy { it.date }.forEach { entry ->
            ensureSpace(18f)
            val d = DairyDate.formatIsoDisplay(entry.date)
            canvas.drawText(d, margin, y, bodyPaint)
            canvas.drawText(MoneyMath.formatLitres(entry.quantityMl), margin + 110f, y, bodyPaint)
            canvas.drawText(MoneyMath.formatRupees(entry.ratePaisePerLitre), margin + 200f, y, bodyPaint)
            canvas.drawText(MoneyMath.formatRupees(entry.amountPaise), margin + 290f, y, boldPaint)
            canvas.drawText(entry.notes.take(26), margin + 390f, y, bodyPaint)
            y += 16f
        }

        y += 14f
        ensureSpace(46f)

        // Payment History Table (deduplicated: cash received in range OR allocated to settle range)
        val allocByPayment = allocations.groupBy { it.paymentId }
        val statementPayments = analytics.relevantPaymentsForStatement
        canvas.drawText("Payment History (${statementPayments.size})", margin, y, sectionPaint)
        y += 16f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 14f
        canvas.drawText("Received Date", margin, y, boldPaint)
        canvas.drawText("Amount", margin + 110f, y, boldPaint)
        canvas.drawText("Settled Period(s)", margin + 205f, y, boldPaint)
        canvas.drawText("Note", margin + 415f, y, boldPaint)
        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 14f

        statementPayments.sortedBy { it.paymentDate }.forEach { payment ->
            ensureSpace(18f)
            val d = DairyDate.formatIsoDisplay(payment.paymentDate)
            val allocs = allocByPayment[payment.paymentId].orEmpty()
            val periodLabel = if (allocs.isEmpty()) {
                "Unallocated Advance"
            } else {
                allocs.joinToString(", ") { a ->
                    val s = DairyDate.formatIsoShortDayMonth(a.periodStart)
                    val e = DairyDate.formatIsoShortDayMonth(a.periodEnd)
                    val namePrefix = if (a.periodName.isNotBlank()) "${a.periodName} " else ""
                    "$namePrefix($s–$e)"
                }.take(36)
            }
            canvas.drawText(d, margin, y, bodyPaint)
            canvas.drawText(MoneyMath.formatRupees(payment.amountPaise), margin + 110f, y, boldPaint)
            canvas.drawText(periodLabel, margin + 205f, y, bodyPaint)
            canvas.drawText(payment.note.take(20), margin + 415f, y, bodyPaint)
            y += 16f
        }

        // Final Financial Summary Footer
        y += 16f
        ensureSpace(92f)
        canvas.drawRect(margin, y, pageWidth - margin, y + 80f, creamBgPaint)
        canvas.drawText("Final Financial Summary (${analytics.startDate.toDisplayString()} – ${analytics.endDate.toDisplayString()})", margin + 12f, y + 20f, sectionPaint)
        canvas.drawText(
            "Milk: ${MoneyMath.formatLitres(analytics.totalMilkMl)}  |  Earnings: ${MoneyMath.formatRupees(analytics.totalEarningsPaise)}",
            margin + 12f,
            y + 40f,
            boldPaint
        )
        canvas.drawText(
            "Allocated to Period: ${MoneyMath.formatRupees(analytics.totalAllocatedForRangePaise)}  |  Actual Cash Received: ${MoneyMath.formatRupees(analytics.totalPaymentsReceivedPaise)}",
            margin + 12f,
            y + 56f,
            bodyPaint
        )
        val closingLine = if (analytics.totalAdvanceCreditPaise > 0L) {
            "Advance Credit: ${MoneyMath.formatRupees(analytics.totalAdvanceCreditPaise)}  |  Pending: ₹0.00"
        } else {
            "Pending Balance: ${MoneyMath.formatRupees(analytics.totalOutstandingPaise)}"
        }
        canvas.drawText(closingLine, margin + 12f, y + 72f, pendingPaint)

        pdf.finishPage(page)
        FileOutputStream(file).use { out -> pdf.writeTo(out) }
        pdf.close()
        return file
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n")
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }
}
