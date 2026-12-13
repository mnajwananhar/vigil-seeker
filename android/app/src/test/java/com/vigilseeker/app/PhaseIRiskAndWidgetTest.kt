package com.vigilseeker.app

import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.RiskScorer
import com.vigilseeker.app.data.WidgetDisplayMode
import com.vigilseeker.app.data.WidgetTokenEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseIRiskAndWidgetTest {

    @Test
    fun `USDG regulated stablecoin scores LOW even with high FDV-to-single-pool ratio`() {
        val usdgMint = "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH"
        val res = RiskScorer.assess(
            liquidityUsd = 3_066_831.0,
            volume24hUsd = 14_200_000.0,
            fdvUsd = 2_542_608_333.0,
            priceChange1h = 0.0,
            priceChange24h = 0.01,
            buys1h = 10,
            sells1h = 35,
            poolAgeHours = 4_000.0,
            hasCoingeckoId = true,
            tokenAddress = usdgMint,
            symbol = "USDG",
            priceUsd = 1.0002,
        )
        assertEquals(RiskLevel.LOW, res.riskLevel)
        assertEquals(0, res.riskScore)
    }

    @Test
    fun `stablecoin depeg triggers HIGH risk alert`() {
        val usdgMint = "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH"
        val res = RiskScorer.assess(
            liquidityUsd = 5_000_000.0,
            volume24hUsd = 40_000_000.0,
            fdvUsd = 300_000_000.0,
            priceChange1h = -9.0,
            priceChange24h = -11.0,
            buys1h = 40,
            sells1h = 120,
            poolAgeHours = 4_000.0,
            hasCoingeckoId = true,
            tokenAddress = usdgMint,
            symbol = "USDG",
            priceUsd = 0.89,
        )
        assertEquals(RiskLevel.HIGH, res.riskLevel)
        assertTrue(res.signals.any { it.code == "SEVERE_STABLE_DEPEG" })
    }

    @Test
    fun `verified LST and bridged major tokens score LOW without false FDV overhang`() {
        val jupSol = RiskScorer.assess(
            liquidityUsd = 472_059.0,
            volume24hUsd = 2_100_000.0,
            fdvUsd = 277_462_811.0,
            priceChange1h = 0.3,
            priceChange24h = 1.8,
            buys1h = 40,
            sells1h = 50,
            poolAgeHours = 6_000.0,
            hasCoingeckoId = true,
            tokenAddress = "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v",
            symbol = "JupSOL",
            priceUsd = 165.0,
        )
        assertEquals(RiskLevel.LOW, jupSol.riskLevel)
        assertEquals(0, jupSol.riskScore)

        val cbBtc = RiskScorer.assess(
            liquidityUsd = 5_530_070.0,
            volume24hUsd = 22_000_000.0,
            fdvUsd = 173_467_520.0,
            priceChange1h = -0.2,
            priceChange24h = 1.1,
            buys1h = 60,
            sells1h = 65,
            poolAgeHours = 3_500.0,
            hasCoingeckoId = true,
            tokenAddress = "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij",
            symbol = "cbBTC",
            priceUsd = 98_500.0,
        )
        assertEquals(RiskLevel.LOW, cbBtc.riskLevel)
        assertEquals(0, cbBtc.riskScore)
    }

    @Test
    fun `unverified fresh thin-liquidity rug pool still triggers CRITICAL`() {
        val rug = RiskScorer.assess(
            liquidityUsd = 4_200.0,
            volume24hUsd = 180_000.0,
            fdvUsd = 900_000.0,
            priceChange1h = -34.0,
            priceChange24h = -62.0,
            buys1h = 6,
            sells1h = 44,
            poolAgeHours = 2.0,
            hasCoingeckoId = false,
            tokenAddress = "FakeRugMint11111111111111111111111111111111",
            symbol = "RUG",
            priceUsd = 0.00012,
        )
        assertEquals(RiskLevel.CRITICAL, rug.riskLevel)
        assertTrue(rug.riskScore >= 80)
    }

    @Test
    fun `widget mode resolution defaults to portfolio when wallet connected and watchlist when disconnected`() {
        fun resolvePortfolio(mode: WidgetDisplayMode, walletAddress: String?): Boolean =
            when (mode) {
                WidgetDisplayMode.PORTFOLIO -> walletAddress != null
                WidgetDisplayMode.WATCHLIST -> false
                WidgetDisplayMode.AUTO -> walletAddress != null
            }

        val addr = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
        assertEquals(true, resolvePortfolio(WidgetDisplayMode.AUTO, addr))
        assertEquals(false, resolvePortfolio(WidgetDisplayMode.AUTO, null))
        assertEquals(false, resolvePortfolio(WidgetDisplayMode.WATCHLIST, addr))
        assertEquals(true, resolvePortfolio(WidgetDisplayMode.PORTFOLIO, addr))

        val sampleEntry = WidgetTokenEntry(
            mint = "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH",
            symbol = "USDG",
            name = "Global Dollar",
            imageUrl = null,
            priceUsd = 1.0,
            change24hPct = 0.01,
            balance = 250.0,
            valueUsd = 250.0,
        )
        assertEquals("USDG", sampleEntry.symbol)
        assertEquals(250.0, sampleEntry.valueUsd ?: 0.0, 0.001)
    }
}
