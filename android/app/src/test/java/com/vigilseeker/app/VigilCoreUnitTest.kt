package com.vigilseeker.app

import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.util.AlertEvaluator
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SolanaMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

class VigilCoreUnitTest {

    @Test
    fun solanaMath_exactLamportsAndSplConversions() {
        assertEquals(100_000_000L, SolanaMath.solToLamports(BigDecimal("0.1")))
        assertEquals(1_234_567_890L, SolanaMath.solToLamports("1.23456789"))
        assertEquals(BigDecimal("0.1"), SolanaMath.lamportsToSol(100_000_000L))
        assertEquals(BigInteger("1500000"), SolanaMath.uiToRawUnits(BigDecimal("1.5"), 6))
        assertEquals(BigDecimal("1.5"), SolanaMath.rawUnitsToUi("1500000", 6))
        assertTrue(SolanaMath.isBelowRentExempt(BigDecimal("0.0005")))
        assertFalse(SolanaMath.isBelowRentExempt(BigDecimal("0.001")))
        assertFalse(SolanaMath.hasSufficientSolWithFeeBuffer(0.10, BigDecimal("0.098")))
        assertTrue(SolanaMath.hasSufficientSolWithFeeBuffer(0.10, BigDecimal("0.095")))
        assertTrue(SolanaMath.isValidBase58Address("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"))
        assertFalse(SolanaMath.isValidBase58Address("0x1234567890abcdef"))
    }

    @Test
    fun priceFormatter_subscriptMemecoinsAndLocaleFiat() {
        assertEquals("$57.82", PriceFormatter.formatUsdPrice(57.82))
        assertEquals("$0.0₅19", PriceFormatter.formatUsdPrice(0.0000019))
        assertEquals("$1.84M", PriceFormatter.formatCompactUsd(1_840_000.0))
        assertTrue(PriceFormatter.formatFiatAmount(156_500.0, "IDR").startsWith("Rp "))
        assertFalse(PriceFormatter.formatFiatAmount(156_500.0, "IDR").contains(",00"))
        assertTrue(PriceFormatter.formatFiatAmount(150.0, "JPY").startsWith("¥"))
        assertTrue(PriceFormatter.formatSignedPct(4.25).startsWith("+"))
        assertTrue(PriceFormatter.formatSignedPct(-2.1).startsWith("-"))
    }

    @Test
    fun solanaInputParser_handlesUrlsDomainsAndPayUris() {
        val pump = SolanaInputParser.parse("https://pump.fun/coin/DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263")
        assertTrue(pump is ParsedSolanaTarget.Address)
        assertEquals("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", (pump as ParsedSolanaTarget.Address).base58)

        val dex = SolanaInputParser.parse("Check out https://dexscreener.com/solana/JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN right now")
        assertTrue(dex is ParsedSolanaTarget.Address)
        assertEquals("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", (dex as ParsedSolanaTarget.Address).base58)

        val skr = SolanaInputParser.parse("Send to toly.skr please")
        assertTrue(skr is ParsedSolanaTarget.SkrDomain)
        assertEquals("toly.skr", (skr as ParsedSolanaTarget.SkrDomain).domain)

        val pay = SolanaInputParser.parse("solana:86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY?amount=0.25&memo=Coffee")
        assertTrue(pay is ParsedSolanaTarget.SolanaPayUri)
        val payObj = pay as ParsedSolanaTarget.SolanaPayUri
        assertEquals("86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY", payObj.recipient)
        assertEquals(0.25, payObj.amountSol ?: 0.0, 0.0001)
        assertEquals("Coffee", payObj.memo)

        assertNull(SolanaInputParser.parse("hello world no address here"))
    }

    @Test
    fun alertEvaluator_allConditionsTriggerAccurately() {
        val mint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
        val below = GuardAlert("1", "JUP", mint, GuardCondition.PRICE_BELOW, 0.20)
        assertTrue(AlertEvaluator.evaluate(below, AlertEvaluator.EvaluationObservation(priceUsd = 0.19)).triggered)
        assertFalse(AlertEvaluator.evaluate(below, AlertEvaluator.EvaluationObservation(priceUsd = 0.25)).triggered)

        val above = GuardAlert("2", "JUP", mint, GuardCondition.PRICE_ABOVE, 0.30)
        assertTrue(AlertEvaluator.evaluate(above, AlertEvaluator.EvaluationObservation(priceUsd = 0.31)).triggered)

        val move = GuardAlert("3", "JUP", mint, GuardCondition.PCT_MOVE_24H, 15.0)
        assertTrue(AlertEvaluator.evaluate(move, AlertEvaluator.EvaluationObservation(priceChange24h = -18.4)).triggered)
        assertFalse(AlertEvaluator.evaluate(move, AlertEvaluator.EvaluationObservation(priceChange24h = 5.2)).triggered)

        val liqDrop = GuardAlert("4", "JUP", mint, GuardCondition.LIQUIDITY_DROP, 25.0, baselineLiquidityUsd = 1_000_000.0)
        assertTrue(AlertEvaluator.evaluate(liqDrop, AlertEvaluator.EvaluationObservation(liquidityUsd = 700_000.0)).triggered)
        assertFalse(AlertEvaluator.evaluate(liqDrop, AlertEvaluator.EvaluationObservation(liquidityUsd = 900_000.0)).triggered)

        val sellSpike = GuardAlert("5", "JUP", mint, GuardCondition.WHALE_SELL_SPIKE, 75.0)
        assertTrue(AlertEvaluator.evaluate(sellSpike, AlertEvaluator.EvaluationObservation(buys1h = 10, sells1h = 40)).triggered)
        assertFalse(AlertEvaluator.evaluate(sellSpike, AlertEvaluator.EvaluationObservation(buys1h = 30, sells1h = 10)).triggered)
        assertNotNull(AlertEvaluator.humanConditionSummary("JUP", GuardCondition.LIQUIDITY_DROP, 25.0))
    }
}
