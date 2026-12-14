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

        // 2. Stop Loss (downside protection -> 100% exit; exact typed price takes precedence over legacy %)
        val effectiveSlPrice = effectiveStopLossPriceUsd(plan)
        val hitStopLoss = when {
            effectiveSlPrice != null && livePrice != null -> livePrice <= effectiveSlPrice
            plan.stopLossPct != null && plan.stopLossPct < 0.0 && pctFromEntry != null -> pctFromEntry <= plan.stopLossPct
            else -> false
        }
        if (hitStopLoss && livePrice != null) {
            val priceStr = PriceFormatter.formatUsdPrice(livePrice)
            val targetStr = PriceFormatter.formatUsdPrice(effectiveSlPrice ?: livePrice)
            val pctBadge = pctFromEntry?.let { " ${PriceFormatter.formatSignedPct(it)}" }.orEmpty()
            return ExitEvalResult(
                triggeredKind = ExitTriggerKind.STOP_LOSS,
                sellPct = 100,
                pctFromEntry = pctFromEntry,
                title = "Stop Loss: ${plan.symbol}$pctBadge",
                reason = "${plan.symbol} dropped to $priceStr (stop $targetStr). Tap to sell 100% to SOL.",
            )
        }

        // 3. Take Profit (lock gains -> configured sell %; exact typed price takes precedence over legacy %)
        val effectiveTpPrice = effectiveTakeProfitPriceUsd(plan)
        val hitTakeProfit = when {
            effectiveTpPrice != null && livePrice != null -> livePrice >= effectiveTpPrice
            plan.takeProfitPct != null && plan.takeProfitPct > 0.0 && pctFromEntry != null -> pctFromEntry >= plan.takeProfitPct
            else -> false
        }
        if (hitTakeProfit && livePrice != null) {
            val sellPct = plan.takeProfitSellPct.coerceIn(10, 100)
            val priceStr = PriceFormatter.formatUsdPrice(livePrice)
            val targetStr = PriceFormatter.formatUsdPrice(effectiveTpPrice ?: livePrice)
            val pctBadge = pctFromEntry?.let { " ${PriceFormatter.formatSignedPct(it)}" }.orEmpty()
            return ExitEvalResult(
                triggeredKind = ExitTriggerKind.TAKE_PROFIT,
                sellPct = sellPct,
                pctFromEntry = pctFromEntry,
                title = "Take Profit: ${plan.symbol}$pctBadge",
                reason = "${plan.symbol} reached $priceStr (target $targetStr). Tap to sell $sellPct% to SOL.",
            )
        }

        return ExitEvalResult(pctFromEntry = pctFromEntry)
    }

    fun targetPriceUsd(entryPriceUsd: Double, pct: Double): Double {
        if (!entryPriceUsd.isFinite() || entryPriceUsd <= 0.0) return 0.0
        return (entryPriceUsd * (1.0 + pct / 100.0)).coerceAtLeast(0.0)
    }

    fun effectiveTakeProfitPriceUsd(plan: ExitPlan): Double? {
        plan.takeProfitPriceUsd?.takeIf { it.isFinite() && it > 0.0 }?.let { return it }
        val pct = plan.takeProfitPct?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        return targetPriceUsd(plan.entryPriceUsd, pct).takeIf { it > 0.0 }
    }

    fun effectiveStopLossPriceUsd(plan: ExitPlan): Double? {
        plan.stopLossPriceUsd?.takeIf { it.isFinite() && it > 0.0 }?.let { return it }
        val pct = plan.stopLossPct?.takeIf { it.isFinite() && it < 0.0 } ?: return null
        return targetPriceUsd(plan.entryPriceUsd, pct).takeIf { it > 0.0 }
    }

    fun compactRulesText(plan: ExitPlan): String {
        val parts = mutableListOf<String>()
        val tpPrice = effectiveTakeProfitPriceUsd(plan)
        if (tpPrice != null) {
            parts += "TP ${PriceFormatter.formatUsdPrice(tpPrice)} (${plan.takeProfitSellPct}%)"
        }
        val slPrice = effectiveStopLossPriceUsd(plan)
        if (slPrice != null) {
            parts += "SL ${PriceFormatter.formatUsdPrice(slPrice)}"
        }
        plan.rugLiquidityDropPct?.takeIf { it > 0.0 }?.let { rug ->
            parts += "Rug -${rug.toInt()}%"
        }
        return parts.joinToString("  ")
    }
}
