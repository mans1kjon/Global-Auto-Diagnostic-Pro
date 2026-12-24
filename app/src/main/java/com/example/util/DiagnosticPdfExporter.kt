package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.domain.model.DiagnosticReport
import com.example.localization.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagnosticPdfExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val CONTENT_WIDTH = (PAGE_WIDTH - 72)

    suspend fun exportAndSharePdf(
        context: Context,
        report: DiagnosticReport,
        strings: AppStrings
    ): File = withContext(Dispatchers.IO) {
        val pdf = PdfDocument()
        val state = PdfRenderState(pdf)

        state.startPage()
        state.drawHeaderBanner(report, strings)

        if (!report.safetyWarning.isNullOrBlank()) {
            state.drawAlertBox(strings.safetyEmergencyTitle, report.safetyWarning)
        }

        state.drawSectionBox(
            title = "${strings.driveabilityTitle}: ${strings.verdictLabel(report.driveabilityVerdict)}",
            body = report.driveabilityReason,
            accentColor = if (report.isRedAlert) Color.rgb(220, 38, 68) else Color.rgb(0, 150, 180)
        )

        if (report.systemSummary.isNotBlank()) {
            state.drawParagraph(strings.systemSummaryTitle, report.systemSummary)
        }

        report.causes.forEachIndexed { idx, cause ->
            state.ensureSpace(140f)
            val header = "${idx + 1}. ${cause.title}  [${cause.probabilityPercent}% • ${strings.urgencyLabel(cause.urgency)} • ${strings.costLabel(cause.costTier)}]"
            state.drawCauseHeader(header, report.isRedAlert)
            state.drawLabelValue(strings.techExplanationLabel, cause.technicalExplanation)
            if (cause.inspectionSteps.isNotEmpty()) {
                state.drawBulletBlock(strings.inspectionStepsLabel, cause.inspectionSteps)
            }
            if (cause.technicalSpecs.isNotEmpty()) {
                state.drawBulletBlock(strings.techNormsLabel, cause.technicalSpecs)
            }
            if (cause.partsList.isNotEmpty()) {
                state.drawBulletBlock(strings.partsListLabel, cause.partsList)
            }
            state.y += 10f
        }

        report.marketImpact?.let { impact ->
            state.ensureSpace(100f)
            state.drawSectionBox(
                title = "${strings.marketCardTitle}: -${impact.depreciationPercentMin}% .. -${impact.depreciationPercentMax}% (${impact.severityLabel})",
                body = impact.negotiationSummary,
                accentColor = Color.rgb(217, 119, 6)
            )
        }

        state.finishPage()

        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val safeName = "${report.vehicle.make}_${report.vehicle.model}_${report.timestamp}"
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(reportsDir, "CyberDiag_$safeName.pdf")
        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${strings.brandTitle} - ${report.vehicle.year} ${report.vehicle.make} ${report.vehicle.model}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, strings.exportPdfBtn).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)

        outFile
    }

    private class PdfRenderState(private val pdf: PdfDocument) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private lateinit var canvas: Canvas
        var y: Float = MARGIN

        private val bgPaint = Paint().apply { color = Color.rgb(12, 18, 28) }
        private val cardPaint = Paint().apply { color = Color.rgb(20, 30, 44) }
        private val borderPaint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.rgb(45, 70, 95)
        }

        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        private val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 229, 255)
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        private val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 229, 255)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 238, 246)
            textSize = 10f
        }

        private val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(165, 185, 205)
            textSize = 9.5f
        }

        fun startPage() {
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            currentPage = pdf.startPage(pageInfo)
            canvas = currentPage!!.canvas
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)
            y = MARGIN
        }

        fun finishPage() {
            currentPage?.let { pdf.finishPage(it) }
            currentPage = null
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > PAGE_HEIGHT - MARGIN) {
                finishPage()
                startPage()
            }
        }

        fun drawHeaderBanner(report: DiagnosticReport, strings: AppStrings) {
            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 78f)
            canvas.drawRoundRect(rect, 8f, 8f, cardPaint)
            borderPaint.color = if (report.isRedAlert) Color.rgb(255, 42, 75) else Color.rgb(0, 229, 255)
            canvas.drawRoundRect(rect, 8f, 8f, borderPaint)

            subtitlePaint.color = if (report.isRedAlert) Color.rgb(255, 90, 115) else Color.rgb(0, 229, 255)
            canvas.drawText("${strings.brandTitle} // ${strings.brandSubtitle}", MARGIN + 14f, y + 22f, subtitlePaint)

            val v = report.vehicle
            val vehicleLine = "${v.year} ${v.make} ${v.model} • ${strings.engineLabel(v.engineType)} ${v.displacement}".trim()
            canvas.drawText(vehicleLine, MARGIN + 14f, y + 44f, titlePaint)

            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(report.timestamp))
            val meta = buildString {
                if (v.obdCode.isNotBlank()) append("OBD-II: ${v.obdCode}  |  ")
                append("${strings.urgencyLabel(report.overallUrgency)}  |  $dateStr")
            }
            canvas.drawText(meta, MARGIN + 14f, y + 64f, mutedPaint)
            y += 92f
        }

        fun drawAlertBox(title: String, body: String) {
            drawSectionBox(title, body, Color.rgb(255, 42, 75))
        }

        fun drawSectionBox(title: String, body: String, accentColor: Int) {
            val layout = buildStaticLayout(body, bodyPaint, CONTENT_WIDTH - 24)
            val boxHeight = 30f + layout.height + 14f
            ensureSpace(boxHeight + 8f)

            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxHeight)
            canvas.drawRoundRect(rect, 6f, 6f, cardPaint)
            borderPaint.color = accentColor
            canvas.drawRoundRect(rect, 6f, 6f, borderPaint)

            headingPaint.color = accentColor
            canvas.drawText(title, MARGIN + 12f, y + 20f, headingPaint)

            canvas.save()
            canvas.translate(MARGIN + 12f, y + 28f)
            layout.draw(canvas)
            canvas.restore()
            y += boxHeight + 12f
        }

        fun drawParagraph(title: String, body: String) {
            val layout = buildStaticLayout(body, bodyPaint, CONTENT_WIDTH)
            ensureSpace(24f + layout.height)
            headingPaint.color = Color.rgb(0, 229, 255)
            canvas.drawText(title, MARGIN, y + 12f, headingPaint)
            y += 18f
            canvas.save()
            canvas.translate(MARGIN, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + 12f
        }

        fun drawCauseHeader(header: String, isRedAlert: Boolean) {
            val layout = buildStaticLayout(header, titlePaint, CONTENT_WIDTH - 16)
            ensureSpace(layout.height + 20f)
            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + layout.height + 14f)
            canvas.drawRoundRect(rect, 5f, 5f, cardPaint)
            borderPaint.color = if (isRedAlert) Color.rgb(255, 42, 75) else Color.rgb(0, 229, 255)
            canvas.drawRoundRect(rect, 5f, 5f, borderPaint)
            canvas.save()
            canvas.translate(MARGIN + 8f, y + 7f)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + 22f
        }

        fun drawLabelValue(label: String, value: String) {
            val layout = buildStaticLayout(value, bodyPaint, CONTENT_WIDTH)
            ensureSpace(18f + layout.height)
            headingPaint.color = Color.rgb(159, 178, 198)
            canvas.drawText(label, MARGIN, y + 11f, headingPaint)
            y += 16f
            canvas.save()
            canvas.translate(MARGIN, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + 8f
        }

        fun drawBulletBlock(label: String, items: List<String>) {
            ensureSpace(32f)
            headingPaint.color = Color.rgb(159, 178, 198)
            canvas.drawText(label, MARGIN, y + 11f, headingPaint)
            y += 16f
            items.forEach { item ->
                val layout = buildStaticLayout("• $item", bodyPaint, CONTENT_WIDTH - 10)
                ensureSpace(layout.height + 4f)
                canvas.save()
                canvas.translate(MARGIN + 8f, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 4f
            }
            y += 6f
        }

        private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.05f)
                .build()
    }
}
