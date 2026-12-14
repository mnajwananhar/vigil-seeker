package com.vigilseeker.app.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.vigilseeker.app.data.WalletHistoryItem
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Generates RFC-4180 compliant wallet transaction CSV statements for accounting & tax export,
 * shared cleanly via Android's native FileProvider (zero storage permissions required).
 */
object CsvStatementExporter {

    private fun escapeCsvCell(raw: String?): String {
        val s = raw.orEmpty()
        val needsQuotes = s.contains(',') || s.contains('"') || s.contains('\n') || s.contains('\r')
        return if (needsQuotes) {
            "\"${s.replace("\"", "\"\"")}\""
        } else {
            s
        }
    }

    fun formatHistoryCsv(
        walletAddress: String,
        cluster: String,
        items: List<WalletHistoryItem>,
    ): String {
        val sb = StringBuilder()
        sb.append("timestamp_utc,kind,title,primary_delta,primary_symbol,usd_value,secondary_delta,secondary_symbol,protocol,fee_sol,status,counterparty,memo,cluster,wallet,signature,explorer_url\n")
        for (item in items) {
            val isoTime = if (item.blockTimeMs > 0L) {
                DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(item.blockTimeMs))
            } else {
                ""
            }
            val clusterParam = if (cluster.equals("devnet", ignoreCase = true)) "?cluster=devnet" else ""
            val resolvedExplorer = item.explorerUrl?.takeIf { it.isNotBlank() }
                ?: "https://solscan.io/tx/${item.signature}$clusterParam"
            val cells = listOf(
                isoTime,
                item.kind.name,
                item.title,
                String.format(Locale.US, "%.8f", item.primaryDelta).trimEnd('0').trimEnd('.'),
                item.primarySymbol,
                item.primaryUsdValue?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(),
                item.secondaryDelta?.let { String.format(Locale.US, "%.8f", it).trimEnd('0').trimEnd('.') }.orEmpty(),
                item.secondarySymbol.orEmpty(),
                item.protocol.orEmpty(),
                String.format(Locale.US, "%.6f", item.feeSol),
                item.status,
                item.counterparty.orEmpty(),
                item.memo.orEmpty(),
                cluster,
                walletAddress,
                item.signature,
                resolvedExplorer,
            )
            sb.append(cells.joinToString(",") { escapeCsvCell(it) }).append('\n')
        }
        return sb.toString()
    }

    fun shareWalletHistoryCsv(
        context: Context,
        walletAddress: String,
        cluster: String,
        items: List<WalletHistoryItem>,
    ): Boolean {
        if (items.isEmpty()) return false
        return runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val dateSlug = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC).format(Instant.now())
            val shortAddr = walletAddress.take(6)
            val csvFile = File(exportDir, "vigil_statement_${shortAddr}_$dateSlug.csv")
            csvFile.writeText(formatHistoryCsv(walletAddress, cluster, items), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                csvFile,
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "VIGIL Solana Wallet Statement ($shortAddr)")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Export CSV statement"))
            true
        }.getOrDefault(false)
    }
}
