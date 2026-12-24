package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.domain.model.DiagnosticReport
import com.example.localization.AppStrings

object ShareHelper {
    private const val TAG = "ShareHelper"

    fun openYoutubeSearch(context: Context, query: String) {
        val encoded = Uri.encode(query.trim())
        val url = "https://www.youtube.com/results?search_query=$encoded"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure { e ->
            Log.e(TAG, "Failed to open YouTube search", e)
        }
    }

    fun openWebUrl(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure { e ->
            Log.e(TAG, "Failed to open URL: $url", e)
        }
    }

    fun shareToWhatsApp(
        context: Context,
        report: DiagnosticReport,
        strings: AppStrings,
        onFallbackChooser: () -> Unit
    ) {
        val summaryText = buildWhatsAppSummary(report, strings)

        val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage("com.whatsapp")
            putExtra(Intent.EXTRA_TEXT, summaryText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val resolved = whatsappIntent.resolveActivity(context.packageManager)
        if (resolved != null) {
            context.startActivity(whatsappIntent)
        } else {
            onFallbackChooser()
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, summaryText)
                },
                strings.sendWhatsappBtn
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    private fun buildWhatsAppSummary(report: DiagnosticReport, strings: AppStrings): String {
        val v = report.vehicle
        return buildString {
            appendLine("*${strings.brandTitle} — ${strings.brandSubtitle}*")
            appendLine("${v.year} ${v.make} ${v.model} (${strings.engineLabel(v.engineType)} ${v.displacement})")
            if (v.obdCode.isNotBlank()) {
                appendLine("OBD-II: ${v.obdCode}")
            }
            appendLine("${strings.systemSummaryTitle}: ${report.systemSummary}")
            appendLine("${strings.driveabilityTitle}: ${strings.verdictLabel(report.driveabilityVerdict)}")
            if (!report.safetyWarning.isNullOrBlank()) {
                appendLine("⚠ ${strings.safetyEmergencyTitle}: ${report.safetyWarning}")
            }
            appendLine()
            appendLine("*${strings.causesHeader}:*")
            report.causes.forEachIndexed { idx, cause ->
                appendLine("${idx + 1}. ${cause.title} (${cause.probabilityPercent}% • ${strings.urgencyLabel(cause.urgency)} • ${strings.costLabel(cause.costTier)})")
                if (cause.partsList.isNotEmpty()) {
                    appendLine("   ${strings.partsListLabel}: ${cause.partsList.joinToString(", ")}")
                }
            }
            report.marketImpact?.let { impact ->
                appendLine()
                appendLine("*${strings.marketCardTitle}:* -${impact.depreciationPercentMin}%..-${impact.depreciationPercentMax}% (${impact.severityLabel})")
                appendLine(impact.negotiationSummary)
            }
        }
    }
}
