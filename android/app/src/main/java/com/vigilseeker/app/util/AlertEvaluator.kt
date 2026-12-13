package com.vigilseeker.app.util

import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.PoolRadarItem
import kotlin.math.abs

/**
 * Pure, deterministic alert evaluation engine shared by VigilViewModel,
 * AlertMonitorWorker, and JVM unit tests.
 */
object AlertEvaluator {

    data class EvaluationObservation(
        val priceUsd: Double? = null,
        val priceChange24h: Double? = null,
        val liquidityUsd: Double? = null,
        val buys1h: Int? = null,
        val sells1h: Int? = null,
        val riskScore: Int? = null,
    )

    data class EvaluationResult(
        val triggered: Boolean,
        val observedValue: Double?,
        val humanReason: String,
    )

    fun evaluate(alert: GuardAlert, obs: EvaluationObservation): EvaluationResult {
        return when (alert.condition) {
            GuardCondition.PRICE_BELOW -> {
                val p = obs.priceUsd?.takeIf { it > 0.0 } ?: return EvaluationResult(false, null, "")
                val hit = p <= alert.threshold
                val reason = if (hit) {
                    "${alert.symbol} dropped to ${PriceFormatter.formatUsdPrice(p)} (target ${PriceFormatter.formatUsdPrice(alert.threshold)})"
                } else ""
                EvaluationResult(hit, p, reason)
            }

            GuardCondition.PRICE_ABOVE -> {
                val p = obs.priceUsd?.takeIf { it > 0.0 } ?: return EvaluationResult(false, null, "")
                val hit = p >= alert.threshold
                val reason = if (hit) {
                    "${alert.symbol} reached ${PriceFormatter.formatUsdPrice(p)} (target ${PriceFormatter.formatUsdPrice(alert.threshold)})"
                } else ""
                EvaluationResult(hit, p, reason)
            }

            GuardCondition.PCT_MOVE_24H -> {
                val pct = obs.priceChange24h ?: return EvaluationResult(false, null, "")
                val absMove = abs(pct)
                val hit = absMove >= abs(alert.threshold)
                val dir = if (pct >= 0) "up" else "down"
                val reason = if (hit) {
                    "${alert.symbol} moved $dir ${String.format("%.1f", absMove)}% in 24h"
                } else ""
                EvaluationResult(hit, absMove, reason)
            }

            GuardCondition.LIQUIDITY_DROP -> {
                val liq = obs.liquidityUsd?.takeIf { it >= 0.0 } ?: return EvaluationResult(false, null, "")
                if (alert.baselineLiquidityUsd > 0.0 && alert.threshold in 1.0..99.0) {
                    val dropPct = ((alert.baselineLiquidityUsd - liq) / alert.baselineLiquidityUsd) * 100.0
                    val hit = dropPct >= alert.threshold
                    val reason = if (hit) {
                        "${alert.symbol} liquidity fell ${String.format("%.1f", dropPct)}% to ${PriceFormatter.formatCompactUsd(liq)}"
                    } else ""
                    EvaluationResult(hit, dropPct.coerceAtLeast(0.0), reason)
                } else {
                    // Direct USD floor fallback
                    val hit = liq <= alert.threshold
                    val reason = if (hit) {
                        "${alert.symbol} liquidity fell to ${PriceFormatter.formatCompactUsd(liq)}"
                    } else ""
                    EvaluationResult(hit, liq, reason)
                }
            }

            GuardCondition.WHALE_SELL_SPIKE -> {
                val buys = obs.buys1h ?: return EvaluationResult(false, null, "")
                val sells = obs.sells1h ?: return EvaluationResult(false, null, "")
                val total = buys + sells
                if (total < 6) return EvaluationResult(false, 0.0, "")
                val sellSharePct = (sells.toDouble() / total.toDouble()) * 100.0
                val thresholdPct = alert.threshold.coerceIn(50.0, 99.0)
                val hit = sellSharePct >= thresholdPct
                val reason = if (hit) {
                    "${alert.symbol} heavy sell pressure: ${String.format("%.0f", sellSharePct)}% sells in 1h ($sells sells vs $buys buys)"
                } else ""
                EvaluationResult(hit, sellSharePct, reason)
            }

            GuardCondition.RISK_ABOVE -> {
                val risk = obs.riskScore?.toDouble() ?: return EvaluationResult(false, null, "")
                val hit = risk >= alert.threshold
                val reason = if (hit) {
                    "${alert.symbol} triggered elevated safety warnings (${risk.toInt()}/100)"
                } else ""
                EvaluationResult(hit, risk, reason)
            }
        }
    }

    fun observationFromPool(pool: PoolRadarItem, livePriceUsd: Double? = null): EvaluationObservation {
        return EvaluationObservation(
            priceUsd = livePriceUsd?.takeIf { it > 0.0 } ?: pool.priceUsd,
            priceChange24h = pool.priceChange24h,
            liquidityUsd = pool.liquidityUsd,
            buys1h = pool.buys1h,
            sells1h = pool.sells1h,
            riskScore = pool.riskScore,
        )
    }

    /**
     * Plain-English preview sentence shown live inside SetAlertSheet.
     */
    fun humanConditionSummary(symbol: String, condition: GuardCondition, threshold: Double): String {
        val sym = symbol.uppercase().ifBlank { "TOKEN" }
        return when (condition) {
            GuardCondition.PRICE_BELOW -> "Notify when $sym drops to ${PriceFormatter.formatUsdPrice(threshold)} or lower"
            GuardCondition.PRICE_ABOVE -> "Notify when $sym rises to ${PriceFormatter.formatUsdPrice(threshold)} or higher"
            GuardCondition.PCT_MOVE_24H -> "Notify when $sym moves ${String.format("%.1f", abs(threshold))}% or more in 24h"
            GuardCondition.LIQUIDITY_DROP -> {
                if (threshold in 1.0..99.0) "Notify if $sym pool liquidity drops ${String.format("%.0f", threshold)}%"
                else "Notify if $sym liquidity drops below ${PriceFormatter.formatCompactUsd(threshold)}"
            }
            GuardCondition.WHALE_SELL_SPIKE -> "Notify when $sym 1h sells exceed ${String.format("%.0f", threshold.coerceIn(50.0, 99.0))}% of trades"
            GuardCondition.RISK_ABOVE -> "Notify if $sym safety warnings cross ${threshold.toInt()}/100"
        }
    }
}
