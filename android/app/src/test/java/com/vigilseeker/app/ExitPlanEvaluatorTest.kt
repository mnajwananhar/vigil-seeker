package com.vigilseeker.app

import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.data.ExitTriggerKind
import com.vigilseeker.app.util.ExitPlanEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitPlanEvaluatorTest {

    private fun basePlan() = ExitPlan(
        id = "ep_jup",
        tokenAddress = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
        symbol = "JUP",
        name = "Jupiter",
        entryPriceUsd = 0.50,
        baselineLiquidityUsd = 1_000_000.0,
        takeProfitPct = 100.0,
        takeProfitSellPct = 50,
        stopLossPct = -25.0,
        rugLiquidityDropPct = 30.0,
    )

    @Test
    fun `triggers take profit with configured sell percentage`() {
        val res = ExitPlanEvaluator.evaluate(
            plan = basePlan(),
            obs = ExitPlanEvaluator.ExitObservation(priceUsd = 1.02, liquidityUsd = 980_000.0, riskScore = 10),
        )
        assertTrue(res.triggered)
        assertEquals(ExitTriggerKind.TAKE_PROFIT, res.triggeredKind)
        assertEquals(50, res.sellPct)
        assertTrue(res.title.contains("Take Profit"))
    }

    @Test
    fun `triggers stop loss with 100 percent sell`() {
        val res = ExitPlanEvaluator.evaluate(
            plan = basePlan(),
            obs = ExitPlanEvaluator.ExitObservation(priceUsd = 0.37, liquidityUsd = 900_000.0, riskScore = 15),
        )
        assertTrue(res.triggered)
        assertEquals(ExitTriggerKind.STOP_LOSS, res.triggeredKind)
        assertEquals(100, res.sellPct)
        assertTrue(res.title.contains("Stop Loss"))
    }

    @Test
    fun `rug liquidity drop overrides take profit and forces 100 percent exit`() {
        val res = ExitPlanEvaluator.evaluate(
            plan = basePlan(),
            obs = ExitPlanEvaluator.ExitObservation(priceUsd = 1.10, liquidityUsd = 650_000.0, riskScore = 40),
        )
        assertTrue(res.triggered)
        assertEquals(ExitTriggerKind.RUG_GUARD, res.triggeredKind)
        assertEquals(100, res.sellPct)
        assertTrue(res.title.contains("Rug Guard"))
    }

    @Test
    fun `critical risk score triggers rug guard`() {
        val res = ExitPlanEvaluator.evaluate(
            plan = basePlan(),
            obs = ExitPlanEvaluator.ExitObservation(priceUsd = 0.52, liquidityUsd = 990_000.0, riskScore = 90),
        )
        assertTrue(res.triggered)
        assertEquals(ExitTriggerKind.RUG_GUARD, res.triggeredKind)
        assertEquals(100, res.sellPct)
    }

    @Test
    fun `steady price and healthy liquidity do not trigger`() {
        val res = ExitPlanEvaluator.evaluate(
            plan = basePlan(),
            obs = ExitPlanEvaluator.ExitObservation(priceUsd = 0.62, liquidityUsd = 920_000.0, riskScore = 12),
        )
        assertFalse(res.triggered)
        assertNull(res.triggeredKind)
        assertNull(res.sellPct)
    }

    @Test
    fun `exact custom TP and SL prices trigger accurately without rounding drift`() {
        val customPlan = ExitPlan(
            id = "ep_custom",
            tokenAddress = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            symbol = "JUP",
            name = "Jupiter",
            entryPriceUsd = 0.85,
            baselineLiquidityUsd = 5_000_000.0,
            takeProfitPriceUsd = 1.25,
            takeProfitPct = null,
            takeProfitSellPct = 25,
            stopLossPriceUsd = 0.72,
            stopLossPct = null,
            rugLiquidityDropPct = 30.0,
        )
        assertEquals(1.25, ExitPlanEvaluator.effectiveTakeProfitPriceUsd(customPlan) ?: 0.0, 1e-6)
        assertEquals(0.72, ExitPlanEvaluator.effectiveStopLossPriceUsd(customPlan) ?: 0.0, 1e-6)
        assertTrue(ExitPlanEvaluator.compactRulesText(customPlan).contains("TP \$1.25"))
        assertTrue(ExitPlanEvaluator.compactRulesText(customPlan).contains("SL \$0.72"))

        val tpHit = ExitPlanEvaluator.evaluate(
            customPlan,
            ExitPlanEvaluator.ExitObservation(priceUsd = 1.25, liquidityUsd = 5_000_000.0, riskScore = 5),
        )
        assertTrue(tpHit.triggered)
        assertEquals(ExitTriggerKind.TAKE_PROFIT, tpHit.triggeredKind)
        assertEquals(25, tpHit.sellPct)

        val slHit = ExitPlanEvaluator.evaluate(
            customPlan,
            ExitPlanEvaluator.ExitObservation(priceUsd = 0.72, liquidityUsd = 5_000_000.0, riskScore = 5),
        )
        assertTrue(slHit.triggered)
        assertEquals(ExitTriggerKind.STOP_LOSS, slHit.triggeredKind)
        assertEquals(100, slHit.sellPct)
    }
}
