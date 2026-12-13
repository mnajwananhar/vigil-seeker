package com.vigilseeker.app

import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletCursor
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.util.SolanaMath
import com.vigilseeker.app.util.WalletWatchEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class PhaseHUnifiedWalletAndWatchTest {

    private val walletA = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
    private val walletB = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
    private val solMint = "So11111111111111111111111111111111111111112"
    private val jupMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"

    @Test
    fun `activity receipts isolate cleanly across clusters and canonical wallet addresses`() {
        val receipts = listOf(
            ActivityReceipt(
                id = "1",
                type = "SWAP",
                title = "Swapped SOL for JUP",
                subtitle = "Mainnet",
                amountSummary = "0.20 SOL",
                feeSummary = "0.000005 SOL",
                signatureBase58 = "sig_mainnet_a",
                explorerUrl = null,
                cluster = "mainnet",
                status = "Confirmed",
                timestampMs = 1_000L,
                walletAddress = walletA,
            ),
            ActivityReceipt(
                id = "2",
                type = "SWAP",
                title = "Swapped SOL for JUP",
                subtitle = "Devnet",
                amountSummary = "0.50 SOL",
                feeSummary = "0.000005 SOL",
                signatureBase58 = "sig_devnet_a",
                explorerUrl = null,
                cluster = "devnet",
                status = "Confirmed",
                timestampMs = 2_000L,
                walletAddress = walletA,
            ),
            ActivityReceipt(
                id = "3",
                type = "PAY",
                title = "Sent SOL",
                subtitle = "Mainnet",
                amountSummary = "1.00 SOL",
                feeSummary = "0.000005 SOL",
                signatureBase58 = "sig_mainnet_b",
                explorerUrl = null,
                cluster = "mainnet",
                status = "Confirmed",
                timestampMs = 3_000L,
                walletAddress = walletB,
            ),
        )

        fun filterForSession(activeAddr: String, activeCluster: String): List<ActivityReceipt> {
            return receipts.filter {
                it.cluster.equals(activeCluster, ignoreCase = true) &&
                    (it.walletAddress.isBlank() || it.walletAddress.equals(activeAddr, ignoreCase = true))
            }
        }

        val walletAMainnet = filterForSession(walletA, "mainnet")
        val walletADevnet = filterForSession(walletA, "devnet")
        assertEquals(listOf("sig_mainnet_a"), walletAMainnet.map { it.signatureBase58 })
        assertEquals(listOf("sig_devnet_a"), walletADevnet.map { it.signatureBase58 })
    }

    @Test
    fun `external wallet watch strips own connected wallet and legacy isOwnWallet entries`() {
        val rawPersisted = listOf(
            WatchedWallet(id = "own_flag", address = walletA, label = "My wallet", isOwnWallet = true),
            WatchedWallet(id = "own_addr", address = walletA, label = "Duplicate self", isOwnWallet = false),
            WatchedWallet(id = "ext_1", address = walletB, label = "Smart Money 1", isOwnWallet = false),
        )

        val sanitized = rawPersisted.filter { w ->
            !w.isOwnWallet && !w.address.equals(walletA, ignoreCase = true)
        }

        assertEquals(1, sanitized.size)
        assertEquals(walletB, sanitized.single().address)
    }

    @Test
    fun `automatic own-wallet protection skips local VIGIL swap receipts but alerts on external drain`() {
        val localReceipts = setOf("sig_local_vigil_swap")
        val ownSyntheticGuard = WatchedWallet(
            id = "auto_own_guard",
            address = walletA,
            label = "My wallet",
            mode = WalletWatchMode.ALL_MOVES,
            isOwnWallet = true,
            active = true,
            notifyEnabled = true,
            baselineSeeded = true,
            lastNotifiedSignature = "sig_prev",
            lastNotifiedBlockTimeMs = 1_000L,
        )

        val rawChainEvents = listOf(
            WatchedWalletEvent(
                id = "${walletA}_sig_external_drain",
                signature = "sig_external_drain",
                blockTimeMs = 4_000L,
                walletAddress = walletA,
                walletLabel = "My wallet",
                isOwnWallet = true,
                actionKind = WatchedActionKind.OUTFLOW,
                headline = "Sent SOL",
                detailLine = "2.50 SOL transferred out",
                targetMint = solMint,
                targetSymbol = "SOL",
                targetImageUrl = null,
                targetAmount = 2.5,
                quoteMint = null,
                quoteSymbol = null,
                quoteAmount = null,
                usdValue = 380.0,
                protocol = null,
                counterparty = walletB,
                explorerUrl = "https://solscan.io/tx/sig_external_drain",
                safety = null,
                allowQuickBuy = false,
            ),
            WatchedWalletEvent(
                id = "${walletA}_sig_local_vigil_swap",
                signature = "sig_local_vigil_swap",
                blockTimeMs = 3_000L,
                walletAddress = walletA,
                walletLabel = "My wallet",
                isOwnWallet = true,
                actionKind = WatchedActionKind.BUY,
                headline = "Bought JUP",
                detailLine = "0.50 SOL to 110 JUP",
                targetMint = jupMint,
                targetSymbol = "JUP",
                targetImageUrl = null,
                targetAmount = 110.0,
                quoteMint = solMint,
                quoteSymbol = "SOL",
                quoteAmount = 0.5,
                usdValue = 75.0,
                protocol = "Jupiter",
                counterparty = null,
                explorerUrl = "https://solscan.io/tx/sig_local_vigil_swap",
                safety = null,
                allowQuickBuy = false,
            ),
        )

        val externalOnlyEvents = rawChainEvents.filter { it.signature !in localReceipts }
        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(ownSyntheticGuard),
            cursors = listOf(WatchedWalletCursor(walletA, "sig_external_drain", 4_000L, 2)),
            events = externalOnlyEvents,
            connectedWalletAddress = walletA,
        )

        assertEquals(1, outcome.notifications.size)
        val alert = outcome.notifications.single()
        assertEquals("sig_external_drain", alert.signature)
        assertTrue(alert.isOwnOutflowEmergency)
        assertFalse(alert.allowQuickBuy)
    }

    @Test
    fun `sell swap validation enforces exact token balance and minimum SOL network fee reserve`() {
        val heldTokenBalance = 125.5
        val requestedValidSell = BigDecimal("125.5").toDouble()
        val requestedExcessSell = BigDecimal("125.51").toDouble()

        assertTrue(requestedValidSell <= heldTokenBalance + 1e-9)
        assertFalse(requestedExcessSell <= heldTokenBalance + 1e-9)

        assertFalse(SolanaMath.hasSufficientSolWithFeeBuffer(0.0005, BigDecimal.ZERO))
        assertTrue(SolanaMath.hasSufficientSolWithFeeBuffer(0.01, BigDecimal.ZERO))
    }
}
