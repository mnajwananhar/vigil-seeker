package com.vigilseeker.app

import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.LimitOrderDirection
import com.vigilseeker.app.data.LimitOrderEngine
import com.vigilseeker.app.data.OnChainRecipientAccountProbe
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SendFirewallEvaluator
import com.vigilseeker.app.data.SendFirewallStatus
import com.vigilseeker.app.data.SmartMoneyOverlapEngine
import com.vigilseeker.app.data.SwapTokenAsset
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.data.WalletTxKind
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedSafetyVerdict
import com.vigilseeker.app.data.WatchedTokenSafety
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.widget.VigilWidgetActionReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionUsefulnessEnginesTest {

    private val solAsset = SwapTokenAsset(
        mint = "So11111111111111111111111111111111111111112",
        symbol = "SOL",
        name = "Solana",
        decimals = 9,
        priceUsd = 60.0,
    )
    private val usdcAsset = SwapTokenAsset(
        mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        symbol = "USDC",
        name = "USD Coin",
        decimals = 6,
        priceUsd = 1.0,
    )
    private val jupAsset = SwapTokenAsset(
        mint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
        symbol = "JUP",
        name = "Jupiter",
        decimals = 6,
        priceUsd = 0.50,
    )

    // ---- 1. Jupiter Trigger Limit Order Engine ----

    @Test
    fun limitOrder_validTakeProfitSell_computesExactBigDecimalAmounts() {
        val eval = LimitOrderEngine.evaluate(
            cluster = "mainnet",
            payAsset = solAsset,
            receiveAsset = usdcAsset,
            payAmountText = "1.5",
            targetPriceText = "90",
            payPriceUsd = 60.0,
            receivePriceUsd = 1.0,
            payBalance = 2.0,
            solBalance = 2.0,
            walletConnected = true,
            isPayingSol = true,
        )
        assertEquals(LimitOrderDirection.TAKE_PROFIT_SELL, eval.direction)
        assertTrue(eval.canSubmit)
        assertFalse(eval.isImmediateFillTrap)
        assertEquals("1500000000", eval.makingAmountRaw)
        assertEquals("135000000", eval.takingAmountRaw) // 1.5 SOL * $90 = 135 USDC (6 decimals)
        assertEquals(50.0, eval.deltaFromMarketPct, 0.01)
    }

    @Test
    fun limitOrder_belowMarketSell_isBlockedAsImmediateFillTrap() {
        val eval = LimitOrderEngine.evaluate(
            cluster = "mainnet",
            payAsset = solAsset,
            receiveAsset = usdcAsset,
            payAmountText = "1",
            targetPriceText = "45", // Below $60 market: would fill immediately, NOT a stop-loss!
            payPriceUsd = 60.0,
            receivePriceUsd = 1.0,
            payBalance = 2.0,
            solBalance = 2.0,
            walletConnected = true,
            isPayingSol = true,
        )
        assertFalse(eval.canSubmit)
        assertTrue(eval.isImmediateFillTrap)
        assertTrue(eval.validationError.orEmpty().contains("Exit Plans", ignoreCase = true))
    }

    @Test
    fun limitOrder_buyTheDip_acceptsBelowMarketAndBlocksAboveMarket() {
        val validDip = LimitOrderEngine.evaluate(
            cluster = "mainnet",
            payAsset = usdcAsset,
            receiveAsset = jupAsset,
            payAmountText = "50",
            targetPriceText = "0.40", // Below $0.50 live -> 125 JUP
            payPriceUsd = 1.0,
            receivePriceUsd = 0.50,
            payBalance = 100.0,
            solBalance = 0.2,
            walletConnected = true,
            isPayingSol = false,
        )
        assertEquals(LimitOrderDirection.BUY_THE_DIP, validDip.direction)
        assertTrue(validDip.canSubmit)
        assertEquals("50000000", validDip.makingAmountRaw)
        assertEquals("125000000", validDip.takingAmountRaw)

        val badAboveMarketBuy = LimitOrderEngine.evaluate(
            cluster = "mainnet",
            payAsset = usdcAsset,
            receiveAsset = jupAsset,
            payAmountText = "50",
            targetPriceText = "0.65", // Above $0.50 live -> instant fill trap!
            payPriceUsd = 1.0,
            receivePriceUsd = 0.50,
            payBalance = 100.0,
            solBalance = 0.2,
            walletConnected = true,
            isPayingSol = false,
        )
        assertFalse(badAboveMarketBuy.canSubmit)
        assertTrue(badAboveMarketBuy.isImmediateFillTrap)
    }

    @Test
    fun limitOrder_rejectsBelowFiveUsdAndDevnet() {
        val tiny = LimitOrderEngine.evaluate(
            cluster = "mainnet",
            payAsset = usdcAsset,
            receiveAsset = solAsset,
            payAmountText = "3",
            targetPriceText = "50",
            payPriceUsd = 1.0,
            receivePriceUsd = 60.0,
            payBalance = 50.0,
            solBalance = 0.2,
            walletConnected = true,
            isPayingSol = false,
        )
        assertFalse(tiny.canSubmit)
        assertTrue(tiny.belowMinOrderUsd)

        val devnet = LimitOrderEngine.evaluate(
            cluster = "devnet",
            payAsset = solAsset,
            receiveAsset = usdcAsset,
            payAmountText = "1",
            targetPriceText = "90",
            payPriceUsd = 60.0,
            receivePriceUsd = 1.0,
            payBalance = 2.0,
            solBalance = 2.0,
            walletConnected = true,
            isPayingSol = true,
        )
        assertFalse(devnet.canSubmit)
        assertTrue(devnet.validationError.orEmpty().contains("Mainnet", ignoreCase = true))
    }

    // ---- 2. Send Firewall (Anti-Poisoning + Burn Blocker) ----

    @Test
    fun sendFirewall_detectsAddressPoisoningAndExcludesDustSpamFromTrustedRefs() {
        val ownWallet = "C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB"
        val realFriend = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"
        val poisonVanity = "9WzDXw99999999999999999999999999999999YtAWWM" // Matches first 6 & last 6, middle altered!
        val dustSpammer = "5Spam11111111111111111111111111111111111Spam"

        val contacts = listOf(
            AddressBookContact(
                id = "c1",
                name = "Alice",
                addressOrDomain = realFriend,
                resolvedAddress = realFriend,
            ),
        )
        val history = listOf(
            // Tiny 0.000001 SOL dust spam from poisoner MUST NOT become a trusted address!
            WalletHistoryItem(
                signature = "sig_dust",
                blockTimeMs = 1_700_000_000_000L,
                status = "Confirmed",
                kind = WalletTxKind.RECEIVE,
                title = "Received SOL",
                subtitle = "From spam",
                primarySymbol = "SOL",
                primaryMint = solAsset.mint,
                primaryImageUrl = null,
                primaryDelta = 0.000001,
                primaryUsdValue = 0.00006,
                secondarySymbol = null,
                secondaryMint = null,
                secondaryDelta = null,
                counterparty = dustSpammer,
                protocol = null,
                feeSol = 0.000005,
                memo = null,
                network = "mainnet",
                explorerUrl = "https://solscan.io/tx/sig_dust",
            ),
        )

        val trusted = SendFirewallEvaluator.buildTrustedReferences(
            ownWallet = ownWallet,
            contacts = contacts,
            watchedWallets = emptyList(),
            ownHistory = history,
        )
        assertFalse(trusted.any { it.address == dustSpammer })

        val poisonReport = SendFirewallEvaluator.evaluate(
            targetAddress = poisonVanity,
            ownWallet = ownWallet,
            trusted = trusted,
            probe = OnChainRecipientAccountProbe(
                address = poisonVanity,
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
        assertEquals("Alice", poisonReport.poisonedLookalikeLabel)

        // Exact friend match is SAFE_CONTACT, NOT poisoning!
        val safeReport = SendFirewallEvaluator.evaluate(
            targetAddress = realFriend,
            ownWallet = ownWallet,
            trusted = trusted,
            probe = OnChainRecipientAccountProbe(
                address = realFriend,
                exists = true,
                lamports = 500_000_000L,
                ownerProgram = SendFirewallEvaluator.SYSTEM_PROGRAM_ID,
                executable = false,
                parsedType = null,
                tokenAccountOwner = null,
                hasPastTransactions = true,
                probeSucceeded = true,
            ),
        )
        assertEquals(SendFirewallStatus.SAFE_CONTACT, safeReport.status)
        assertFalse(safeReport.isHardBlocked)
        assertFalse(safeReport.requiresExplicitAck)
    }

    @Test
    fun sendFirewall_hardBlocksMintProgramAndSuggestsOwnerForTokenAccount() {
        val ownWallet = "C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB"
        val ownerWallet = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"

        val mintReport = SendFirewallEvaluator.evaluate(
            targetAddress = usdcAsset.mint,
            ownWallet = ownWallet,
            trusted = emptyList(),
            probe = OnChainRecipientAccountProbe(
                address = usdcAsset.mint,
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

        val ataAddr = "7TokenAcc11111111111111111111111111111111111"
        val ataReport = SendFirewallEvaluator.evaluate(
            targetAddress = ataAddr,
            ownWallet = ownWallet,
            trusted = emptyList(),
            probe = OnChainRecipientAccountProbe(
                address = ataAddr,
                exists = true,
                lamports = 2_039_280L,
                ownerProgram = SendFirewallEvaluator.SPL_TOKEN_PROGRAM_ID,
                executable = false,
                parsedType = "account",
                tokenAccountOwner = ownerWallet,
                hasPastTransactions = true,
                probeSucceeded = true,
            ),
        )
        assertEquals(SendFirewallStatus.BLOCKED_TOKEN_ACCOUNT, ataReport.status)
        assertTrue(ataReport.isHardBlocked)
        assertEquals(ownerWallet, ataReport.suggestedOwnerWallet)

        val offlineReport = SendFirewallEvaluator.evaluate(
            targetAddress = ownerWallet,
            ownWallet = ownWallet,
            trusted = emptyList(),
            probe = null,
        )
        assertEquals(SendFirewallStatus.CAUTION_UNVERIFIED_OFFLINE, offlineReport.status)
        assertFalse(offlineReport.isHardBlocked)

        val unfundedReport = SendFirewallEvaluator.evaluate(
            targetAddress = ownerWallet,
            ownWallet = ownWallet,
            trusted = emptyList(),
            probe = OnChainRecipientAccountProbe(
                address = ownerWallet,
                exists = false,
                lamports = 0L,
                ownerProgram = null,
                executable = false,
                parsedType = null,
                tokenAccountOwner = null,
                hasPastTransactions = false,
                probeSucceeded = true,
            ),
        )
        assertEquals(SendFirewallStatus.CAUTION_UNFUNDED_WALLET, unfundedReport.status)
        assertNotNull(unfundedReport.minRentSolRequired)
    }

    // ---- 3. Smart Money Overlap Engine ----

    @Test
    fun smartMoneyOverlap_filtersStablesAndScamAirdropsWhileSurfacingRealSharedHoldings() {
        val w1 = WatchedWallet(id = "1", address = "Wallet11111111111111111111111111111111111111", label = "WhaleA")
        val w2 = WatchedWallet(id = "2", address = "Wallet22222222222222222222222222222222222222", label = "WhaleB")
        val renderMint = "rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof"
        val scamAirdropMint = "ScamDrop111111111111111111111111111111111111"

        fun makeHolding(
            mint: String,
            symbol: String,
            usd: Double,
            liq: Double,
            risk: RiskLevel = RiskLevel.LOW,
            verified: Boolean = true,
            isSol: Boolean = false,
        ) = WalletHoldingXray(
            mint = mint,
            symbol = symbol,
            name = symbol,
            imageUrl = null,
            decimals = 6,
            balance = 100.0,
            priceUsd = usd / 100.0,
            valueUsd = usd,
            priceChange24h = 4.2,
            liquidityUsd = liq,
            riskScore = if (risk == RiskLevel.CRITICAL) 95 else 10,
            healthScore = if (risk == RiskLevel.CRITICAL) 5 else 90,
            riskLevel = risk,
            isNativeSol = isSol,
            isVerified = verified,
            isSpamOrDust = false,
        )

        val p1 = WalletXrayResult(
            address = w1.address,
            network = "mainnet",
            solBalance = 100.0,
            solValueUsd = 6000.0,
            totalValueUsd = 10000.0,
            portfolioHealthScore = 95,
            highRiskCount = 0,
            tokenCount = 4,
            holdings = listOf(
                makeHolding(solAsset.mint, "SOL", 6000.0, 50_000_000.0, isSol = true),
                makeHolding(usdcAsset.mint, "USDC", 2000.0, 50_000_000.0),
                makeHolding(renderMint, "RENDER", 1500.0, 5_000_000.0),
                makeHolding(scamAirdropMint, "SCAM", 500.0, 120.0, risk = RiskLevel.CRITICAL, verified = false),
            ),
            attribution = "Market data by CoinGecko",
        )
        val p2 = p1.copy(
            address = w2.address,
            holdings = listOf(
                makeHolding(solAsset.mint, "SOL", 3000.0, 50_000_000.0, isSol = true),
                makeHolding(usdcAsset.mint, "USDC", 1000.0, 50_000_000.0),
                makeHolding(renderMint, "RENDER", 2500.0, 5_000_000.0),
                makeHolding(scamAirdropMint, "SCAM", 500.0, 120.0, risk = RiskLevel.CRITICAL, verified = false),
            ),
        )

        val signals = SmartMoneyOverlapEngine.compute(
            watchedWallets = listOf(w1, w2),
            portfolios = mapOf(w1.address to p1, w2.address to p2),
            watchEvents = listOf(
                WatchedWalletEvent(
                    id = "ev1",
                    signature = "s1",
                    walletAddress = w1.address,
                    walletLabel = "WhaleA",
                    isOwnWallet = false,
                    blockTimeMs = 1_700_000_000_000L,
                    actionKind = WatchedActionKind.BUY,
                    headline = "Bought RENDER",
                    detailLine = "Swapped USDC to RENDER",
                    targetMint = renderMint,
                    targetSymbol = "RENDER",
                    targetImageUrl = null,
                    targetAmount = 50.0,
                    quoteMint = usdcAsset.mint,
                    quoteSymbol = "USDC",
                    quoteAmount = 200.0,
                    usdValue = 200.0,
                    protocol = "Jupiter",
                    counterparty = null,
                    explorerUrl = "https://solscan.io/tx/s1",
                    safety = WatchedTokenSafety(
                        mint = renderMint,
                        symbol = "RENDER",
                        verdict = WatchedSafetyVerdict.CLEAR,
                        riskLevel = RiskLevel.LOW,
                        riskScore = 10,
                        liquidityUsd = 5_000_000.0,
                        marketCapUsd = 1_000_000_000.0,
                        canSell = true,
                        roundTripLossPct = 0.3,
                        summary = "Clear",
                    ),
                    allowQuickBuy = true,
                ),
            ),
            nowMs = 1_700_000_100_000L,
        )

        // ONLY RENDER should survive (SOL, USDC excluded as base settlement; SCAM excluded as CRITICAL/illiquid!)
        assertEquals(1, signals.size)
        val top = signals.first()
        assertEquals("RENDER", top.symbol)
        assertEquals(listOf("WhaleA", "WhaleB"), top.holdingWalletLabels)
        assertEquals(4000.0, top.combinedValueUsd, 0.01)
        assertTrue(top.isRecentAccumulation)
        assertNull(signals.firstOrNull { it.symbol == "SOL" || it.symbol == "USDC" || it.symbol == "SCAM" })
    }

    // ---- 4. Live Pentest Security Hardening Regressions ----

    @Test
    fun securityHardening_pinEscalationWidgetThrottleAndSolanaPaySanitization() {
        // 1. Escalating PIN lockout durations survive repeated brute-force rounds
        assertEquals(30_000L, AppSecurityStore.lockoutDurationForStrike(1))
        assertEquals(120_000L, AppSecurityStore.lockoutDurationForStrike(2))
        assertEquals(300_000L, AppSecurityStore.lockoutDurationForStrike(3))
        assertEquals(900_000L, AppSecurityStore.lockoutDurationForStrike(4))

        // 2. Internal widget refresh receiver enforces >= 20s anti-spam cooldown
        assertTrue(VigilWidgetActionReceiver.shouldAllowNetworkRefresh(0L, 1_000L))
        assertFalse(VigilWidgetActionReceiver.shouldAllowNetworkRefresh(10_000L, 25_000L))
        assertTrue(VigilWidgetActionReceiver.shouldAllowNetworkRefresh(10_000L, 30_000L))

        // 3. Solana Pay parser rejects overflow / negative / NaN amounts and strips CRLF control chars
        val overflow = SolanaInputParser.parse(
            "solana:C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB?amount=1e308&label=Bank%0A%0DFake&memo=Line1%0D%0ALine2",
        ) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull(overflow)
        assertNull(overflow!!.amountSol)
        assertFalse(overflow.label.orEmpty().contains("\n"))
        assertFalse(overflow.memo.orEmpty().contains("\r"))

        val negative = SolanaInputParser.parse(
            "solana:C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB?amount=-50",
        ) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull(negative)
        assertNull(negative!!.amountSol)

        val validPay = SolanaInputParser.parse(
            "solana:C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB?amount=1.25",
        ) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull(validPay)
        assertEquals(1.25, validPay!!.amountSol!!, 0.0001)

        // 4. Extreme token quantity & percent formatting stays compact
        assertEquals("730.01B", PriceFormatter.formatTokenQty(730_010_000_000.0))
        assertEquals("1.50T", PriceFormatter.formatTokenQty(1_500_000_000_000.0))
        assertEquals(">+9,999%", PriceFormatter.formatSignedPct(12_776_990.56))
    }
}
