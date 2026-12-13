package com.vigilseeker.app

import com.funkatronics.encoders.Base58
import com.vigilseeker.app.data.EmptyTokenAccountItem
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.TokenDelegateApprovalItem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletCleanupTxTest {

    private fun deterministicPubkey(seedByte: Int): String {
        val bytes = ByteArray(32) { idx -> ((seedByte * 31 + idx * 17 + 7) and 0xFF).toByte() }
        return Base58.encodeToString(bytes)
    }

    private fun readCompactU16(bytes: ByteArray, offset: Int): Pair<Int, Int> {
        var result = 0
        var shift = 0
        var cursor = offset
        while (true) {
            val b = bytes[cursor].toInt() and 0xFF
            cursor++
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to cursor
    }

    @Test
    fun evaluateCleanupCandidates_reclaimsOnlyStrictZeroBalanceSafeAccounts() {
        val owner = deterministicPubkey(1)
        val thirdPartyAuth = deterministicPubkey(2)
        val mintBonk = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        val mintToken22 = deterministicPubkey(3)

        val safeSplEmpty = SolanaRpcClient.RawParsedTokenAccount(
            tokenAccountAddress = deterministicPubkey(10),
            programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
            lamports = 2_039_280L,
            mint = mintBonk,
            owner = owner,
            state = "initialized",
            closeAuthority = null,
            rawAmount = "0",
            decimals = 5,
            uiAmount = 0.0,
            delegateAddress = null,
            delegatedRawAmount = "0",
            delegatedUiAmount = 0.0,
        )
        val safeToken22Empty = SolanaRpcClient.RawParsedTokenAccount(
            tokenAccountAddress = deterministicPubkey(11),
            programId = SolanaRpcClient.TOKEN_2022_PROGRAM_ID,
            lamports = 2_074_080L,
            mint = mintToken22,
            owner = owner,
            state = "initialized",
            closeAuthority = owner,
            rawAmount = "0",
            decimals = 6,
            uiAmount = 0.0,
            delegateAddress = null,
            delegatedRawAmount = "0",
            delegatedUiAmount = 0.0,
        )
        // Dangerous edge case: uiAmount rounded to 0.0, but rawAmount == "1" (must NEVER close!)
        val subDecimalDust = safeSplEmpty.copy(
            tokenAccountAddress = deterministicPubkey(12),
            rawAmount = "1",
            decimals = 9,
            uiAmount = 0.0,
        )
        val frozenEmpty = safeSplEmpty.copy(
            tokenAccountAddress = deterministicPubkey(13),
            state = "frozen",
        )
        val mismatchedCloseAuth = safeSplEmpty.copy(
            tokenAccountAddress = deterministicPubkey(14),
            closeAuthority = thirdPartyAuth,
        )
        val token22WithheldFee = safeToken22Empty.copy(
            tokenAccountAddress = deterministicPubkey(15),
            hasNonZeroWithheldFee = true,
        )
        val token22Confidential = safeToken22Empty.copy(
            tokenAccountAddress = deterministicPubkey(16),
            hasConfidentialTransferExtension = true,
        )
        val token22Soulbound = safeToken22Empty.copy(
            tokenAccountAddress = deterministicPubkey(17),
            isNonTransferableExtension = true,
        )

        val report = SolanaRpcClient.evaluateCleanupCandidates(
            walletAddress = owner,
            network = "mainnet",
            rawAccounts = listOf(
                safeSplEmpty,
                safeToken22Empty,
                subDecimalDust,
                frozenEmpty,
                mismatchedCloseAuth,
                token22WithheldFee,
                token22Confidential,
                token22Soulbound,
            ),
        )

        assertEquals(2, report.emptyAccounts.size)
        val returnedAddresses = report.emptyAccounts.map { it.tokenAccountAddress }.toSet()
        assertTrue(safeSplEmpty.tokenAccountAddress in returnedAddresses)
        assertTrue(safeToken22Empty.tokenAccountAddress in returnedAddresses)
        assertEquals(4_113_360L, report.totalReclaimableLamports)
    }

    @Test
    fun evaluateCleanupCandidates_detectsActiveApprovalsAndCapsExposedUsdHonestly() {
        val owner = deterministicPubkey(20)
        val delegateA = deterministicPubkey(21)
        val delegateB = deterministicPubkey(22)
        val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        val jupMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"

        // u64::MAX unlimited approval on a wallet holding 12.5 USDC ($12.50)
        val unlimitedUsdc = SolanaRpcClient.RawParsedTokenAccount(
            tokenAccountAddress = deterministicPubkey(30),
            programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
            lamports = 2_039_280L,
            mint = usdcMint,
            owner = owner,
            state = "initialized",
            closeAuthority = null,
            rawAmount = "12500000",
            decimals = 6,
            uiAmount = 12.5,
            delegateAddress = delegateA,
            delegatedRawAmount = "18446744073709551615",
            delegatedUiAmount = 1.8446744073709552E13,
        )
        // Bounded 100 JUP approval on a wallet holding 250 JUP ($0.80 -> $80.00 exposed)
        val boundedJup = SolanaRpcClient.RawParsedTokenAccount(
            tokenAccountAddress = deterministicPubkey(31),
            programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
            lamports = 2_039_280L,
            mint = jupMint,
            owner = owner,
            state = "initialized",
            closeAuthority = null,
            rawAmount = "250000000",
            decimals = 6,
            uiAmount = 250.0,
            delegateAddress = delegateB,
            delegatedRawAmount = "100000000",
            delegatedUiAmount = 100.0,
        )
        // Frozen delegated account -> visible as frozen, excluded from revocableApprovals
        val frozenDelegated = boundedJup.copy(
            tokenAccountAddress = deterministicPubkey(32),
            state = "frozen",
        )
        // Zero delegated amount -> not an active approval
        val zeroDelegated = boundedJup.copy(
            tokenAccountAddress = deterministicPubkey(33),
            delegatedRawAmount = "0",
            delegatedUiAmount = 0.0,
        )

        val meta = mapOf(
            usdcMint to SolanaRpcClient.CleanupTokenMeta("USDC", "USD Coin", 1.0, null),
            jupMint to SolanaRpcClient.CleanupTokenMeta("JUP", "Jupiter", 0.80, null),
        )

        val report = SolanaRpcClient.evaluateCleanupCandidates(
            walletAddress = owner,
            network = "mainnet",
            rawAccounts = listOf(unlimitedUsdc, boundedJup, frozenDelegated, zeroDelegated),
            knownMeta = meta,
        )

        assertEquals(3, report.activeApprovals.size)
        assertEquals(2, report.revocableApprovals.size)

        val usdcItem = report.activeApprovals.first { it.tokenAccountAddress == unlimitedUsdc.tokenAccountAddress }
        assertTrue(usdcItem.isUnlimitedAllowance)
        assertEquals(12.50, usdcItem.exposedNowUsd, 0.001)

        val jupItem = report.activeApprovals.first { it.tokenAccountAddress == boundedJup.tokenAccountAddress }
        assertFalse(jupItem.isUnlimitedAllowance)
        assertEquals(80.00, jupItem.exposedNowUsd, 0.001)
    }

    @Test
    fun buildCloseEmptyAccountsTransaction_enforcesSolanaLegacyAccountOrderingAndOpcodes() {
        val feePayer = deterministicPubkey(50)
        val blockhash = deterministicPubkey(51)
        val mint = deterministicPubkey(52)

        val batch = (0 until 12).map { i ->
            EmptyTokenAccountItem(
                tokenAccountAddress = deterministicPubkey(60 + i),
                mint = mint,
                programId = if (i % 2 == 0) SolanaRpcClient.SPL_TOKEN_PROGRAM_ID else SolanaRpcClient.TOKEN_2022_PROGRAM_ID,
                lamports = 2_039_280L,
                symbol = "TOK$i",
                name = "Token $i",
            )
        }

        val tx = SolanaRpcClient.buildCloseEmptyAccountsTransaction(
            feePayerBase58 = feePayer,
            accounts = batch,
            recentBlockhashBase58 = blockhash,
        )

        assertTrue("Expected < 1232 bytes, got ${tx.size}", tx.size < 1232)

        // 1. Signature section
        val (sigCount, afterSigCount) = readCompactU16(tx, 0)
        assertEquals(1, sigCount)
        val headerStart = afterSigCount + 64

        // 2. Header: [1 required sig, 0 readonly signed, 2 readonly unsigned programs]
        assertEquals(1, tx[headerStart].toInt() and 0xFF)
        assertEquals(0, tx[headerStart + 1].toInt() and 0xFF)
        assertEquals(2, tx[headerStart + 2].toInt() and 0xFF)

        // 3. Static account keys: [0]=feePayer, [1..12]=writable token accts, [13]=SPL, [14]=Token-2022
        val (keyCount, keysStart) = readCompactU16(tx, headerStart + 3)
        assertEquals(15, keyCount)
        val parsedKeys = (0 until keyCount).map { idx ->
            val start = keysStart + idx * 32
            Base58.encodeToString(tx.copyOfRange(start, start + 32))
        }
        assertEquals(feePayer, parsedKeys[0])
        batch.forEachIndexed { idx, item ->
            assertEquals(item.tokenAccountAddress, parsedKeys[1 + idx])
        }
        assertEquals(SolanaRpcClient.SPL_TOKEN_PROGRAM_ID, parsedKeys[13])
        assertEquals(SolanaRpcClient.TOKEN_2022_PROGRAM_ID, parsedKeys[14])

        // 4. Recent blockhash
        val bhStart = keysStart + keyCount * 32
        assertArrayEquals(Base58.decode(blockhash), tx.copyOfRange(bhStart, bhStart + 32))

        // 5. Compiled CloseAccount instructions (opcode = 9)
        val (ixCount, ixStart) = readCompactU16(tx, bhStart + 32)
        assertEquals(12, ixCount)
        var cursor = ixStart
        batch.forEachIndexed { idx, item ->
            val progIdx = tx[cursor].toInt() and 0xFF
            cursor++
            val expectedProgIdx = if (item.programId == SolanaRpcClient.SPL_TOKEN_PROGRAM_ID) 13 else 14
            assertEquals(expectedProgIdx, progIdx)

            val (acctRefCount, afterAcctCount) = readCompactU16(tx, cursor)
            assertEquals(3, acctRefCount)
            cursor = afterAcctCount
            assertEquals(1 + idx, tx[cursor].toInt() and 0xFF) // accountToClose
            assertEquals(0, tx[cursor + 1].toInt() and 0xFF) // destination = feePayer
            assertEquals(0, tx[cursor + 2].toInt() and 0xFF) // owner = feePayer
            cursor += 3

            val (dataLen, afterDataLen) = readCompactU16(tx, cursor)
            assertEquals(1, dataLen)
            cursor = afterDataLen
            assertEquals(SolanaRpcClient.TOKEN_IX_CLOSE_ACCOUNT, tx[cursor].toInt() and 0xFF)
            cursor++
        }
        assertEquals(tx.size, cursor)
    }

    @Test
    fun buildRevokeApprovalsTransaction_encodesRevokeOpcodeAndSkipsFrozen() {
        val feePayer = deterministicPubkey(80)
        val blockhash = deterministicPubkey(81)
        val delegate = deterministicPubkey(82)
        val mint = deterministicPubkey(83)

        val approvals = listOf(
            TokenDelegateApprovalItem(
                tokenAccountAddress = deterministicPubkey(84),
                mint = mint,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                delegateAddress = delegate,
                delegatedRawAmount = "1000000",
                delegatedUiAmount = 1.0,
                isUnlimitedAllowance = false,
                heldUiBalance = 5.0,
                priceUsd = 1.0,
                exposedNowUsd = 1.0,
                symbol = "USDC",
                name = "USD Coin",
                isFrozen = false,
            ),
            TokenDelegateApprovalItem(
                tokenAccountAddress = deterministicPubkey(85),
                mint = mint,
                programId = SolanaRpcClient.TOKEN_2022_PROGRAM_ID,
                delegateAddress = delegate,
                delegatedRawAmount = "5000000",
                delegatedUiAmount = 5.0,
                isUnlimitedAllowance = false,
                heldUiBalance = 5.0,
                priceUsd = 2.0,
                exposedNowUsd = 10.0,
                symbol = "PYUSD",
                name = "PayPal USD",
                isFrozen = false,
            ),
            TokenDelegateApprovalItem(
                tokenAccountAddress = deterministicPubkey(86),
                mint = mint,
                programId = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID,
                delegateAddress = delegate,
                delegatedRawAmount = "1000000",
                delegatedUiAmount = 1.0,
                isUnlimitedAllowance = false,
                heldUiBalance = 1.0,
                priceUsd = 1.0,
                exposedNowUsd = 1.0,
                symbol = "FROZ",
                name = "Frozen Token",
                isFrozen = true,
            ),
        )

        val tx = SolanaRpcClient.buildRevokeApprovalsTransaction(
            feePayerBase58 = feePayer,
            approvals = approvals,
            recentBlockhashBase58 = blockhash,
        )

        val headerStart = 1 + 64
        assertEquals(1, tx[headerStart].toInt() and 0xFF)
        assertEquals(0, tx[headerStart + 1].toInt() and 0xFF)
        assertEquals(2, tx[headerStart + 2].toInt() and 0xFF)

        val (keyCount, keysStart) = readCompactU16(tx, headerStart + 3)
        assertEquals(5, keyCount) // feePayer + 2 non-frozen accounts + 2 programs

        val bhStart = keysStart + keyCount * 32
        val (ixCount, ixStart) = readCompactU16(tx, bhStart + 32)
        assertEquals(2, ixCount)

        var cursor = ixStart
        for (i in 0 until 2) {
            val progIdx = tx[cursor].toInt() and 0xFF
            cursor++
            assertEquals(if (i == 0) 3 else 4, progIdx)

            val (acctCount, afterAcct) = readCompactU16(tx, cursor)
            assertEquals(2, acctCount)
            cursor = afterAcct
            assertEquals(1 + i, tx[cursor].toInt() and 0xFF) // sourceTokenAccount
            assertEquals(0, tx[cursor + 1].toInt() and 0xFF) // owner = feePayer
            cursor += 2

            val (dataLen, afterData) = readCompactU16(tx, cursor)
            assertEquals(1, dataLen)
            cursor = afterData
            assertEquals(SolanaRpcClient.TOKEN_IX_REVOKE, tx[cursor].toInt() and 0xFF)
            cursor++
        }
        assertEquals(tx.size, cursor)
    }
}
