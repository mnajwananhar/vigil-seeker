package com.vigilseeker.app.util

import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.data.ExitTriggerKind
import java.util.Locale
import kotlin.math.abs

/**
 * Pure, deterministic Self-Custody Exit Plan evaluation engine shared by
 * VigilViewModel (live foreground ticks), AlertMonitorWorker (background WorkManager),
 * and JVM unit tests.
 *
 * Priority: Rug Guard (emergency liquidity drain or critical risk) -> Stop Loss -> Take Profit.
 */
object ExitPlanEvaluator {

    data class ExitObservation(
        val priceUsd: Double? = null,
        val liquidityUsd: Double? = null,
        val riskScore: Int? = null,
    )

    data class ExitEvalResult(
        val triggeredKind: ExitTriggerKind? = null,
        val sellPct: Int? = null,
        val pctFromEntry: Double? = null,
        val title: String = "",
        val reason: String = "",
    ) {
        val triggered: Boolean
            get() = triggeredKind != null
    }

    fun evaluate(plan: ExitPlan, obs: ExitObservation): ExitEvalResult {
        val livePrice = obs.priceUsd?.takeIf { it.isFinite() && it > 0.0 }
        val pctFromEntry = if (livePrice != null && plan.entryPriceUsd > 0.0) {
            ((livePrice - plan.entryPriceUsd) / plan.entryPriceUsd) * 100.0
        } else {
            null
        }

        // 1. Highest priority: Rug Guard (liquidity drain or critical security flip -> 100% emergency exit)
        val rugDropThreshold = plan.rugLiquidityDropPct
        if (rugDropThreshold != null && rugDropThreshold > 0.0) {
            val risk = obs.riskScore
            if (risk != null && risk >= 85) {
                return ExitEvalResult(
                    triggeredKind = ExitTriggerKind.RUG_GUARD,
                    sellPct = 100,
                    pctFromEntry = pctFromEntry,
                    title = "Rug Guard: ${plan.symbol} flagged critical",
                    reason = "${plan.symbol} triggered critical safety warnings ($risk/100). Tap Sell 100% to exit to SOL in your wallet.",
                )
            }
            val liq = obs.liquidityUsd?.takeIf { it.isFinite() && it >= 0.0 }
            if (liq != null && plan.baselineLiquidityUsd > 0.0) {
                val dropPct = ((plan.baselineLiquidityUsd - liq) / plan.baselineLiquidityUsd) * 100.0
                if (dropPct >= rugDropThreshold) {
                    return ExitEvalResult(
                        triggeredKind = ExitTriggerKind.RUG_GUARD,
                        sellPct = 100,
                        pctFromEntry = pctFromEntry,
                        title = "Rug Guard: ${plan.symbol} liquidity -${String.format(Locale.US, "%.0f", dropPct)}%",
                        reason = "Pool liquidity fell from ${PriceFormatter.formatCompactUsd(plan.baselineLiquidityUsd)} to ${PriceFormatter.formatCompactUsd(liq)}. Tap to exit to SOL.",
                    )
                }
            }
        }

        // 2. Stop Loss (downside protection -> 100% exit)
        val slPct = plan.stopLossPct
        if (slPct != null && slPct < 0.0 && pctFromEntry != null && pctFromEntry <= slPct) {
            val priceStr = PriceFormatter.formatUsdPrice(livePrice ?: plan.entryPriceUsd)
            return ExitEvalResult(
                triggeredKind = ExitTriggerKind.STOP_LOSS,
                sellPct = 100,
                pctFromEntry = pctFromEntry,
                title = "Stop Loss: ${plan.symbol} ${PriceFormatter.formatSignedPct(pctFromEntry)}",
                reason = "${plan.symbol} dropped to $priceStr (entry ${PriceFormatter.formatUsdPrice(plan.entryPriceUsd)}). Tap to sell 100% to SOL.",
            )
        }

        // 3. Take Profit (lock gains -> configured 50% or 100% exit)
        val tpPct = plan.takeProfitPct
        if (tpPct != null && tpPct > 0.0 && pctFromEntry != null && pctFromEntry >= tpPct) {
            val sellPct = plan.takeProfitSellPct.coerceIn(10, 100)
            val priceStr = PriceFormatter.formatUsdPrice(livePrice ?: plan.entryPriceUsd)
            return ExitEvalResult(
                triggeredKind = ExitTriggerKind.TAKE_PROFIT,
                sellPct = sellPct,
                pctFromEntry = pctFromEntry,
                title = "Take Profit: ${plan.symbol} ${PriceFormatter.formatSignedPct(pctFromEntry)}",
                reason = "${plan.symbol} reached $priceStr (entry ${PriceFormatter.formatUsdPrice(plan.entryPriceUsd)}). Tap to sell $sellPct% to SOL.",
            )
        }

        return ExitEvalResult(pctFromEntry = pctFromEntry)
    }

    fun targetPriceUsd(entryPriceUsd: Double, pct: Double): Double {
        if (!entryPriceUsd.isFinite() || entryPriceUsd <= 0.0) return 0.0
        return (entryPriceUsd * (1.0 + pct / 100.0)).coerceAtLeast(0.0)
    }

    fun compactRulesText(plan: ExitPlan): String {
        val parts = mutableListOf<String>()
        plan.takeProfitPct?.takeIf { it > 0.0 }?.let { tp ->
            val label = if (abs(tp - 100.0) < 0.1) "2x"
            else if (abs(tp - 200.0) < 0.1) "3x"
            else "+${tp.toInt()}%"
            parts += "TP $label (${plan.takeProfitSellPct}%)"
        }
        plan.stopLossPct?.takeIf { it < 0.0 }?.let { sl ->
            parts += "SL ${sl.toInt()}%"
        }
        plan.rugLiquidityDropPct?.takeIf { it > 0.0 }?.let { rug ->
            parts += "Rug -${rug.toInt()}%"
        }
        return parts.joinToString("  ")
    }
}
