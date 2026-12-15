package com.vigilseeker.app

import com.funkatronics.encoders.Base58
import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.OnChainRecipientAccountProbe
import com.vigilseeker.app.data.SendFirewallEvaluator
import com.vigilseeker.app.data.SendFirewallStatus
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletTxKind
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

    @Test
    fun sendFirewallRejectsZeroDollarSpamTokensAndUnresolvedLongSkrDomains() {
        val ownWallet = deterministicPubkey(40)
        val spamCounterparty = deterministicPubkey(41)
        val legitSolSender = deterministicPubkey(42)
        val legitUsdcSender = deterministicPubkey(43)
        val longUnresolvedSkr = "thisisaverylongunverifieddomainname.skr" // 39 chars, NOT valid Base58!

        val trusted = SendFirewallEvaluator.buildTrustedReferences(
            ownWallet = ownWallet,
            contacts = listOf(
                AddressBookContact(
                    id = "c_skr",
                    name = "Long Domain",
                    addressOrDomain = longUnresolvedSkr,
                    resolvedAddress = null,
                ),
            ),
            watchedWallets = emptyList(),
            ownHistory = listOf(
                // Worthless $0 spam airdrop with huge token quantity MUST NOT pollute trusted list
                WalletHistoryItem(
                    signature = "sig_spam_spl",
                    blockTimeMs = 1_700_000_000_000L,
                    status = "Confirmed",
                    kind = WalletTxKind.RECEIVE,
                    title = "Received SCAM",
                    subtitle = "From spammer",
                    primarySymbol = "SCAM",
                    primaryMint = deterministicPubkey(50),
                    primaryImageUrl = null,
                    primaryDelta = 10_000.0,
                    primaryUsdValue = 0.0,
                    secondarySymbol = null,
                    secondaryMint = null,
                    secondaryDelta = null,
                    counterparty = spamCounterparty,
                    protocol = null,
                    feeSol = 0.000005,
                    memo = null,
                    network = "mainnet",
                    explorerUrl = "https://solscan.io/tx/sig_spam_spl",
                ),
                // Genuine >= 0.005 SOL receive even when USD valuation is unavailable IS trusted
                WalletHistoryItem(
                    signature = "sig_real_sol",
                    blockTimeMs = 1_700_000_001_000L,
                    status = "Confirmed",
                    kind = WalletTxKind.RECEIVE,
                    title = "Received SOL",
                    subtitle = "From friend",
                    primarySymbol = "SOL",
                    primaryMint = "So11111111111111111111111111111111111111112",
                    primaryImageUrl = null,
                    primaryDelta = 0.05,
                    primaryUsdValue = null,
                    secondarySymbol = null,
                    secondaryMint = null,
                    secondaryDelta = null,
                    counterparty = legitSolSender,
                    protocol = null,
                    feeSol = 0.000005,
                    memo = null,
                    network = "mainnet",
                    explorerUrl = "https://solscan.io/tx/sig_real_sol",
                ),
                // Genuine >= $1 USDC receive IS trusted
                WalletHistoryItem(
                    signature = "sig_real_usdc",
                    blockTimeMs = 1_700_000_002_000L,
                    status = "Confirmed",
                    kind = WalletTxKind.RECEIVE,
                    title = "Received USDC",
                    subtitle = "From friend",
                    primarySymbol = "USDC",
                    primaryMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
                    primaryImageUrl = null,
                    primaryDelta = 5.0,
                    primaryUsdValue = 5.0,
                    secondarySymbol = null,
                    secondaryMint = null,
                    secondaryDelta = null,
                    counterparty = legitUsdcSender,
                    protocol = null,
                    feeSol = 0.000005,
                    memo = null,
                    network = "mainnet",
                    explorerUrl = "https://solscan.io/tx/sig_real_usdc",
                ),
            ),
        )

        assertFalse("Unresolved .skr domain must never enter Base58 trusted refs", trusted.any { it.address == longUnresolvedSkr })
        assertFalse("Worthless $0 spam token airdrop must never enter trusted refs", trusted.any { it.address == spamCounterparty })
        assertTrue("Meaningful >= 0.005 SOL receive should be trusted", trusted.any { it.address == legitSolSender })
        assertTrue("Meaningful >= $1 SPL receive should be trusted", trusted.any { it.address == legitUsdcSender })
    }

    @Test
    fun allClipboardReadsGuardEmptyClipItemCount() {
        val ktFiles = File(appMainDir(), "java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val unsafeHits = mutableListOf<String>()
        for (file in ktFiles) {
            file.readLines().forEachIndexed { idx, line ->
                if (line.contains("primaryClip?.getItemAt(0)") || line.contains("primaryClip!!.getItemAt(0)")) {
                    unsafeHits.add("${file.name}:${idx + 1}")
                }
            }
        }
        assertTrue("Unsafe primaryClip?.getItemAt(0) without itemCount check found: $unsafeHits", unsafeHits.isEmpty())
    }

    @Test
    fun solanaRpcClientDetectsPublicNodeIndexedBlockAndTranslatesBurnSimErrors() {
        assertTrue(SolanaRpcClient.isProviderRejectError(-32602, "Request blocked"))
        assertTrue(
            SolanaRpcClient.isProviderRejectError(
                -32602,
                "Indexed requests require a personal token. Get one at: https://www.allnodes.com/publicnode",
            ),
        )
        assertFalse(
            SolanaRpcClient.isProviderRejectError(
                -32002,
                "Transaction simulation failed: Error processing Instruction 0: custom program error: 0x1",
            ),
        )

        assertTrue(
            SolanaRpcClient.formatSimulationError("{\"InstructionError\":[0,{\"Custom\":17}]}", listOf("Error: Account is frozen"))
                .contains("frozen", ignoreCase = true),
        )
        assertTrue(
            SolanaRpcClient.formatSimulationError("{\"InstructionError\":[1,{\"Custom\":11}]}", listOf("Non-native account can only be closed if its balance is zero"))
                .contains("balance changed", ignoreCase = true),
        )
        assertTrue(SolanaRpcClient.DEVNET_USDC_MINT in SolanaRpcClient.PROTECTED_NEVER_BURN_MINTS)
    }

    @Test
    fun compactUsdNeverRoundsSubDollarDeltaToZero() {
        assertEquals("$0.13", com.vigilseeker.app.util.PriceFormatter.formatCompactUsd(0.134))
        assertEquals("<$0.01", com.vigilseeker.app.util.PriceFormatter.formatCompactUsd(0.004))
        assertEquals("$50", com.vigilseeker.app.util.PriceFormatter.formatCompactUsd(50.0))
        assertEquals("$1.5K", com.vigilseeker.app.util.PriceFormatter.formatCompactUsd(1_500.0))
    }

    @Test
    fun sgtMintValidatorEnforcesAuthorityGroupAndMetadataPointer() {
        // Real live Mainnet SGT member mint (BvaLsqrhyfrL89p4JmYUh9utnXLLY8PrnMafLCgkczYZ)
        assertTrue(
            SolanaRpcClient.isOfficialSgtMint(
                mintAuthority = SolanaRpcClient.SGT_MINT_AUTHORITY,
                tokenGroupMemberGroup = SolanaRpcClient.SGT_GROUP_ADDRESS,
                metadataPointerAddress = SolanaRpcClient.SGT_GROUP_ADDRESS,
            ),
        )
        // Reject spoofed Token-2022 mint missing official mintAuthority
        assertFalse(
            SolanaRpcClient.isOfficialSgtMint(
                mintAuthority = "11111111111111111111111111111111",
                tokenGroupMemberGroup = SolanaRpcClient.SGT_GROUP_ADDRESS,
                metadataPointerAddress = SolanaRpcClient.SGT_GROUP_ADDRESS,
            ),
        )
        // Reject spoofed Token-2022 mint missing official metadataPointer
        assertFalse(
            SolanaRpcClient.isOfficialSgtMint(
                mintAuthority = SolanaRpcClient.SGT_MINT_AUTHORITY,
                tokenGroupMemberGroup = SolanaRpcClient.SGT_GROUP_ADDRESS,
                metadataPointerAddress = "FakeMetadataAddress1111111111111111111111111",
            ),
        )
    }

    @Test
    fun assistScreenScannerExtractsCaFromMessyChatAndPrioritizesOverSocialChrome() {
        val messyChatScreen = listOf(
            "WhatsApp",
            "https://wa.me/628123456789",
            "https://t.me/some_alpha_group",
            "Grup Alpha: bro cek token ini DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263 katanya mau pump!!",
            "also check wallet toly.skr and https://jup-airdrop-claim.xyz/connect",
            "second ca JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
        )
        val targets = com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(messyChatScreen)
        assertTrue("Expected at least 4 prioritized targets, got $targets", targets.size == 4)
        assertEquals("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", targets[0])
        assertEquals("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", targets[1])
        assertEquals("toly.skr", targets[2])
        assertEquals("https://jup-airdrop-claim.xyz/connect", targets[3])
        assertFalse("Generic wa.me chrome must be ignored", targets.any { it.contains("wa.me") })
        assertFalse("Generic t.me chrome must be ignored", targets.any { it.contains("t.me") })
    }

    @Test
    fun assistScreenScannerParsesIndonesianAndEnglishVoiceCommands() {
        val cekBonk = com.vigilseeker.app.assist.AssistScreenScanner.parseVoiceCommand("hey vigil cek bonk dong")
        assertTrue(cekBonk is com.vigilseeker.app.assist.VoiceCommandIntent.AuditMint)
        assertEquals(
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
            (cekBonk as com.vigilseeker.app.assist.VoiceCommandIntent.AuditMint).mint,
        )
        assertFalse(cekBonk.autoBuy)

        val beliWif = com.vigilseeker.app.assist.AssistScreenScanner.parseVoiceCommand("beli wif sekarang")
        assertTrue(beliWif is com.vigilseeker.app.assist.VoiceCommandIntent.AuditMint)
        assertEquals(
            "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
            (beliWif as com.vigilseeker.app.assist.VoiceCommandIntent.AuditMint).mint,
        )
        assertTrue(beliWif.autoBuy)

        val searchUnknown = com.vigilseeker.app.assist.AssistScreenScanner.parseVoiceCommand("audit punch token")
        assertTrue(searchUnknown is com.vigilseeker.app.assist.VoiceCommandIntent.SearchTokenQuery)
        assertEquals("punch", (searchUnknown as com.vigilseeker.app.assist.VoiceCommandIntent.SearchTokenQuery).query)

        assertEquals(
            com.vigilseeker.app.assist.VoiceCommandIntent.ScanClipboard,
            com.vigilseeker.app.assist.AssistScreenScanner.parseVoiceCommand("scan clipboard"),
        )
        assertEquals(
            com.vigilseeker.app.assist.VoiceCommandIntent.Dismiss,
            com.vigilseeker.app.assist.AssistScreenScanner.parseVoiceCommand("tutup"),
        )
    }

    @Test
    fun assistScreenScannerReconstructsWrappedChatAndOcrContractAddresses() {
        // Real SMS / WhatsApp bubble wrap across 2 lines (single string with newline)
        val wrappedBubble = listOf(
            "Grup Alpha bro cek koin ini\nDezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB\n7YaB1pPB263 katanya mau pump",
        )
        val fromBubble = com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(wrappedBubble)
        assertEquals(listOf("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"), fromBubble)

        // Real ML Kit OCR split across two separate line elements
        val ocrLines = listOf(
            "Grup Alpha bro cek koin ini",
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYb",
            "KedZNsDvCN katanya mau pump",
        )
        val fromOcr = com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(ocrLines)
        assertEquals(listOf("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"), fromOcr)
    }

    @Test
    fun holdPowerScreenScannerRanksQrAndCaOverBarePumpFunAndManifestIsPlayProtectClean() {
        // Bare pump.fun homepage MUST NEVER hijack real CA or QR on screen!
        val rankedWithQr = com.vigilseeker.app.assist.AssistScreenScanner.combineAndRankScreenTargets(
            qrPayloads = listOf("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"),
            screenTexts = listOf("https://pump.fun", "https://pump.fun/board", "https://dexscreener.com/"),
        )
        assertEquals(listOf("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"), rankedWithQr)

        // Specific pump.fun/coin/<CA> URL extracts the embedded 32-byte CA cleanly
        val fromPumpCoin = com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(
            listOf("check https://pump.fun/coin/JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN right now"),
        )
        assertEquals(listOf("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"), fromPumpCoin)

        // Manifest stays 100% free of Play Protect high-risk sideload permissions
        val manifest = File(appMainDir(), "AndroidManifest.xml").readText()
        assertFalse(manifest.contains("BIND_ACCESSIBILITY_SERVICE"))
        assertFalse(manifest.contains("RECORD_AUDIO"))
        assertFalse(manifest.contains("FOREGROUND_SERVICE_MEDIA_PROJECTION"))
        assertFalse(manifest.contains("READ_SMS"))
        assertFalse(manifest.contains("RECEIVE_SMS"))
    }

    @Test
    fun telegramMultilineWrappingWhatsAppInvisibleCharsAndTileExitContract() {
        // 1. Exact 5-line wrapped Telegram Solana Pay bubble must unwrap intact (not cut off at '?')
        val telegramPayBlock = """
            Dinner (VIGIL Split)
            Friend 1: Rp 33.333 (1.81 USDC)
            Pay via Solana Pay:
            solana:C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB?
            amount=1.81&spl-
            token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v&re
            ference=DN2ukrDjXuypAU3QB8QrQDnvk12J2nqv69esDSAtmiNq&la
            bel=Dinner&message=Dinner%20%28Friend%201%29
        """.trimIndent()
        val payTargets = com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(listOf(telegramPayBlock))
        assertTrue(
            "Expected full unwrapped Solana Pay URI first, got $payTargets",
            payTargets.firstOrNull()?.contains("amount=1.81&spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v") == true,
        )

        // 2. 3-line wrapped Telegram OCR CA + prefixed line ("CA:...") stitches cleanly
        val threeLineOcr = listOf(
            "CA:DezXAZ8z7PnrnR",
            "Jjz3wXBoRgixCa6x",
            "jnB7YaB1pPB263 gas",
        )
        assertEquals(
            listOf("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"),
            com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(threeLineOcr),
        )

        // 3. WhatsApp invisible BiDi/zero-width chars, markdown bold, and scheme-less pump.fun URL
        val waText = "\u200E[23:05] Alpha: *pump.fun/coin/JUPyiwrYJFsk\u200BUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN*\u200F"
        assertEquals(
            listOf("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"),
            com.vigilseeker.app.assist.AssistScreenScanner.extractTargetsFromStrings(listOf(waText)),
        )

        // 4. Quick Settings Tile collapses control panel cleanly (BAL opt-in + unlockAndRun) & restores scan wave
        val tileSrc = File(appMainDir(), "java/com/vigilseeker/app/assist/VigilQuickTileService.kt").readText()
        assertTrue(tileSrc.contains("unlockAndRun"))
        assertTrue(tileSrc.contains("MODE_BACKGROUND_ACTIVITY_START_ALLOWED"))
        assertTrue(tileSrc.contains("EXTRA_SHOW_SCAN_SWEEP"))
        assertTrue(tileSrc.contains("EXTRA_TILE_BRIDGE_SCAN"))

        // 5. VoiceInteractionService pre-warms ML Kit OCR/QR and keeps ZXing off the main thread
        val assistSrc = File(appMainDir(), "java/com/vigilseeker/app/assist/VigilVoiceInteractionService.kt").readText()
        assertTrue(assistSrc.contains("warmUpMlKitModelsAsync"))
        assertTrue(assistSrc.contains("bgExecutor"))

        // 6. Wallet Portfolio Health gauge and Token Safety Seal share 1 modular VigilSafetySealRing (zero numeric score)
        val componentsSrc = File(appMainDir(), "java/com/vigilseeker/app/ui/components/VigilV6Components.kt").readText()
        val primitivesSrc = File(appMainDir(), "java/com/vigilseeker/app/ui/components/VigilDesignPrimitives.kt").readText()
        val tokenDossierSrc = File(appMainDir(), "java/com/vigilseeker/app/ui/components/TokenDossierSheet.kt").readText()
        val gaugeStart = componentsSrc.indexOf("fun VigilPortfolioHealthGauge")
        assertTrue("Expected VigilPortfolioHealthGauge in VigilV6Components.kt", gaugeStart >= 0)
        val gaugeSection = componentsSrc.substring(gaugeStart, (gaugeStart + 2400).coerceAtMost(componentsSrc.length))
        assertTrue(
            "Wallet health gauge must delegate to modular VigilSafetySealRing",
            gaugeSection.contains("VigilSafetySealRing("),
        )
        assertFalse(
            "Wallet health gauge must not render raw numeric score inside ring",
            gaugeSection.contains("text = \"\$clamped\""),
        )
        assertTrue(
            "Token dossier must share modular VigilSafetySealRing",
            tokenDossierSrc.contains("VigilSafetySealRing("),
        )
        assertTrue(
            "VigilSafetySealRing must render bespoke VigilSafetySealImage",
            primitivesSrc.contains("VigilSafetySealImage(riskLevel = riskLevel, size = sealSize)"),
        )

        // 7. Single modular NotificationHelper builder using unified brand logo color (#FF6A2B)
        val notifSrc = File(appMainDir(), "java/com/vigilseeker/app/util/NotificationHelper.kt").readText()
        assertEquals(
            "All notifications must share 1 modular NotificationCompat.Builder factory",
            1,
            Regex("NotificationCompat\\.Builder\\(").findAll(notifSrc).count(),
        )
        assertTrue(notifSrc.contains("BRAND_VERMILION = 0xFFFF6A2B.toInt()"))
        assertFalse("NotificationHelper must not tint app badge green", notifSrc.contains("0xFF1FC98E"))
        assertFalse("NotificationHelper must not tint app badge red", notifSrc.contains("0xFFFF4D5E"))

        // 8. Modular UI primitives & single-source-of-truth clipboard contract
        val linkSrc = File(appMainDir(), "java/com/vigilseeker/app/ui/screens/LinkInspectionScreen.kt").readText()
        val quickAuditSrc = File(appMainDir(), "java/com/vigilseeker/app/QuickAuditActivity.kt").readText()
        assertTrue("TokenDossierSheet must use VigilSecurityCheckRow", tokenDossierSrc.contains("VigilSecurityCheckRow("))
        assertTrue("LinkInspectionScreen must use VigilSecurityCheckRow", linkSrc.contains("VigilSecurityCheckRow("))
        assertTrue("QuickAuditActivity must use VigilSecurityCheckRow", quickAuditSrc.contains("VigilSecurityCheckRow("))

        val javaRoot = File(appMainDir(), "java/com/vigilseeker/app")
        val allKt = javaRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val rawClipboardFiles = allKt
            .filter { it.name != "VigilClipboard.kt" && it.readText().contains("CLIPBOARD_SERVICE") }
            .map { it.name }
        assertTrue(
            "All clipboard access must go through modular VigilClipboard; found raw CLIPBOARD_SERVICE in $rawClipboardFiles",
            rawClipboardFiles.isEmpty(),
        )
        val searchBarUsers = allKt
            .filter { it.name != "VigilDesignPrimitives.kt" && it.readText().contains("VigilSearchBar(") }
            .map { it.name }
        assertTrue(
            "Expected modular VigilSearchBar reused across >= 8 screens, found ${searchBarUsers.size}: $searchBarUsers",
            searchBarUsers.size >= 8,
        )
    }
}
