package com.vigilseeker.app

import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedSafetyVerdict
import com.vigilseeker.app.data.WatchedTokenSafety
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletCursor
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.util.WalletWatchEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletWatchEvaluatorTest {

    private val whaleAddr = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
    private val bonkMint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
    private val solMint = "So11111111111111111111111111111111111111112"

    private fun sampleEvent(
        sig: String,
        tsMs: Long,
        kind: WatchedActionKind = WatchedActionKind.BUY,
        mint: String = bonkMint,
        symbol: String = "BONK",
        usdValue: Double = 450.0,
        verdict: WatchedSafetyVerdict = WatchedSafetyVerdict.CLEAR,
        allowQuickBuy: Boolean = true,
    ) = WatchedWalletEvent(
        id = "${whaleAddr}_$sig",
        signature = sig,
        blockTimeMs = tsMs,
        walletAddress = whaleAddr,
        walletLabel = "Whale #1",
        isOwnWallet = false,
        actionKind = kind,
        headline = if (kind == WatchedActionKind.BUY) "Bought $symbol" else "Sent $symbol",
        detailLine = "3.00 SOL to 18.5M $symbol on Jupiter",
        targetMint = mint,
        targetSymbol = symbol,
        targetImageUrl = null,
        targetAmount = 18_500_000.0,
        quoteMint = solMint,
        quoteSymbol = "SOL",
        quoteAmount = 3.0,
        usdValue = usdValue,
        protocol = "Jupiter",
        counterparty = null,
        explorerUrl = "https://solscan.io/tx/$sig",
        safety = if (mint == solMint) null else WatchedTokenSafety(
            mint = mint,
            symbol = symbol,
            verdict = verdict,
            riskLevel = if (verdict == WatchedSafetyVerdict.CLEAR) RiskLevel.LOW else RiskLevel.CRITICAL,
            riskScore = if (verdict == WatchedSafetyVerdict.CLEAR) 10 else 92,
            liquidityUsd = if (verdict == WatchedSafetyVerdict.CLEAR) 12_000_000.0 else 3_000.0,
            marketCapUsd = 900_000_000.0,
            canSell = verdict == WatchedSafetyVerdict.CLEAR,
            roundTripLossPct = if (verdict == WatchedSafetyVerdict.CLEAR) 0.4 else 100.0,
            summary = if (verdict == WatchedSafetyVerdict.CLEAR) "Clear, 0.4% exit cost, Liq $12.0M" else "Sell route blocked or extreme exit tax",
        ),
        allowQuickBuy = allowQuickBuy,
    )

    @Test
    fun `first sync seeds baseline cursor without firing historical notification spam`() {
        val unseeded = WatchedWallet(
            id = "w1",
            address = whaleAddr,
            label = "Whale #1",
            baselineSeeded = false,
            createdAtMs = 1_000L,
        )
        val oldEv = sampleEvent(sig = "sig_old", tsMs = 5_000L)
        val cursor = WatchedWalletCursor(whaleAddr, "sig_old", 5_000L, 1)

        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(unseeded),
            cursors = listOf(cursor),
            events = listOf(oldEv),
        )
        assertEquals(0, outcome.notifications.size)
        assertTrue(outcome.updatedWallets.first().baselineSeeded)
        assertEquals("sig_old", outcome.updatedWallets.first().lastNotifiedSignature)
        assertEquals(5_000L, outcome.updatedWallets.first().lastNotifiedBlockTimeMs)
    }

    @Test
    fun `seeded wallet fires notification on newer BUY and blocks quick buy on HONEYPOT`() {
        val seeded = WatchedWallet(
            id = "w1",
            address = whaleAddr,
            label = "Whale #1",
            mode = WalletWatchMode.SWAPS_ONLY,
            notifyEnabled = true,
            baselineSeeded = true,
            lastNotifiedSignature = "sig_old",
            lastNotifiedBlockTimeMs = 5_000L,
        )
        val clearBuy = sampleEvent(sig = "sig_clear", tsMs = 9_000L, verdict = WatchedSafetyVerdict.CLEAR, allowQuickBuy = true)
        val trapBuy = sampleEvent(sig = "sig_trap", tsMs = 8_000L, symbol = "TRAP", verdict = WatchedSafetyVerdict.HONEYPOT, allowQuickBuy = true)

        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(seeded),
            cursors = listOf(WatchedWalletCursor(whaleAddr, "sig_clear", 9_000L, 2)),
            events = listOf(clearBuy, trapBuy),
        )
        assertEquals(2, outcome.notifications.size)
        val first = outcome.notifications[0]
        val second = outcome.notifications[1]
        assertTrue(first.title.contains("Whale #1 bought BONK"))
        assertTrue(first.allowQuickBuy)
        assertTrue(second.title.contains("Whale #1 bought TRAP"))
        assertFalse(second.allowQuickBuy)
    }

    @Test
    fun `own wallet outgoing transfer triggers urgent outflow emergency alert`() {
        val ownSeeded = WatchedWallet(
            id = "w_own",
            address = whaleAddr,
            label = "My wallet",
            mode = WalletWatchMode.ALL_MOVES,
            isOwnWallet = true,
            notifyEnabled = true,
            baselineSeeded = true,
            lastNotifiedSignature = "sig_1",
            lastNotifiedBlockTimeMs = 1_000L,
        )
        val outflow = sampleEvent(
            sig = "sig_2",
            tsMs = 4_000L,
            kind = WatchedActionKind.OUTFLOW,
            mint = solMint,
            symbol = "SOL",
            usdValue = 720.0,
            allowQuickBuy = false,
        )

        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(ownSeeded),
            cursors = listOf(WatchedWalletCursor(whaleAddr, "sig_2", 4_000L, 1)),
            events = listOf(outflow),
            connectedWalletAddress = whaleAddr,
        )
        assertEquals(1, outcome.notifications.size)
        val notif = outcome.notifications.first()
        assertTrue(notif.isOwnOutflowEmergency)
        assertFalse(notif.allowQuickBuy)
        assertTrue(notif.title.startsWith("Wallet outflow:"))
    }

    @Test
    fun `caps notifications to 2 per cycle and summarizes extra moves`() {
        val seeded = WatchedWallet(
            id = "w1",
            address = whaleAddr,
            label = "Whale #1",
            notifyEnabled = true,
            baselineSeeded = true,
            lastNotifiedSignature = "sig_0",
            lastNotifiedBlockTimeMs = 1_000L,
        )
        val events = listOf(
            sampleEvent("sig_4", 5_000L),
            sampleEvent("sig_3", 4_000L),
            sampleEvent("sig_2", 3_000L),
            sampleEvent("sig_1", 2_000L),
        )
        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(seeded),
            cursors = listOf(WatchedWalletCursor(whaleAddr, "sig_4", 5_000L, 4)),
            events = events,
        )
        assertEquals(2, outcome.notifications.size)
        assertTrue(outcome.notifications[1].body.contains("(+2 more moves)"))
    }

    @Test
    fun `muted external wallet updates cursor quietly without firing notification spam`() {
        val mutedTrader = WatchedWallet(
            id = "w_muted",
            address = whaleAddr,
            label = "Trader 1",
            active = true,
            notifyEnabled = false,
            baselineSeeded = true,
            lastNotifiedSignature = "sig_old",
            lastNotifiedBlockTimeMs = 1_000L,
        )
        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(mutedTrader),
            cursors = listOf(WatchedWalletCursor(whaleAddr, "sig_new", 9_000L, 2)),
            events = listOf(sampleEvent("sig_new", 9_000L)),
        )
        assertEquals(0, outcome.notifications.size)
        assertEquals("sig_new", outcome.updatedWallets.first().lastNotifiedSignature)
        assertEquals(9_000L, outcome.updatedWallets.first().lastNotifiedBlockTimeMs)
    }
}
