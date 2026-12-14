package com.vigilseeker.app

import com.funkatronics.encoders.Base58
import com.vigilseeker.app.data.DustTokenAccountItem
import com.vigilseeker.app.data.EmptyTokenAccountItem
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SplitBillMode
import com.vigilseeker.app.data.SplitBillParticipant
import com.vigilseeker.app.data.SplitBillSession
import com.vigilseeker.app.data.SplitPaymentStatus
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletTxKind
import com.vigilseeker.app.util.CsvStatementExporter
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SplitBillMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger

class PhaseNProductionSuiteTest {

    private fun appMainDir(): File {
        val candidates = listOf(
            File("src/main"),
            File("app/src/main"),
            File("android/app/src/main"),
        )
        return candidates.first { it.exists() && it.isDirectory }
    }

    private fun deterministicPubkey(seedByte: Int): String {
        val bytes = ByteArray(32) { idx -> ((seedByte * 31 + idx * 17 + 7) and 0xFF).toByte() }
        return Base58.encodeToString(bytes)
    }

    @Test
    fun solanaPayReferenceKeysAreDistinctOnCurveEd25519Points() {
        val generated = (1..12).map { SolanaRpcClient.generateSolanaPayReferencePubkey() }
        assertEquals(12, generated.toSet().size)
        generated.forEach { key ->
            val raw = Base58.decode(key)
            assertEquals(32, raw.size)
            assertTrue(
                "Reference key $key must lie on the Ed25519 curve",
                SolanaRpcClient.isOnEd25519Curve(raw),
            )
        }
    }

    @Test
    fun burnAndCloseAccountsTransactionBuildsValidWireTxAndBlocksProtectedMints() {
        val owner = deterministicPubkey(1)
        val blockhash = deterministicPubkey(2)
        val dustMint1 = deterministicPubkey(11)
        val dustAcct1 = deterministicPubkey(12)
        val dustMint2 = deterministicPubkey(13)
        val dustAcct2 = deterministicPubkey(14)
        val emptyMint1 = deterministicPubkey(15)
        val emptyAcct1 = deterministicPubkey(16)

        val dustItems = listOf(
            DustTokenAccountItem(
                tokenAccountAddress = dustAcct1,
                mint = dustMint1,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                lamports = 2_039_280L,
                rawAmount = "420000",
                decimals = 6,
                uiBalance = 0.42,
                valueUsd = 0.18,
                symbol = "DUST1",
                name = "Dust One",
            ),
            DustTokenAccountItem(
                tokenAccountAddress = dustAcct2,
                mint = dustMint2,
                programId = SolanaRpcClient.TOKEN_2022_PROGRAM_ID,
                lamports = 2_074_080L,
                rawAmount = "950000000",
                decimals = 9,
                uiBalance = 0.95,
                valueUsd = 0.04,
                symbol = "DUST2",
                name = "Dust Two",
            ),
        )
        val emptyItems = listOf(
            EmptyTokenAccountItem(
                tokenAccountAddress = emptyAcct1,
                mint = emptyMint1,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                lamports = 2_039_280L,
                symbol = "OLD",
                name = "Empty Token",
            ),
        )

        val wire = SolanaRpcClient.buildBurnAndCloseAccountsTransaction(
            feePayerBase58 = owner,
            emptyAccounts = emptyItems,
            dustAccounts = dustItems,
            recentBlockhashBase58 = blockhash,
        )
        assertTrue("Transaction must fit inside 1232-byte Solana MTU (${wire.size}B)", wire.size <= 1232)
        // Compact-u16 signature count = 1, followed by 64 zero bytes for wallet signature
        assertEquals(1, wire[0].toInt() and 0xFF)
        for (i in 1..64) {
            assertEquals(0, wire[i].toInt())
        }
        // Required signatures = 1
        assertEquals(1, wire[65].toInt() and 0xFF)

        // Protected assets (USDC, SOL, JitoSOL) must NEVER be burnable even if passed by caller
        val protectedAttempt = listOf(
            DustTokenAccountItem(
                tokenAccountAddress = deterministicPubkey(21),
                mint = VigilViewModel.USDC_MINT,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                lamports = 2_039_280L,
                rawAmount = "500000",
                decimals = 6,
                uiBalance = 0.50,
                valueUsd = 0.50,
                symbol = "USDC",
                name = "USD Coin",
            ),
        )
        var rejected = false
        try {
            SolanaRpcClient.buildBurnAndCloseAccountsTransaction(
                feePayerBase58 = owner,
                emptyAccounts = emptyList(),
                dustAccounts = protectedAttempt,
                recentBlockhashBase58 = blockhash,
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Protected mints like USDC must be hard-blocked from BurnChecked", rejected)
    }

    @Test
    fun solanaPaySplitBillUriAndTransfersEmbedReferencePubkeyOnChain() {
        val recipient = deterministicPubkey(31)
        val sender = deterministicPubkey(32)
        val blockhash = deterministicPubkey(33)
        val sourceAta = deterministicPubkey(34)
        val refKey = SolanaRpcClient.generateSolanaPayReferencePubkey()
        val refBytes = Base58.decode(refKey)

        val uri = QrCodeGenerator.buildSolanaPayUri(
            recipient = recipient,
            amountSol = 12.50,
            splTokenMint = VigilViewModel.USDC_MINT,
            referencePubkey = refKey,
            label = "VIGIL Split Bill (1/3)",
            message = "Dinner split #1",
        )
        assertTrue(uri.contains("spl-token=${VigilViewModel.USDC_MINT}"))
        assertTrue(uri.contains("reference=$refKey"))

        val parsed = SolanaInputParser.parse(uri) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull(parsed)
        assertEquals(recipient, parsed?.recipient)
        assertEquals(12.50, parsed?.amountSol ?: 0.0, 1e-6)
        assertEquals(VigilViewModel.USDC_MINT, parsed?.splToken)
        assertEquals(refKey, parsed?.reference)

        val solWire = SolanaRpcClient.buildSolTransferWithMemoTransaction(
            feePayerBase58 = sender,
            recipientBase58 = recipient,
            lamports = 50_000_000L,
            recentBlockhashBase58 = blockhash,
            memoText = "Split #1",
            referencePubkeyBase58 = refKey,
        )
        assertTrue(
            "SOL transfer wire bytes must embed the 32-byte Solana Pay reference key",
            containsSubArray(solWire, refBytes),
        )

        val splWire = SolanaRpcClient.buildSplTokenTransferTransaction(
            senderBase58 = sender,
            recipientOwnerBase58 = recipient,
            mintBase58 = VigilViewModel.USDC_MINT,
            sourceTokenAccountBase58 = sourceAta,
            tokenProgramBase58 = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
            rawAmount = BigInteger.valueOf(12_500_000L),
            decimals = 6,
            createRecipientAta = false,
            recentBlockhashBase58 = blockhash,
            memoText = "Split #1",
            referencePubkeyBase58 = refKey,
        )
        assertTrue(
            "SPL transfer wire bytes must embed the 32-byte Solana Pay reference key",
            containsSubArray(splWire, refBytes),
        )
    }

    @Test
    fun inputParserClassifiesBlinksPhishingUrlsAndPreservesDexMintExtraction() {
        val blinkDirect = SolanaInputParser.parse("solana-action:https://jup.ag/api/actions/swap")
        assertTrue(blinkDirect is ParsedSolanaTarget.WebOrBlinkUrl && blinkDirect.isBlink)

        val dialBlink = SolanaInputParser.parse("https://dial.to/?action=solana-action%3Ahttps%3A%2F%2F sanctum.so%2Fstake".replace(" ", ""))
        assertTrue(dialBlink is ParsedSolanaTarget.WebOrBlinkUrl && dialBlink.isBlink)

        val lookalikePhish = SolanaInputParser.parse("Claim now at https://jup1ter.ag/claim-airdrop before epoch ends!")
        assertTrue(lookalikePhish is ParsedSolanaTarget.WebOrBlinkUrl)
        assertEquals("https://jup1ter.ag/claim-airdrop", (lookalikePhish as ParsedSolanaTarget.WebOrBlinkUrl).url)

        // Direct DEX token links must STILL extract the token mint directly for 1-tap TokenDossier audit
        val pumpMint = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        val pumpParsed = SolanaInputParser.parse("https://pump.fun/$pumpMint")
        assertTrue(pumpParsed is ParsedSolanaTarget.Address)
        assertEquals(pumpMint, (pumpParsed as ParsedSolanaTarget.Address).base58)

        val jupMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
        val dexParsed = SolanaInputParser.parse("https://dexscreener.com/solana/$jupMint")
        assertTrue(dexParsed is ParsedSolanaTarget.Address)
        assertEquals(jupMint, (dexParsed as ParsedSolanaTarget.Address).base58)
    }

    @Test
    fun csvStatementExporterProducesStrictRfc4180Output() {
        val wallet = deterministicPubkey(44)
        val sig = deterministicPubkey(45)
        val csv = CsvStatementExporter.formatHistoryCsv(
            walletAddress = wallet,
            cluster = "mainnet",
            items = listOf(
                WalletHistoryItem(
                    signature = sig,
                    blockTimeMs = 1_765_000_000_000L,
                    status = "Confirmed",
                    kind = WalletTxKind.SEND,
                    title = "Sent USDC, \"Split Bill\"",
                    subtitle = "To friend.skr",
                    primarySymbol = "USDC",
                    primaryMint = VigilViewModel.USDC_MINT,
                    primaryImageUrl = null,
                    primaryDelta = -12.5,
                    primaryUsdValue = 12.5,
                    secondarySymbol = null,
                    secondaryMint = null,
                    secondaryDelta = null,
                    counterparty = "friend.skr",
                    protocol = "Solana Pay",
                    feeSol = 0.000005,
                    memo = "Pizza, drinks & \"tip\"",
                    network = "mainnet",
                    explorerUrl = "https://solscan.io/tx/$sig",
                ),
            ),
        )
        val lines = csv.trimEnd().lines()
        assertEquals(2, lines.size)
        assertEquals(17, lines[0].split(',').size)
        assertTrue(lines[1].contains("\"Sent USDC, \"\"Split Bill\"\"\""))
        assertTrue(lines[1].contains("\"Pizza, drinks & \"\"tip\"\"\""))
        assertEquals(17, parseRfc4180Row(lines[1]).size)
    }

    @Test
    fun minContextSlotCalculationGuardsPhantomSchemaAndRpcLag() {
        // Normal Mainnet/Devnet slot applies a small lag cushion without overflowing Int
        assertEquals(481_220_285, SolanaRpcClient.computeSafeMinContextSlot(481_220_301L, null))
        assertEquals(532_812_351, SolanaRpcClient.computeSafeMinContextSlot(532_812_367L, null))
        // Very small slot clamps cleanly to 0 (never negative)
        assertEquals(0, SolanaRpcClient.computeSafeMinContextSlot(10L, null))
        // Transient RPC failure reuses cached slot, or falls back to 0 (never null)
        assertEquals(481_000_000, SolanaRpcClient.computeSafeMinContextSlot(null, 481_000_000))
        assertEquals(0, SolanaRpcClient.computeSafeMinContextSlot(null, null))
        // Far-future >32-bit slot clamps safely to Int.MAX_VALUE
        assertEquals(Int.MAX_VALUE, SolanaRpcClient.computeSafeMinContextSlot(3_000_000_000L, null))
    }

    @Test
    fun splitBillMathGuaranteesExactPennyAndRupiahConservation() {
        // $10.00 split 3 ways -> [$3.34, $3.33, $3.33] summing to exact $10.00 (host absorbs extra cent)
        val usdShares = SplitBillMath.splitEqually(BigDecimal("10.00"), 3, "USD")
        assertEquals(3, usdShares.size)
        assertEquals(BigDecimal("3.34"), usdShares[0])
        assertEquals(BigDecimal("3.33"), usdShares[1])
        assertEquals(BigDecimal("3.33"), usdShares[2])
        assertEquals(BigDecimal("10.00"), usdShares.reduce { a, b -> a.add(b) })

        // Rp 100,000 + 10% tip = Rp 110,000 split 3 ways -> [36667, 36667, 36666] summing to exact 110000
        val idrTotal = SplitBillMath.computeTotalWithTip(BigDecimal("100000"), 10, "IDR")
        assertEquals(BigDecimal("110000"), idrTotal)
        val idrShares = SplitBillMath.splitEqually(idrTotal, 3, "IDR")
        assertEquals(BigDecimal("36667"), idrShares[0])
        assertEquals(BigDecimal("36667"), idrShares[1])
        assertEquals(BigDecimal("36666"), idrShares[2])
        assertEquals(BigDecimal("110000"), idrShares.reduce { a, b -> a.add(b) })

        // Custom exact split validation (under-allocated, over-allocated, exact match)
        val remUnder = SplitBillMath.computeCustomRemaining(
            BigDecimal("100.00"),
            listOf(BigDecimal("40.00"), BigDecimal("35.00")),
            "USD",
        )
        assertEquals(BigDecimal("25.00"), remUnder)
        val remExact = SplitBillMath.computeCustomRemaining(
            BigDecimal("100.00"),
            listOf(BigDecimal("40.00"), BigDecimal("35.00"), BigDecimal("25.00")),
            "USD",
        )
        assertEquals(0, remExact.compareTo(BigDecimal.ZERO))
    }

    @Test
    fun splitBillShareableHttpsLinkRoundTripsAndDualLayerAutoDetectionWorks() {
        val host = deterministicPubkey(51)
        val ref1 = SolanaRpcClient.generateSolanaPayReferencePubkey()
        val ref2 = SolanaRpcClient.generateSolanaPayReferencePubkey()

        // 1. Clickable HTTPS /pay link parses back cleanly into SolanaPayUri (for Android App Links)
        val payUrl = SplitBillMath.buildShareablePayUrl(
            recipientWallet = host,
            tokenAmount = 1.81,
            tokenSymbol = "USDC",
            referencePubkey = ref1,
            billTitle = "Dinner",
            participantLabel = "Friend 1",
            fiatDisplay = "Rp 33.333",
            cluster = "mainnet",
        )
        assertTrue(payUrl.startsWith("https://vigil.dejanmna.my.id/pay?"))
        val parsed = SolanaInputParser.parse(payUrl) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull("HTTPS /pay link must parse directly into SolanaPayUri", parsed)
        assertEquals(host, parsed?.recipient)
        assertEquals(1.81, parsed?.amountSol ?: 0.0, 1e-6)
        assertEquals(SolanaRpcClient.MAINNET_USDC_MINT, parsed?.splToken)
        assertEquals(ref1, parsed?.reference)
        assertEquals("Dinner (Friend 1)", parsed?.memo)

        // 2. Dual-layer auto-detection: Layer 2 catches direct Phantom/Solflare transfer WITHOUT reference key
        val createdAt = 1_765_000_000_000L
        val session = SplitBillSession(
            id = "split_test",
            title = "Dinner",
            hostWalletAddress = host,
            cluster = "mainnet",
            currencyCode = "IDR",
            subtotalFiat = 100_000.0,
            tipPercent = 0,
            totalFiat = 100_000.0,
            tokenSymbol = "USDC",
            splitMode = SplitBillMode.EQUAL,
            includeHostShare = true,
            participants = listOf(
                SplitBillParticipant(1, "You", "", isHost = true, fiatAmount = 33_334.0, tokenAmount = 1.81, status = SplitPaymentStatus.CASH, isPaid = true),
                SplitBillParticipant(2, "Friend 1", ref1, isHost = false, fiatAmount = 33_333.0, tokenAmount = 1.81, status = SplitPaymentStatus.UNPAID, isPaid = false),
                SplitBillParticipant(3, "Friend 2", ref2, isHost = false, fiatAmount = 33_333.0, tokenAmount = 1.81, status = SplitPaymentStatus.UNPAID, isPaid = false),
            ),
            createdAtMs = createdAt,
        )

        val oldTxBeforeBill = SolanaRpcClient.IncomingSplitTransfer(
            signature = "sig_old_before_bill_111111111111111111111111111111111111",
            receivedAmount = 1.81,
            blockTimeMs = createdAt - 600_000L, // 10 min before bill created -> MUST BE IGNORED
        )
        val phantomDirectTx = SolanaRpcClient.IncomingSplitTransfer(
            signature = "sig_phantom_direct_2222222222222222222222222222222222222",
            receivedAmount = 1.81,
            blockTimeMs = createdAt + 15_000L,
            accountKeys = emptySet(), // No reference key attached!
        )

        // First payment should settle ONLY 1 friend (Friend 1), never double-marking Friend 2
        val firstPass = SplitBillMath.matchIncomingTransfersToUnpaid(
            session = session,
            referenceHits = emptyMap(),
            incomingTransfers = listOf(oldTxBeforeBill, phantomDirectTx),
            alreadyClaimedSignatures = emptySet(),
            preferredReference = ref1,
        )
        assertEquals(1, firstPass.size)
        assertEquals(ref1 to phantomDirectTx.signature, firstPass[0])

        // Second distinct payment (with reference key or direct transfer) settles Friend 2 cleanly
        val secondPass = SplitBillMath.matchIncomingTransfersToUnpaid(
            session = session.copy(
                participants = session.participants.map {
                    if (it.referencePubkey == ref1) it.copy(status = SplitPaymentStatus.ON_CHAIN, isPaid = true, signature = phantomDirectTx.signature)
                    else it
                },
            ),
            referenceHits = mapOf(ref2 to "sig_vigil_ref_333333333333333333333333333333333333333333"),
            incomingTransfers = listOf(phantomDirectTx),
            alreadyClaimedSignatures = setOf(phantomDirectTx.signature),
        )
        assertEquals(1, secondPass.size)
        assertEquals(ref2, secondPass[0].first)
    }

    @Test
    fun devnetV2MirrorDerivationAndMemoParserMatchWorkerExactly() {
        // Real on-chain Devnet mirror mint verified from live Devnet tx (Punch / NV2RYH954cTJ3ckFUpvfqaQXU4ARqqDH3562nFSpump)
        val vaultPubkey = "EGe8h1TZoSUp11G4tx58nY51kQZGrLmcDqZRr7zNsaJC"
        val punchMainnet = "NV2RYH954cTJ3ckFUpvfqaQXU4ARqqDH3562nFSpump"
        val expectedDevnet = "8V4NKSWmh3XZ1GdryYRqk1STaJeZUYNMhoQLU7JWmgoz"

        val derived = SolanaRpcClient.deriveDevnetMirrorMint(punchMainnet, vaultPubkey)
        assertEquals(expectedDevnet, derived)

        val rpcMemo = "[98] VIGIL_M2:$expectedDevnet:$punchMainnet"
        assertEquals(punchMainnet, SolanaRpcClient.parseDevnetMirrorMemo(rpcMemo, expectedDevnet))
        assertEquals(null, SolanaRpcClient.parseDevnetMirrorMemo(rpcMemo, deterministicPubkey(99)))
    }

    @Test
    fun mechanicalAntiSlopAndUniversalBrandNeutralityAudit() {
        val mainDir = appMainDir()
        val javaRoot = File(mainDir, "java")
        val ktFiles = javaRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Expected Kotlin source files", ktFiles.size >= 25)

        val bannedOemRegex = Regex("""\"[^\"]*(Xiaomi|HyperOS|MIUI|Redmi|Poco)[^\"]*\"""" , RegexOption.IGNORE_CASE)
        ktFiles.forEach { file ->
            val src = file.readText()
            assertFalse(
                "Stock Material Icons import forbidden in ${file.name}",
                src.contains("androidx.compose.material.icons"),
            )
            val stringOnly = src.lines()
                .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
                .joinToString("\n")
            assertFalse(
                "Device-brand-specific UI copy forbidden in ${file.name}",
                bannedOemRegex.containsMatchIn(stringOnly),
            )
        }

        val phaseNUiFiles = listOf(
            "java/com/vigilseeker/app/ui/screens/SolEarnScreen.kt",
            "java/com/vigilseeker/app/ui/screens/SafeHavenSweepScreen.kt",
            "java/com/vigilseeker/app/ui/screens/LinkInspectionScreen.kt",
            "java/com/vigilseeker/app/ui/screens/WalletWatchSection.kt",
            "java/com/vigilseeker/app/ui/components/PayReceiveSheets.kt",
            "java/com/vigilseeker/app/ui/components/SetExitPlanSheet.kt",
            "java/com/vigilseeker/app/ui/components/SplitBillExperience.kt",
            "java/com/vigilseeker/app/ui/components/WalletCleanupSheet.kt",
            "java/com/vigilseeker/app/ui/components/WidgetPreviewSheet.kt",
        )
        val stringLiteralRegex = Regex("\"([^\"\\\\]|\\\\.)*\"")
        phaseNUiFiles.forEach { relPath ->
            val f = File(mainDir, relPath)
            assertTrue("Missing $relPath", f.exists())
            val codeWithoutComments = f.readLines()
                .filterNot { line ->
                    val t = line.trimStart()
                    t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
                }
                .joinToString("\n")
            stringLiteralRegex.findAll(codeWithoutComments).forEach { match ->
                val lit = match.value
                assertFalse("Banned middot in ${f.name}: $lit", lit.contains('·'))
                assertFalse("Banned bullet dot in ${f.name}: $lit", lit.contains('•'))
                assertFalse("Banned em-dash in ${f.name}: $lit", lit.contains('—'))
            }
        }
    }

    @Test
    fun extractFirstSignatureParsesSingleAndMultiSignerTransactionsAndRejectsUnsigned() {
        val sig1 = ByteArray(64) { i -> (i + 1).toByte() }
        val sig2 = ByteArray(64) { i -> (100 + i).toByte() }
        val msgStub = byteArrayOf(1, 0, 1, 2, 3, 4)

        // 1-signer signed transaction
        val singleTx = byteArrayOf(1) + sig1 + msgStub
        val extracted1 = SolanaRpcClient.extractFirstSignatureBytes(singleTx)
        assertNotNull(extracted1)
        assertTrue(sig1.contentEquals(extracted1!!))
        assertEquals(
            com.funkatronics.encoders.Base58.encodeToString(sig1),
            SolanaRpcClient.extractFirstSignatureBase58(singleTx),
        )

        // 2-signer signed transaction (e.g., Devnet swap with user + vault signatures)
        val multiTx = byteArrayOf(2) + sig1 + sig2 + msgStub
        val extracted2 = SolanaRpcClient.extractFirstSignatureBytes(multiTx)
        assertNotNull(extracted2)
        assertTrue(sig1.contentEquals(extracted2!!))

        // Unsigned (all-zero primary signature) must return null
        val unsignedTx = byteArrayOf(2) + ByteArray(64) + sig2 + msgStub
        assertNull(SolanaRpcClient.extractFirstSignatureBytes(unsignedTx))
        assertNull(SolanaRpcClient.extractFirstSignatureBytes(byteArrayOf(1, 2, 3)))
    }

    private fun containsSubArray(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    private fun parseRfc4180Row(line: String): List<String> {
        val cells = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"')
                    i += 2
                }
                c == '"' -> {
                    inQuotes = !inQuotes
                    i++
                }
                !inQuotes && c == ',' -> {
                    cells += sb.toString()
                    sb.setLength(0)
                    i++
                }
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        cells += sb.toString()
        return cells
    }
}
