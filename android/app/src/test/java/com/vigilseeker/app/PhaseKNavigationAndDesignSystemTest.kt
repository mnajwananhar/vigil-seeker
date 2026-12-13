package com.vigilseeker.app

import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.NewsScope
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.TokenLiquiditySnapshot
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.theme.VigilPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class PhaseKNavigationAndDesignSystemTest {

    @Test
    fun `vigilTab enforces 5-tab symmetrical order with News leftmost and Scan centered`() {
        val tabs = VigilTab.entries
        assertEquals(5, tabs.size)
        assertEquals(VigilTab.NEWS, tabs[0])
        assertEquals("News", tabs[0].label)
        assertEquals(VigilTab.PULSE, tabs[1])
        assertEquals("Markets", tabs[1].label)
        assertEquals(VigilTab.SCAN, tabs[2])
        assertEquals("Scan", tabs[2].label)
        assertEquals(VigilTab.ALERTS, tabs[3])
        assertEquals("Alerts", tabs[3].label)
        assertEquals(VigilTab.VAULT, tabs[4])
        assertEquals("Wallet", tabs[4].label)
    }

    @Test
    fun `markets FeedTab excludes News now that News is a root tab`() {
        val feedLabels = FeedTab.entries.map { it.label }
        assertFalse("News should not remain inside Markets FeedTab", feedLabels.contains("News"))
        assertEquals(
            listOf(
                FeedTab.TRENDING,
                FeedTab.TOP_VOLUME,
                FeedTab.NEW_POOLS,
                FeedTab.STOCKS,
                FeedTab.WATCHLIST,
            ),
            FeedTab.entries,
        )
        assertEquals(listOf("Solana", "All crypto"), NewsScope.entries.map { it.label })
    }

    @Test
    fun `mainnet is primary default RPC constant and TokenLiquiditySnapshot computes bounded healthScore`() {
        assertTrue(SolanaRpcClient.MAINNET_RPC.contains("mainnet"))
        val snap = TokenLiquiditySnapshot(
            mint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            priceUsd = 0.85,
            liquidityUsd = 14_200_000.0,
            riskScore = 8,
            symbol = "JUP",
            name = "Jupiter",
            volume24hUsd = 52_000_000.0,
            fdvUsd = 8_500_000_000.0,
        )
        assertEquals(92, snap.healthScore)
        assertEquals(52_000_000.0, snap.volume24hUsd, 0.001)
        assertEquals(8_500_000_000.0, snap.fdvUsd, 0.001)
    }

    @Test
    fun `vex mascot covers all 5 moods and MoonPay-style warm orange backdrop tokens are active`() {
        assertEquals(
            listOf(VexMood.CALM, VexMood.SCAN, VexMood.SAFE, VexMood.ALERT, VexMood.OFFLINE),
            VexMood.entries,
        )
        assertNotEquals(VigilPalette.Canvas, VigilPalette.CanvasWarmTop)
        assertNotEquals(VigilPalette.Canvas, VigilPalette.CanvasWarmMid)
    }

    @Test
    fun `all bespoke vector drawables share unified optical stroke system and Vex brand marks align 1to1`() {
        val drawableDir = sequenceOf(
            File("src/main/res/drawable"),
            File("app/src/main/res/drawable"),
        ).firstOrNull { it.isDirectory }
            ?: error("Could not locate res/drawable directory from ${File(".").absolutePath}")

        val icons = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("ic_") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("Expected at least 65 ic_*.xml vector drawables, found ${icons.size}", icons.size >= 65)

        val specialIcons = setOf(
            "ic_launcher_background.xml",
            "ic_launcher_foreground.xml",
            "ic_launcher_monochrome.xml",
            "ic_vigil_logo.xml",
            "ic_notif_vigil.xml",
            "ic_verified_badge.xml",
            "ic_dex_pumpswap.xml",
            "ic_mark_solana.xml",
            "ic_v_star_filled.xml",
            "ic_vex_calm.xml",
            "ic_vex_scan.xml",
            "ic_vex_safe.xml",
            "ic_vex_alert.xml",
            "ic_vex_offline.xml",
        )
        val androidNs = "http://schemas.android.com/apk/res/android"
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }

        icons.forEach { file ->
            val doc = dbf.newDocumentBuilder().parse(file)
            val root = doc.documentElement
            assertEquals("Root tag of ${file.name} must be <vector>", "vector", root.tagName)
            if (file.name !in specialIcons) {
                assertEquals("24dp", root.getAttributeNS(androidNs, "width"))
                assertEquals("24dp", root.getAttributeNS(androidNs, "height"))
                val paths = root.getElementsByTagName("path")
                assertTrue("${file.name} must have at least 1 <path>", paths.length >= 1)
                var hasStrokedPath = false
                for (i in 0 until paths.length) {
                    val p = paths.item(i) as org.w3c.dom.Element
                    val sw = p.getAttributeNS(androidNs, "strokeWidth")
                    if (sw.isNotBlank()) {
                        hasStrokedPath = true
                        val allowedWidths = setOf("1.85", "1.75", "2.1")
                        assertTrue(
                            "${file.name} has non-unified strokeWidth=$sw",
                            sw in allowedWidths,
                        )
                        assertEquals(
                            "${file.name} must use unified #F5F2EB strokeColor",
                            "#F5F2EB",
                            p.getAttributeNS(androidNs, "strokeColor"),
                        )
                        assertEquals("round", p.getAttributeNS(androidNs, "strokeLineCap"))
                        assertEquals("round", p.getAttributeNS(androidNs, "strokeLineJoin"))
                    }
                }
                assertTrue("${file.name} should be a stroked line icon", hasStrokedPath)
            }
        }

        // Verify unified Vex brand identity across App Icon, In-App Logo, Monochrome Notif, and all 5 Vex poses
        val logoText = File(drawableDir, "ic_vigil_logo.xml").readText()
        val launcherFgText = File(drawableDir, "ic_launcher_foreground.xml").readText()
        val notifText = File(drawableDir, "ic_notif_vigil.xml").readText()
        assertTrue(logoText.contains("#FF6A2B") && logoText.contains("#F5F2EB") && logoText.contains("#141311"))
        assertTrue(launcherFgText.contains("#FF6A2B") && launcherFgText.contains("#F5F2EB") && launcherFgText.contains("#141311"))
        assertTrue(notifText.contains("evenOdd") && notifText.contains("#FFFFFFFF"))
        listOf("ic_vex_calm.xml", "ic_vex_scan.xml", "ic_vex_safe.xml", "ic_vex_alert.xml", "ic_vex_offline.xml").forEach { name ->
            val f = File(drawableDir, name)
            assertTrue("Missing Vex vector drawable $name", f.isFile)
            assertTrue("$name must contain Bone Cream #F5F2EB body", f.readText().contains("#F5F2EB"))
        }
    }
}
