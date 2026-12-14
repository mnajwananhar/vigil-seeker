package com.vigilseeker.app

import com.funkatronics.encoders.Base58
import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.OnChainRecipientAccountProbe
import com.vigilseeker.app.data.SendFirewallEvaluator
import com.vigilseeker.app.data.SendFirewallStatus
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.SolanaInputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DeepAuditRegressionTest {

    private fun appMainDir(): File {
        val candidates = listOf(
            File("src/main"),
            File("app/src/main"),
            File("android/app/src/main"),
        )
        return candidates.first { it.exists() && it.isDirectory }
    }

    private fun deterministicPubkey(seedByte: Int): String {
        val bytes = ByteArray(32) { idx -> ((seedByte * 37 + idx * 19 + 11) and 0xFF).toByte() }
        return Base58.encodeToString(bytes)
    }

    @Test
    fun solanaPayUriAndHttpsPayLinkPreserveClusterAndRawUri() {
        val recipient = deterministicPubkey(42)
        val devnetUri = "solana:$recipient?amount=1.25&cluster=devnet&memo=Coffee"
        val parsedUri = SolanaInputParser.parse(devnetUri) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull("Expected SolanaPayUri for solana: scheme", parsedUri)
        assertEquals(recipient, parsedUri!!.recipient)
        assertEquals(1.25, parsedUri.amountSol ?: 0.0, 1e-6)
        assertEquals("devnet", parsedUri.cluster)
        assertEquals(devnetUri, parsedUri.rawUri)

        val httpsDevnet = "https://vigil.dejanmna.my.id/pay?to=$recipient&a=0.5&c=devnet&l=Lunch"
        val parsedHttps = SolanaInputParser.parse(httpsDevnet) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull("Expected SolanaPayUri for /pay HTTPS link", parsedHttps)
        assertEquals(recipient, parsedHttps!!.recipient)
        assertEquals(0.5, parsedHttps.amountSol ?: 0.0, 1e-6)
        assertEquals("devnet", parsedHttps.cluster)
        assertEquals(httpsDevnet, parsedHttps.rawUri)

        val defaultClusterUri = "solana:$recipient?amount=0.1"
        val parsedDefault = SolanaInputParser.parse(defaultClusterUri) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull(parsedDefault)
        assertNull("Unspecified cluster should stay null", parsedDefault!!.cluster)
    }

    @Test
    fun evaluateCleanupCandidatesSkipsUnpricedMintsSoValuableTokensAreNeverMarkedBurnable() {
        val wallet = deterministicPubkey(1)
        val unpricedMint = deterministicPubkey(2)
        val unpricedAcct = deterministicPubkey(3)
        val pricedDustMint = deterministicPubkey(4)
        val pricedDustAcct = deterministicPubkey(5)

        val rawAccounts = listOf(
            SolanaRpcClient.RawParsedTokenAccount(
                tokenAccountAddress = unpricedAcct,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                lamports = 2_039_280L,
                mint = unpricedMint,
                owner = wallet,
                state = "initialized",
                closeAuthority = null,
                rawAmount = "500000000",
                decimals = 6,
                uiAmount = 500.0,
                delegateAddress = null,
                delegatedRawAmount = "0",
                delegatedUiAmount = 0.0,
            ),
            SolanaRpcClient.RawParsedTokenAccount(
                tokenAccountAddress = pricedDustAcct,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                lamports = 2_039_280L,
                mint = pricedDustMint,
                owner = wallet,
                state = "initialized",
                closeAuthority = null,
                rawAmount = "100000",
                decimals = 6,
                uiAmount = 0.1,
                delegateAddress = null,
                delegatedRawAmount = "0",
                delegatedUiAmount = 0.0,
            ),
        )

        val knownMeta = mapOf(
            pricedDustMint to SolanaRpcClient.CleanupTokenMeta(
                symbol = "TINY",
                name = "Tiny Dust",
                priceUsd = 0.20,
                imageUrl = null,
            ),
        )

        val report = SolanaRpcClient.evaluateCleanupCandidates(
            walletAddress = wallet,
            network = "mainnet",
            rawAccounts = rawAccounts,
            knownMeta = knownMeta,
            unpricedSkipDustMints = setOf(unpricedMint),
        )

        assertFalse(
            "Unpriced mint in unpricedSkipDustMints must never be flagged as burnable dust",
            report.dustAccounts.any { it.mint == unpricedMint },
        )
        assertTrue(
            "Genuinely priced sub-$1 dust must still be classified as dust",
            report.dustAccounts.any { it.mint == pricedDustMint },
        )
    }

    @Test
    fun sendFirewallCatchesPoisonedMintAndProgramTargetsAfterSkrResolution() {
        val ownWallet = deterministicPubkey(10)
        val trustedFriend = "7gRzyykeMj1Cy2STp2sTLLiboQH8W5nSMVqwYg4iNgbc"
        val lookalikePoison = "7gRzyy999999999999999999999999999999994iNgbc"

        val trusted = SendFirewallEvaluator.buildTrustedReferences(
            ownWallet = ownWallet,
            contacts = listOf(
                AddressBookContact(
                    id = "c1",
                    name = "Alice",
                    addressOrDomain = "alice.skr",
                    resolvedAddress = trustedFriend,
                ),
            ),
            watchedWallets = emptyList(),
            ownHistory = emptyList(),
        )

        // 1. Vanity lookalike poisoning requires explicit user acknowledgement
        val poisonReport = SendFirewallEvaluator.evaluate(
            targetAddress = lookalikePoison,
            ownWallet = ownWallet,
            trusted = trusted,
            probe = OnChainRecipientAccountProbe(
                address = lookalikePoison,
                exists = true,
                lamports = 10_000_000L,
                ownerProgram = SendFirewallEvaluator.SYSTEM_PROGRAM_ID,
                executable = false,
                parsedType = null,
                tokenAccountOwner = null,
                hasPastTransactions = true,
                probeSucceeded = true,
            ),
        )
        assertEquals(SendFirewallStatus.DANGER_ADDRESS_POISONING, poisonReport.status)
        assertTrue(poisonReport.requiresExplicitAck)

        // 2. Resolved address pointing to an SPL Token Mint is hard-blocked
        val mintTarget = deterministicPubkey(22)
        val mintReport = SendFirewallEvaluator.evaluate(
            targetAddress = mintTarget,
            ownWallet = ownWallet,
            trusted = trusted,
            probe = OnChainRecipientAccountProbe(
                address = mintTarget,
                exists = true,
                lamports = 1_461_600L,
                ownerProgram = SendFirewallEvaluator.SPL_TOKEN_PROGRAM_ID,
                executable = false,
                parsedType = "mint",
                tokenAccountOwner = null,
                hasPastTransactions = true,
                probeSucceeded = true,
            ),
        )
        assertEquals(SendFirewallStatus.BLOCKED_TOKEN_MINT, mintReport.status)
        assertTrue(mintReport.isHardBlocked)

        // 3. Resolved address pointing to an executable Solana program is hard-blocked
        val progTarget = deterministicPubkey(33)
        val progReport = SendFirewallEvaluator.evaluate(
            targetAddress = progTarget,
            ownWallet = ownWallet,
            trusted = trusted,
            probe = OnChainRecipientAccountProbe(
                address = progTarget,
                exists = true,
                lamports = 1_000_000L,
                ownerProgram = "BPFLoaderUpgradeab1e11111111111111111111111",
                executable = true,
                parsedType = null,
                tokenAccountOwner = null,
                hasPastTransactions = true,
                probeSucceeded = true,
            ),
        )
        assertEquals(SendFirewallStatus.BLOCKED_PROGRAM, progReport.status)
        assertTrue(progReport.isHardBlocked)
    }

    @Test
    fun guardAlertStoreClearCachedMarketSnapshotsRemovesLiveSnapshotKeys() {
        val storeFile = File(appMainDir(), "java/com/vigilseeker/app/data/GuardAlertStore.kt")
        assertTrue("GuardAlertStore.kt must exist", storeFile.exists())
        val content = storeFile.readText()
        val clearFn = content.substringAfter("fun clearCachedMarketSnapshots()", "").substringBefore("}", "")
        assertTrue("Must clear cached_radar_json_v6", clearFn.contains("\"cached_radar_json_v6\""))
        assertTrue("Must clear cached_radar_json_v5", clearFn.contains("\"cached_radar_json_v5\""))
        assertTrue("Must clear cached_watch_events_v1", clearFn.contains("\"cached_watch_events_v1\""))
    }

    @Test
    fun viewModelNeverLaunchesTransactionsOnActivityLifecycleScope() {
        val vmFile = File(appMainDir(), "java/com/vigilseeker/app/VigilViewModel.kt")
        assertTrue("VigilViewModel.kt must exist", vmFile.exists())
        val content = vmFile.readText()
        assertFalse(
            "VigilViewModel must not use host.lifecycleScope.launch (prevents rotation cancellation & Activity leaks)",
            content.contains("lifecycleScope.launch"),
        )
    }
}
