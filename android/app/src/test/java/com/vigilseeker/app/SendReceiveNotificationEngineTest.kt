package com.vigilseeker.app

import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletCursor
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SolanaMath
import com.vigilseeker.app.util.SplitBillMath
import com.vigilseeker.app.util.WalletWatchEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SendReceiveNotificationEngineTest {

    @Test
    fun standardReceiveUriAndShareLinkRoundTripReferencePubkey() {
        val recipient = "6q4KgefPg35vmhoPMvP8BKEYAYtKYK7JMtqAE1xNrPFw"
        val refA = SolanaRpcClient.generateSolanaPayReferencePubkey()
        val refB = SolanaRpcClient.generateSolanaPayReferencePubkey()
        assertTrue(SolanaMath.isValidBase58Address(refA))
        assertTrue(SolanaMath.isValidBase58Address(refB))
        assertNotEquals(refA, refB)

        val solanaUri = QrCodeGenerator.buildSolanaPayUri(
            recipient = recipient,
            amountSol = 0.025,
            splTokenMint = null,
            referencePubkey = refA,
            label = "VIGIL Seeker Pay",
            message = null,
        )
        val parsedUri = SolanaInputParser.parse(solanaUri) as ParsedSolanaTarget.SolanaPayUri
        assertEquals(recipient, parsedUri.recipient)
        assertEquals(0.025, parsedUri.amountSol ?: 0.0, 1e-6)
        assertEquals(refA, parsedUri.reference)

        val shareLink = SplitBillMath.buildShareablePayUrl(
            recipientWallet = recipient,
            tokenAmount = 0.025,
            tokenSymbol = "SOL",
            referencePubkey = refA,
            billTitle = "Payment Request",
            fiatDisplay = "$3.50",
            cluster = "devnet",
        )
        val parsedLink = SolanaInputParser.parse(shareLink) as ParsedSolanaTarget.SolanaPayUri
        assertEquals(recipient, parsedLink.recipient)
        assertEquals(0.025, parsedLink.amountSol ?: 0.0, 1e-6)
        assertEquals(refA, parsedLink.reference)
    }

    @Test
    fun ownWalletInflowAndOutflowRouteToWalletAndFormatCleanly() {
        val ownAddr = "6q4KgefPg35vmhoPMvP8BKEYAYtKYK7JMtqAE1xNrPFw"
        val wallet = WatchedWallet(
            id = "own_guard_$ownAddr",
            address = ownAddr,
            label = "Your wallet",
            mode = WalletWatchMode.ALL_MOVES,
            minUsd = 0.0,
            isOwnWallet = true,
            active = true,
            notifyEnabled = true,
            baselineSeeded = true,
            lastNotifiedSignature = "oldSig111111111111111111111111111111111111111",
            lastNotifiedBlockTimeMs = 1_700_000_000_000L,
        )
        val inflowEvent = WatchedWalletEvent(
            id = "ev_in_1",
            signature = "inflowSig222222222222222222222222222222222222",
            blockTimeMs = 1_700_000_060_000L,
            walletAddress = ownAddr,
            walletLabel = "Your wallet",
            isOwnWallet = true,
            actionKind = WatchedActionKind.INFLOW,
            headline = "Received 0.05 SOL",
            detailLine = "Received 0.05 SOL from 9xQe...8v2A",
            targetMint = "So11111111111111111111111111111111111111112",
            targetSymbol = "SOL",
            targetImageUrl = null,
            targetAmount = 0.05,
            quoteMint = null,
            quoteSymbol = null,
            quoteAmount = null,
            usdValue = 7.0,
            protocol = "Transfer",
            counterparty = "9xQeWvG816bUx9EPjHmaT23yvVM2ZWbrrpZb9PusVFin",
            explorerUrl = "https://solscan.io/tx/inflowSig222222222222222222222222222222222222",
            safety = null,
            allowQuickBuy = false,
        )
        val outflowEvent = inflowEvent.copy(
            id = "ev_out_1",
            signature = "outflowSig33333333333333333333333333333333333",
            blockTimeMs = 1_700_000_120_000L,
            actionKind = WatchedActionKind.OUTFLOW,
            headline = "Sent 0.02 SOL",
            detailLine = "Sent 0.02 SOL to 3kLm...9pQr",
            targetAmount = 0.02,
            usdValue = 2.8,
        )

        val outcome = WalletWatchEvaluator.evaluate(
            wallets = listOf(wallet),
            cursors = listOf(
                WatchedWalletCursor(
                    address = ownAddr,
                    latestSignature = outflowEvent.signature,
                    latestBlockTimeMs = outflowEvent.blockTimeMs,
                    eventCount = 2,
                ),
            ),
            events = listOf(outflowEvent, inflowEvent),
            connectedWalletAddress = ownAddr,
        )

        assertEquals(2, outcome.notifications.size)
        val outNotif = outcome.notifications.first { it.signature == outflowEvent.signature }
        val inNotif = outcome.notifications.first { it.signature == inflowEvent.signature }

        assertTrue(outNotif.isOwnWalletEvent)
        assertTrue(outNotif.isOwnOutflowEmergency)
        assertTrue(outNotif.title.startsWith("Wallet outflow:"))
        assertFalse(outNotif.allowQuickBuy)

        assertTrue(inNotif.isOwnWalletEvent)
        assertFalse(inNotif.isOwnOutflowEmergency)
        assertTrue(inNotif.title.startsWith("Received +"))
        assertFalse(inNotif.allowQuickBuy)
    }
}
