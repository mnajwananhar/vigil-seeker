package com.vigilseeker.app.util

import com.vigilseeker.app.data.DisplayCurrency
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Production financial formatting grounded in DexScreener / OKX / Wise / Revolut standards:
 * - Subscript memecoin zeros ($0.0₅190) so micro-cap prices never truncate or confuse
 * - Locale-correct fiat formatting (Rp 156.500 with zero decimals, ¥150, $57.90, €52.40)
 * - Local device timezone & human relative timestamps (never raw UTC strings)
 */
object PriceFormatter {
    const val MASKED_BALANCE = "••••••"
    const val MASKED_SHORT = "••••"

    private val SUBSCRIPT_DIGITS = charArrayOf('₀', '₁', '₂', '₃', '₄', '₅', '₆', '₇', '₈', '₉')

    private fun toSubscript(n: Int): String =
        n.toString().map { ch ->
            val idx = ch - '0'
            if (idx in 0..9) SUBSCRIPT_DIGITS[idx] else ch
        }.joinToString("")

    private fun formatSubCentWithPrefix(prefix: String, value: Double): String {
        val plain = BigDecimal.valueOf(value)
            .setScale(12, RoundingMode.HALF_UP)
            .toPlainString()
        val dotIdx = plain.indexOf('.')
        if (dotIdx < 0) return "${prefix}0"
        val frac = plain.substring(dotIdx + 1)
        var leadingZeros = 0
        while (leadingZeros < frac.length && frac[leadingZeros] == '0') {
            leadingZeros++
        }
        val sig = frac.drop(leadingZeros).take(4).trimEnd('0').ifEmpty { "0" }
        return if (leadingZeros >= 4) {
            "${prefix}0.0${toSubscript(leadingZeros)}$sig"
        } else {
            "${prefix}0.${frac.take(leadingZeros + 3)}"
        }
    }

    fun formatDisplayPrice(
        usdPrice: Double,
        currency: DisplayCurrency = DisplayCurrency.USD,
        usdToFiatRate: Double = 1.0,
        masked: Boolean = false,
    ): String {
        if (masked) return MASKED_BALANCE
        if (currency == DisplayCurrency.USD) return formatUsdPrice(usdPrice)
        val safeRate = if (usdToFiatRate.isFinite() && usdToFiatRate > 0.0) usdToFiatRate else 1.0
        val value = usdPrice * safeRate
        if (!value.isFinite() || value <= 0.0) {
            return if (currency.zeroDecimal) "${currency.symbol}0" else "${currency.symbol}0.00"
        }
        val p = currency.symbol
        return if (currency.zeroDecimal) {
            when {
                value >= 10.0 -> {
                    val locale = if (currency == DisplayCurrency.IDR) Locale("id", "ID") else Locale.JAPAN
                    "$p${NumberFormat.getIntegerInstance(locale).format(value.toLong())}"
                }
                value >= 0.1 -> String.format(Locale.US, "%s%.2f", p, value)
                value >= 0.001 -> String.format(Locale.US, "%s%.4f", p, value)
                else -> formatSubCentWithPrefix(p, value)
            }
        } else {
            when {
                value >= 1_000.0 -> String.format(Locale.US, "%s%,.2f", p, value)
                value >= 1.0 -> String.format(Locale.US, "%s%.2f", p, value)
                value >= 0.01 -> String.format(Locale.US, "%s%.4f", p, value)
                value >= 0.0001 -> String.format(Locale.US, "%s%.6f", p, value)
                else -> formatSubCentWithPrefix(p, value)
            }
        }
    }

    fun formatCompactDisplay(
        usdValue: Double,
        currency: DisplayCurrency = DisplayCurrency.USD,
        usdToFiatRate: Double = 1.0,
        masked: Boolean = false,
    ): String {
        if (masked) return MASKED_SHORT
        if (currency == DisplayCurrency.USD) return formatCompactUsd(usdValue)
        val safeRate = if (usdToFiatRate.isFinite() && usdToFiatRate > 0.0) usdToFiatRate else 1.0
        val value = usdValue * safeRate
        val p = currency.symbol
        if (!value.isFinite() || value <= 0.0) return "${p}0"
        return when {
            value >= 1_000_000_000_000.0 -> String.format(Locale.US, "%s%.2fT", p, value / 1_000_000_000_000.0)
            value >= 1_000_000_000.0 -> String.format(Locale.US, "%s%.2fB", p, value / 1_000_000_000.0)
            value >= 1_000_000.0 -> String.format(Locale.US, "%s%.2fM", p, value / 1_000_000.0)
            value >= 1_000.0 -> String.format(Locale.US, "%s%.1fK", p, value / 1_000.0)
            currency.zeroDecimal -> String.format(Locale.US, "%s%.0f", p, value)
            else -> String.format(Locale.US, "%s%.2f", p, value)
        }
    }

    fun formatUsdPrice(price: Double): String {
        if (!price.isFinite() || price <= 0.0) return "$0.00"
        return when {
            price >= 1_000.0 -> String.format(Locale.US, "$%,.2f", price)
            price >= 1.0 -> String.format(Locale.US, "$%.2f", price)
            price >= 0.01 -> String.format(Locale.US, "$%.4f", price)
            price >= 0.0001 -> String.format(Locale.US, "$%.6f", price)
            else -> {
                // Subscript notation for memecoin sub-cent prices: e.g. $0.0₅412
                val plain = BigDecimal.valueOf(price)
                    .setScale(12, RoundingMode.HALF_UP)
                    .toPlainString()
                val dotIdx = plain.indexOf('.')
                if (dotIdx < 0) return "$0.00"
                val frac = plain.substring(dotIdx + 1)
                var leadingZeros = 0
                while (leadingZeros < frac.length && frac[leadingZeros] == '0') {
                    leadingZeros++
                }
                val sig = frac.drop(leadingZeros).take(4).trimEnd('0').ifEmpty { "0" }
                if (leadingZeros >= 4) {
                    "$0.0${toSubscript(leadingZeros)}$sig"
                } else {
                    "$0.${frac.take(leadingZeros + 3)}"
                }
            }
        }
    }

    fun formatCompactUsd(value: Double): String {
        if (!value.isFinite() || value <= 0.0) return "$0"
        return when {
            value >= 1_000_000_000.0 -> String.format(Locale.US, "$%.2fB", value / 1_000_000_000.0)
            value >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", value / 1_000_000.0)
            value >= 1_000.0 -> String.format(Locale.US, "$%.1fK", value / 1_000.0)
            value >= 1.0 -> String.format(Locale.US, "$%.0f", value)
            value >= 0.01 -> String.format(Locale.US, "$%.2f", value)
            else -> "<$0.01"
        }
    }

    fun formatFiatAmount(amount: Double, currencyCode: String): String {
        val code = currencyCode.uppercase(Locale.US)
        if (!amount.isFinite()) return formatFiatAmount(0.0, code)
        return when (code) {
            "IDR" -> {
                val nf = NumberFormat.getIntegerInstance(Locale("id", "ID"))
                "Rp ${nf.format(amount.toLong())}"
            }
            "JPY" -> {
                val nf = NumberFormat.getIntegerInstance(Locale.JAPAN)
                "¥${nf.format(amount.toLong())}"
            }
            "EUR" -> String.format(Locale.US, "€%,.2f", amount)
            "GBP" -> String.format(Locale.US, "£%,.2f", amount)
            "SGD" -> String.format(Locale.US, "S$%,.2f", amount)
            else -> String.format(Locale.US, "$%,.2f", amount)
        }
    }

    fun formatSignedPct(pct: Double): String {
        if (!pct.isFinite()) return "0.00%"
        if (pct > 9999.0) return ">+9,999%"
        if (pct < -9999.0) return "<-9,999%"
        val sign = if (pct > 0.005) "+" else if (pct < -0.005) "-" else ""
        return String.format(Locale.US, "%s%.2f%%", sign, abs(pct))
    }

    fun formatTokenQty(amount: Double): String {
        if (!amount.isFinite() || amount <= 0.0) return "0"
        return when {
            amount >= 1_000_000_000_000.0 -> String.format(Locale.US, "%.2fT", amount / 1_000_000_000_000.0)
            amount >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", amount / 1_000_000_000.0)
            amount >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", amount / 1_000_000.0)
            amount >= 1_000.0 -> String.format(Locale.US, "%,.2f", amount)
            amount >= 1.0 -> String.format(Locale.US, "%.4f", amount).trimEnd('0').trimEnd('.')
            else -> String.format(Locale.US, "%.6f", amount).trimEnd('0').trimEnd('.')
        }
    }

    fun formatPoolAge(hours: Double?): String {
        if (hours == null || !hours.isFinite() || hours < 0) return ""
        return when {
            hours < 1.0 -> "${(hours * 60).toInt().coerceAtLeast(1)}m"
            hours < 48.0 -> "${hours.toInt()}h"
            hours < 24.0 * 60 -> "${(hours / 24.0).toInt()}d"
            else -> "${(hours / (24.0 * 30.0)).toInt()}mo"
        }
    }

    fun formatLocalRelativeTime(isoOrEpoch: String, nowMs: Long = System.currentTimeMillis()): String {
        val instant = runCatching { Instant.parse(isoOrEpoch) }.getOrNull() ?: return isoOrEpoch
        val diffSec = Duration.between(instant, Instant.ofEpochMilli(nowMs)).seconds
        return when {
            diffSec < 10 -> "just now"
            diffSec < 60 -> "${diffSec}s ago"
            diffSec < 3600 -> "${diffSec / 60}m ago"
            diffSec < 86_400 -> {
                DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
                    .withZone(ZoneId.systemDefault())
                    .format(instant)
            }
            else -> {
                DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())
                    .withZone(ZoneId.systemDefault())
                    .format(instant)
            }
        }
    }

    fun formatLocalClock(epochMs: Long): String =
        DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(epochMs))

    fun shortAddress(address: String, head: Int = 6, tail: Int = 4): String {
        val clean = address.trim()
        if (clean.length <= head + tail + 2) return clean
        return "${clean.take(head)}...${clean.takeLast(tail)}"
    }
}
