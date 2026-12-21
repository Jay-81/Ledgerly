package com.ledgerly.android.core.reports

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.ledgerly.android.core.localization.Formatters
import com.ledgerly.android.domain.model.FinancialReport
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.TransactionType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class PdfReportLabels(
    val brandTitle: String,
    val documentTitle: String,
    val periodPrefix: String,
    val dateRangePrefix: String,
    val generatedPrefix: String,
    val summaryTitle: String,
    val moneyReceivedLabel: String,
    val moneySpentLabel: String,
    val differenceLabel: String,
    val totalEntriesLabel: String,
    val ledgerDisclaimer: String,
    val registerTitle: String,
    val colDate: String,
    val colTime: String,
    val colName: String,
    val colReason: String,
    val colDirection: String,
    val colMethod: String,
    val colAmount: String,
    val directionCashIn: String,
    val directionCashOut: String,
    val modeCash: String,
    val modeUpi: String,
    val modeBank: String,
    val noEntriesText: String,
    val pagePrefix: String
)

/**
 * Generates printable, multi-page A4 landscape (842 x 595 pt) merchant statements offline
 * using [PdfDocument] and [StaticLayout] so all six scripts shape and wrap cleanly.
 */
@Singleton
class PdfReportGenerator @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun generateAndGetUri(report: FinancialReport, labels: PdfReportLabels): Uri {
        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        reportsDir.listFiles()?.forEach { it.delete() }

        val file = File(reportsDir, "Ledgerly_Statement_${System.currentTimeMillis()}.pdf")
        val document = PdfDocument()

        try {
            // Genuine A4 Landscape (842 x 595 pt)
            val pageWidth = 842
            val pageHeight = 595
            val margin = 36f
            val contentWidth = (pageWidth - margin * 2).roundToInt() // 770 pt
            val footerY = pageHeight - 24f

            val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(22, 78, 99)
                textSize = 23f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val periodPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(27, 29, 31)
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(22, 78, 99)
                textSize = 14.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val summaryLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(70, 74, 82)
                textSize = 11.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val summaryValueNeutralPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(20, 22, 24)
                textSize = 16f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val summaryValueIncomePaint = TextPaint(summaryValueNeutralPaint).apply {
                color = Color.rgb(11, 110, 79)
            }
            val summaryValueExpensePaint = TextPaint(summaryValueNeutralPaint).apply {
                color = Color.rgb(185, 28, 28)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(20, 22, 24)
                textSize = 11.5f
                typeface = Typeface.DEFAULT
            }
            val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(20, 22, 24)
                textSize = 11.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subtlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(80, 84, 92)
                textSize = 10.5f
            }
            val incomePaint = TextPaint(boldBodyPaint).apply { color = Color.rgb(11, 110, 79) }
            val expensePaint = TextPaint(boldBodyPaint).apply { color = Color.rgb(185, 28, 28) }
            val linePaint = Paint().apply {
                color = Color.rgb(205, 200, 190)
                strokeWidth = 1f
            }
            val headerBgPaint = Paint().apply {
                color = Color.rgb(236, 232, 223)
            }
            val zebraBgPaint = Paint().apply {
                color = Color.rgb(250, 248, 245)
            }
            val cardBorderPaint = Paint().apply {
                color = Color.rgb(210, 205, 195)
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }

            // 7 columns summing to 770 pt
            val colWidths = intArrayOf(78, 72, 150, 184, 86, 74, 126)
            val colOffsets = FloatArray(colWidths.size).also { offsets ->
                var acc = margin
                for (i in colWidths.indices) {
                    offsets[i] = acc
                    acc += colWidths[i]
                }
            }

            var pageNumber = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = page.canvas
            var y = margin

            fun drawFooter() {
                canvas.drawLine(margin, footerY - 14f, pageWidth - margin, footerY - 14f, linePaint)
                drawLayout(canvas, buildLayout("${labels.pagePrefix} $pageNumber", subtlePaint, contentWidth), margin, footerY - 10f)
            }

            fun startNewPage() {
                drawFooter()
                document.finishPage(page)
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = margin
            }

            fun drawTableHeader() {
                val titleLayout = buildLayout(labels.registerTitle, sectionPaint, contentWidth)
                drawLayout(canvas, titleLayout, margin, y)
                y += titleLayout.height + 8f

                val headers = listOf(
                    labels.colDate,
                    labels.colTime,
                    labels.colName,
                    labels.colReason,
                    labels.colDirection,
                    labels.colMethod,
                    labels.colAmount
                )
                val headerLayouts = headers.mapIndexed { i, text ->
                    val align = if (i == 6) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                    buildLayout(text, boldBodyPaint, colWidths[i] - 10, align)
                }
                val rowHeight = maxOf(headerLayouts.maxOf { it.height } + 16, 30).toFloat()
                canvas.drawRect(margin, y, pageWidth - margin, y + rowHeight, headerBgPaint)
                canvas.drawRect(margin, y, pageWidth - margin, y + rowHeight, cardBorderPaint)
                for (i in headerLayouts.indices) {
                    drawLayout(canvas, headerLayouts[i], colOffsets[i] + 5f, y + 8f)
                }
                y += rowHeight + 2f
            }

            // 1. Report Header
            val brandLayout = buildLayout("${labels.brandTitle} — ${labels.documentTitle}", brandPaint, contentWidth)
            drawLayout(canvas, brandLayout, margin, y)
            y += brandLayout.height + 8f

            val periodLine = "${labels.periodPrefix}: ${report.period.label}   |   " +
                "${labels.dateRangePrefix}: ${report.period.startDateText} – ${report.period.endDateText}"
            val periodLayout = buildLayout(periodLine, periodPaint, contentWidth)
            drawLayout(canvas, periodLayout, margin, y)
            y += periodLayout.height + 4f

            val generatedAt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
            val genLayout = buildLayout("${labels.generatedPrefix}: $generatedAt", subtlePaint, contentWidth)
            drawLayout(canvas, genLayout, margin, y)
            y += genLayout.height + 10f

            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 14f

            // 2. Simple Financial Summary Cards (4 spacious boxes across full width)
            val summaryTitleLayout = buildLayout(labels.summaryTitle, sectionPaint, contentWidth)
            drawLayout(canvas, summaryTitleLayout, margin, y)
            y += summaryTitleLayout.height + 8f

            val boxGap = 12f
            val boxWidth = ((contentWidth - boxGap * 3) / 4f).roundToInt()
            val summaryEntries = listOf(
                Triple(
                    labels.moneyReceivedLabel,
                    "+ ${Formatters.formatPaiseToInr(report.totalCreditPaise)}",
                    summaryValueIncomePaint
                ),
                Triple(
                    labels.moneySpentLabel,
                    "- ${Formatters.formatPaiseToInr(report.totalDebitPaise)}",
                    summaryValueExpensePaint
                ),
                Triple(
                    labels.differenceLabel,
                    Formatters.formatPaiseToInr(report.netBalancePaise),
                    if (report.netBalancePaise < 0) summaryValueExpensePaint else summaryValueIncomePaint
                ),
                Triple(
                    labels.totalEntriesLabel,
                    report.transactionCount.toString(),
                    summaryValueNeutralPaint
                )
            )
            val labelLayouts = summaryEntries.map { (lbl, _, _) ->
                buildLayout(lbl, summaryLabelPaint, boxWidth - 20)
            }
            val valueLayouts = summaryEntries.map { (_, valStr, paint) ->
                buildLayout(valStr, paint, boxWidth - 20)
            }
            val boxHeight = (0..3).maxOf { i ->
                labelLayouts[i].height + valueLayouts[i].height + 26
            }.toFloat()

            for (i in 0..3) {
                val boxX = margin + i * (boxWidth + boxGap)
                canvas.drawRect(boxX, y, boxX + boxWidth, y + boxHeight, zebraBgPaint)
                canvas.drawRect(boxX, y, boxX + boxWidth, y + boxHeight, cardBorderPaint)
                drawLayout(canvas, labelLayouts[i], boxX + 10f, y + 10f)
                drawLayout(canvas, valueLayouts[i], boxX + 10f, y + 16f + labelLayouts[i].height)
            }
            y += boxHeight + 8f

            val disclaimerLayout = buildLayout(labels.ledgerDisclaimer, subtlePaint, contentWidth)
            drawLayout(canvas, disclaimerLayout, margin, y)
            y += disclaimerLayout.height + 16f

            // 3. Detailed Chronological Transaction Register
            drawTableHeader()

            val chronological = report.transactions.sortedBy { it.timestamp }
            if (chronological.isEmpty()) {
                val emptyLayout = buildLayout(labels.noEntriesText, bodyPaint, contentWidth)
                drawLayout(canvas, emptyLayout, margin, y + 10f)
            } else {
                val dateFmt = SimpleDateFormat("dd MMM yy", Locale.getDefault())
                val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())

                chronological.forEachIndexed { index, tx ->
                    val dateObj = Date(tx.timestamp)
                    val dateStr = dateFmt.format(dateObj)
                    val timeStr = timeFmt.format(dateObj)
                    val nameStr = tx.partyName.trim().ifEmpty { "—" }
                    val reasonStr = tx.note.trim().ifEmpty { "—" }
                    val isCredit = tx.type == TransactionType.CREDIT
                    val dirStr = if (isCredit) labels.directionCashIn else labels.directionCashOut
                    val methodStr = when (tx.paymentMode) {
                        PaymentMode.CASH -> labels.modeCash
                        PaymentMode.UPI -> labels.modeUpi
                        PaymentMode.BANK -> labels.modeBank
                    }
                    val amtStr = (if (isCredit) "+ " else "- ") + Formatters.formatPaiseToInr(tx.amountInPaise)
                    val amtPaint = if (isCredit) incomePaint else expensePaint

                    val cellLayouts = listOf(
                        buildLayout(dateStr, bodyPaint, colWidths[0] - 10),
                        buildLayout(timeStr, bodyPaint, colWidths[1] - 10),
                        buildLayout(nameStr, bodyPaint, colWidths[2] - 10),
                        buildLayout(reasonStr, bodyPaint, colWidths[3] - 10),
                        buildLayout(dirStr, amtPaint, colWidths[4] - 10),
                        buildLayout(methodStr, bodyPaint, colWidths[5] - 10),
                        buildLayout(amtStr, amtPaint, colWidths[6] - 10, Layout.Alignment.ALIGN_OPPOSITE)
                    )
                    val rowHeight = maxOf(cellLayouts.maxOf { it.height } + 16, 32).toFloat()

                    if (y + rowHeight > footerY - 20f) {
                        startNewPage()
                        drawTableHeader()
                    }

                    if (index % 2 == 1) {
                        canvas.drawRect(margin, y, pageWidth - margin, y + rowHeight, zebraBgPaint)
                    }

                    for (i in cellLayouts.indices) {
                        drawLayout(canvas, cellLayouts[i], colOffsets[i] + 5f, y + 8f)
                    }
                    y += rowHeight
                    canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                }
            }

            drawFooter()
            document.finishPage(page)

            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
        } finally {
            document.close()
        }

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    private fun buildLayout(
        text: String,
        paint: TextPaint,
        widthPx: Int,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout {
        val safeWidth = widthPx.coerceAtLeast(1)
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, safeWidth)
            .setAlignment(alignment)
            .setLineSpacing(0f, 1.2f)
            .setIncludePad(false)
            .build()
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
}
