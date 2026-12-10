package com.vigilseeker.app

import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.RiskScorer
import com.vigilseeker.app.data.SolanaRpcClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VigilUnitTests {

    @Test
    fun riskScorer_classifiesHealthySolanaBlueChipAsLowRisk() {
        val assessment = RiskScorer.assess(
            liquidityUsd = 3_500_000.0,
            volume24hUsd = 6_200_000.0,
            fdvUsd = 14_000_000.0,
            priceChange1h = 1.4,
            priceChange24h = 3.8,
            buys1h = 150,
            sells1h = 120,
            poolAgeHours = 900.0,
            hasCoingeckoId = true,
        )
        assertEquals(RiskLevel.LOW, assessment.riskLevel)
        assertEquals(0, assessment.riskScore)
        assertEquals(100, assessment.healthScore)
    }

    @Test
    fun riskScorer_detectsThinFreshDumpingPoolAsCritical() {
        val assessment = RiskScorer.assess(
            liquidityUsd = 8_000.0,
            volume24hUsd = 300_000.0,
            fdvUsd = 2_000_000.0,
            priceChange1h = -32.0,
            priceChange24h = -58.0,
            buys1h = 5,
            sells1h = 35,
            poolAgeHours = 1.5,
            hasCoingeckoId = false,
        )
        assertEquals(RiskLevel.CRITICAL, assessment.riskLevel)
        assertEquals(100, assessment.riskScore)
        assertEquals(0, assessment.healthScore)
        assertTrue(assessment.signals.any { it.code == "THIN_LIQUIDITY_CRITICAL" })
        assertTrue(assessment.signals.any { it.code == "FRESH_POOL_CRITICAL" })
    }

    @Test
    fun memoTransactionBuilder_producesValidSolanaLegacyWireFormat() {
        val feePayer = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU"
        val blockhash = "11111111111111111111111111111111"
        val memo = "VIGIL:v1|SOL|RISK:0:LOW|CG"

        val tx = SolanaRpcClient.buildMemoTransaction(feePayer, blockhash, memo)

        // 1 (sig count) + 64 (empty sig) + 3 (header) + 1 (2 accts) + 64 (keys) + 32 (blockhash)
        // + 1 (1 ix) + 1 (progIdx) + 1 (1 acctIdx) + 1 (acct 0) + 1 (memo len) + memo.length
        val expectedLength = 1 + 64 + 3 + 1 + 64 + 32 + 1 + 1 + 1 + 1 + 1 + memo.length
        assertEquals(expectedLength, tx.size)
        assertEquals(1.toByte(), tx[0]) // 1 signature required
        assertEquals(1.toByte(), tx[65]) // header.numRequiredSignatures
        assertEquals(0.toByte(), tx[66]) // header.numReadonlySignedAccounts
        assertEquals(1.toByte(), tx[67]) // header.numReadonlyUnsignedAccounts
        assertEquals(2.toByte(), tx[68]) // 2 account keys
    }
}
