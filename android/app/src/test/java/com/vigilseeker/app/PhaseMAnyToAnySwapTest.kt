package com.vigilseeker.app

import com.vigilseeker.app.data.SwapPickerSide
import com.vigilseeker.app.data.SwapTokenAsset
import com.vigilseeker.app.util.SolanaMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

class PhaseMAnyToAnySwapTest {

    private fun appMainDir(): File {
        val candidates = listOf(
            File("src/main"),
            File("app/src/main"),
            File("android/app/src/main"),
        )
        return candidates.first { it.exists() && it.isDirectory }
    }

    @Test
    fun canonicalQuickSwapAssetsHaveExactSolanaDecimals() {
        val quickBySymbol = VigilViewModel.QUICK_SWAP_ASSETS.associateBy { it.symbol }
        assertEquals(6, quickBySymbol.size)
        assertEquals(9, quickBySymbol["SOL"]?.decimals)
        assertEquals(6, quickBySymbol["USDC"]?.decimals)
        assertEquals(6, quickBySymbol["USDT"]?.decimals)
        assertEquals(6, quickBySymbol["JUP"]?.decimals)
        assertEquals(5, quickBySymbol["BONK"]?.decimals)
        assertEquals(6, quickBySymbol["SKR"]?.decimals)
        assertEquals(8, VigilViewModel.KNOWN_TOKEN_DECIMALS["3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh"])
    }

    @Test
    fun multiDecimalSwapRawUnitConversionsStayExact() {
        // 25.5 USDC (6 decimals) -> 25_500_000 raw units -> 25.5 back
        val usdcRaw = SolanaMath.uiToRawUnits(BigDecimal("25.5"), 6)
        assertEquals("25500000", usdcRaw.toString())
        assertEquals(BigDecimal("25.5"), SolanaMath.rawUnitsToUi(usdcRaw.toString(), 6).stripTrailingZeros())

        // 100000 BONK (5 decimals) -> 10_000_000_000 raw units
        val bonkRaw = SolanaMath.uiToRawUnits(BigDecimal("100000"), 5)
        assertEquals("10000000000", bonkRaw.toString())

        // 0.25 WBTC (8 decimals) -> 25_000_000 raw units
        val wbtcRaw = SolanaMath.uiToRawUnits(BigDecimal("0.25"), 8)
        assertEquals("25000000", wbtcRaw.toString())
        assertEquals(BigDecimal("0.25"), SolanaMath.rawUnitsToUi(wbtcRaw.toString(), 8).stripTrailingZeros())
    }

    @Test
    fun safeSettlementMintsExcludeVolatileTokens() {
        assertTrue(VigilViewModel.SOL_MINT in VigilViewModel.SAFE_SETTLEMENT_MINTS)
        assertTrue(VigilViewModel.USDC_MINT in VigilViewModel.SAFE_SETTLEMENT_MINTS)
        assertTrue(VigilViewModel.USDT_MINT in VigilViewModel.SAFE_SETTLEMENT_MINTS)
        assertTrue(VigilViewModel.JITOSOL_MINT in VigilViewModel.SAFE_SETTLEMENT_MINTS)
        assertFalse(VigilViewModel.BONK_MINT in VigilViewModel.SAFE_SETTLEMENT_MINTS)
        assertFalse(VigilViewModel.JUP_MINT in VigilViewModel.SAFE_SETTLEMENT_MINTS)
    }

    @Test
    fun swapSheetAndVaultExposeFullAnyToAnyPickerWithZeroMaterialIcons() {
        val mainDir = appMainDir()
        val buySheet = File(mainDir, "java/com/vigilseeker/app/ui/components/BuyTokenSheet.kt").readText()
        val vaultScreen = File(mainDir, "java/com/vigilseeker/app/ui/screens/VaultScreen.kt").readText()
        val viewModelSrc = File(mainDir, "java/com/vigilseeker/app/VigilViewModel.kt").readText()

        // Dual selectable pills & full-screen token picker wired cleanly
        assertTrue(buySheet.contains("SelectableTokenPill"))
        assertTrue(buySheet.contains("SwapTokenPickerView"))
        assertTrue(buySheet.contains("SwapPickerSide.PAY"))
        assertTrue(buySheet.contains("SwapPickerSide.RECEIVE"))
        assertTrue(buySheet.contains("PriceFormatter.formatDisplayPrice"))
        assertFalse("BuyTokenSheet must not hardcode stock Material Icons", buySheet.contains("Icons.Filled") || buySheet.contains("Icons.Rounded") || buySheet.contains("Icons.Default"))

        // Wallet hero bar exposes direct Swap action alongside Receive and Send
        assertTrue(vaultScreen.contains("onOpenSwap"))
        assertTrue(vaultScreen.contains("text = \"Swap\""))

        // ViewModel removes the old SOL-only swap blocker and exposes openSwapHub + token picker
        assertTrue(viewModelSrc.contains("fun openSwapHub()"))
        assertTrue(viewModelSrc.contains("fun selectSwapToken("))
        assertFalse(
            "Old SOL-only swap error lock must be removed",
            viewModelSrc.contains("Select an SPL token (such as JUP, BONK, or SKR) to swap with SOL."),
        )
        assertEquals(2, SwapPickerSide.entries.size)
        assertEquals("USDC", SwapTokenAsset(VigilViewModel.USDC_MINT, "USDC", "USD Coin", 6).symbol)
    }
}
