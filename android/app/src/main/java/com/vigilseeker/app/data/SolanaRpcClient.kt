package com.vigilseeker.app.data

import com.funkatronics.encoders.Base58
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.math.BigDecimal
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Pure-Kotlin Solana JSON-RPC client & Legacy SPL Memo transaction builder.
 * Handles Devnet/Mainnet SOL balances, Token-2022 Seeker Genesis Token (SGT) verification,
 * Devnet airdrop faucet helper, and exact Solana wire-format Memo transactions for Seeker Connect.
 */
class SolanaRpcClient {

    data class CleanupTokenMeta(
        val symbol: String,
        val name: String,
        val priceUsd: Double,
        val imageUrl: String? = null,
    )

    internal data class RawParsedTokenAccount(
        val tokenAccountAddress: String,
        val programId: String,
        val lamports: Long,
        val mint: String,
        val owner: String,
        val state: String,
        val closeAuthority: String?,
        val rawAmount: String,
        val decimals: Int,
        val uiAmount: Double,
        val delegateAddress: String?,
        val delegatedRawAmount: String,
        val delegatedUiAmount: Double,
        val hasNonZeroWithheldFee: Boolean = false,
        val hasConfidentialTransferExtension: Boolean = false,
        val isNonTransferableExtension: Boolean = false,
    )

    companion object {
        const val DEVNET_RPC = "https://api.devnet.solana.com"
        const val MAINNET_RPC = "https://api.mainnet-beta.solana.com"
        const val PUBLICNODE_MAINNET_RPC = "https://solana-rpc.publicnode.com"
        val MAINNET_RPCS_FAST = listOf(PUBLICNODE_MAINNET_RPC, MAINNET_RPC)
        val MAINNET_RPCS_ARCHIVAL = listOf(MAINNET_RPC, PUBLICNODE_MAINNET_RPC)
        const val SYSTEM_PROGRAM_ID = "11111111111111111111111111111111"
        const val MEMO_PROGRAM_ID = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"
        const val SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
        const val TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
        const val SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
        const val NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112"
        const val MAX_CLEANUP_BATCH = 12
        const val TOKEN_IX_REVOKE: Int = 5
        const val TOKEN_IX_CLOSE_ACCOUNT: Int = 9
        private const val SOLANA_MAX_PACKET_BYTES = 1232
        private val UNLIMITED_RAW_THRESHOLD = BigInteger("1000000000000000000")

        private val KNOWN_PROGRAMS = mapOf(
            "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4" to "Jupiter",
            "JUP4Fb2cqiRUcaTHdrPC8h2gNsA2ETXiPDD33WcGuJB" to "Jupiter",
            "675kPX9MHTjS2zt1qfr1NYHuzeLXfQM9H24wFSUt1Mp8" to "Raydium",
            "CAMMCzo5YL8w4VFF8KVHrK22GGUsp5VTaW7grrKgrWqK" to "Raydium",
            "whirLbMiicVdio4qvUfM5KAg6Ct8VwpYzGff3uctyCc" to "Orca",
            "pAMMBay6oceH9fJKBRHGP5D4bD4sWpmSwMn52FMfXEA" to "PumpSwap",
            "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P" to "Pump.fun",
            "LBUZKhRxPF3XUpBCjp4YzTKgLccjZhTSDM9YuVaPwxo" to "Meteora",
            "Eo7WjKq67rjJQSZxS6z3YkapzY3eMj6Xy8X5EQVn5UaB" to "Meteora",
            "Stake11111111111111111111111111111111111111" to "Solana Stake",
            "Vote111111111111111111111111111111111111111" to "Solana Vote",
            "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr" to "Memo",
            "Memo1UhkJRfHyvLMcVucJwxXeuD728EqVDDwQDxFMNo" to "Memo",
            "ComputeBudget111111111111111111111111111111" to "Compute",
        )

        private val KNOWN_MINT_SYMBOLS = mapOf(
            NATIVE_SOL_MINT to "SOL",
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" to "USDC",
            "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" to "USDT",
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo" to "PYUSD",
            "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA" to "USDS",
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" to "JUP",
            "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3" to "SKR",
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" to "BONK",
            "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" to "WIF",
            "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R" to "RAY",
            "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE" to "ORCA",
            "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL" to "JTO",
            "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3" to "PYTH",
            "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So" to "mSOL",
            "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn" to "JitoSOL",
        )

        /**
         * Builds an unsigned Solana legacy transaction invoking SystemProgram.transfer
         * plus an optional SPL Memo v2 receipt note. Ready for SeekerConnect.signAndSendTransactions.
         */
        fun buildSolTransferWithMemoTransaction(
            feePayerBase58: String,
            recipientBase58: String,
            lamports: Long,
            recentBlockhashBase58: String,
            memoText: String? = null,
        ): ByteArray {
            val feePayer = Base58.decode(feePayerBase58)
            val recipient = Base58.decode(recipientBase58)
            val systemProgram = Base58.decode(SYSTEM_PROGRAM_ID)
            val memoProgram = Base58.decode(MEMO_PROGRAM_ID)
            val blockhash = Base58.decode(recentBlockhashBase58)
            require(feePayer.size == 32 && recipient.size == 32 && blockhash.size == 32) {
                "Invalid Solana public key or blockhash length"
            }
            require(lamports > 0L) { "Transfer amount must be positive" }

            val sameRecipient = feePayer.contentEquals(recipient)
            val includeMemo = !memoText.isNullOrBlank()
            val out = ByteArrayOutputStream()

            // 1. Signature section: 1 empty 64-byte signature slot for fee payer
            writeCompactU16(out, 1)
            out.write(ByteArray(64))

            // 2. Message header
            val readonlyUnsignedCount = if (includeMemo) 2 else 1
            out.write(1) // numRequiredSignatures
            out.write(0) // numReadonlySignedAccounts
            out.write(readonlyUnsignedCount) // numReadonlyUnsignedAccounts

            // 3. Static account keys: [feePayer, (recipient if distinct), SystemProgram, (MemoProgram)]
            val keys = mutableListOf(feePayer)
            val recipientIdx = if (sameRecipient) {
                0
            } else {
                keys.add(recipient)
                1
            }
            val systemIdx = keys.size
            keys.add(systemProgram)
            val memoIdx = if (includeMemo) {
                val idx = keys.size
                keys.add(memoProgram)
                idx
            } else -1

            writeCompactU16(out, keys.size)
            keys.forEach { out.write(it) }

            // 4. Recent blockhash
            out.write(blockhash)

            // 5. Compiled instructions
            val instructionCount = if (includeMemo) 2 else 1
            writeCompactU16(out, instructionCount)

            // Instruction 1: SystemProgram.Transfer (u32 LE = 2, u64 LE = lamports)
            val transferData = ByteArray(12)
            transferData[0] = 2
            for (i in 0 until 8) {
                transferData[4 + i] = ((lamports ushr (i * 8)) and 0xFFL).toByte()
            }
            out.write(systemIdx)
            writeCompactU16(out, 2)
            out.write(0)
            out.write(recipientIdx)
            writeCompactU16(out, transferData.size)
            out.write(transferData)

            // Instruction 2: Optional SPL Memo v2 receipt
            if (includeMemo && memoText != null) {
                val memoBytes = memoText.encodeToByteArray()
                out.write(memoIdx)
                writeCompactU16(out, 1)
                out.write(0)
                writeCompactU16(out, memoBytes.size)
                out.write(memoBytes)
            }

            return out.toByteArray()
        }

        /**
         * Builds an unsigned Solana legacy transaction invoking SPL Memo v2
         * with the fee payer as the sole signer. Ready for SeekerConnect.signAndSendTransactions.
         */
        fun buildMemoTransaction(
            feePayerBase58: String,
            recentBlockhashBase58: String,
            memoText: String,
        ): ByteArray {
            val feePayer = Base58.decode(feePayerBase58)
            val memoProgram = Base58.decode(MEMO_PROGRAM_ID)
            val blockhash = Base58.decode(recentBlockhashBase58)
            require(feePayer.size == 32) { "Invalid fee payer public key length: ${feePayer.size}" }
            require(memoProgram.size == 32) { "Invalid memo program length" }
            require(blockhash.size == 32) { "Invalid blockhash length: ${blockhash.size}" }

            val memoBytes = memoText.encodeToByteArray()
            val out = ByteArrayOutputStream()

            // 1. Signature section: 1 empty 64-byte signature slot for wallet to sign
            writeCompactU16(out, 1)
            out.write(ByteArray(64))

            // 2. Message header: 1 required signature, 0 readonly signed, 1 readonly unsigned
            out.write(1)
            out.write(0)
            out.write(1)

            // 3. Static account keys: [feePayer, MemoSq4g...]
            writeCompactU16(out, 2)
            out.write(feePayer)
            out.write(memoProgram)

            // 4. Recent blockhash (32 bytes)
            out.write(blockhash)

            // 5. Compiled instructions: 1 Memo instruction signed by account[0]
            writeCompactU16(out, 1)
            out.write(1) // programIdIndex = 1 (MemoSq4g...)
            writeCompactU16(out, 1) // 1 account index
            out.write(0) // account index 0 (feePayer)
            writeCompactU16(out, memoBytes.size)
            out.write(memoBytes)

            return out.toByteArray()
        }

        const val ASSOCIATED_TOKEN_PROGRAM_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"
        const val TOKEN_IX_TRANSFER_CHECKED: Int = 12
        const val ATA_RENT_LAMPORTS_ESTIMATE = 2_039_280L

        private val ED25519_P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
        private val ED25519_D: BigInteger = BigInteger.valueOf(-121665)
            .multiply(BigInteger.valueOf(121666).modInverse(ED25519_P))
            .mod(ED25519_P)
        private val ED25519_EULER_EXP: BigInteger = ED25519_P.subtract(BigInteger.ONE).shiftRight(1)

        internal data class TxAcct(val pubkey: String, val isSigner: Boolean, val isWritable: Boolean)

        internal class TxIx(val programId: String, val accounts: List<TxAcct>, val data: ByteArray)

        /**
         * Exact RFC 8032 Ed25519 point-decompression validity test. A 32-byte value is on the curve
         * iff x^2 = (y^2 - 1) / (d*y^2 + 1) is a quadratic residue (or zero) in GF(2^255 - 19).
         */
        internal fun isOnEd25519Curve(bytes32: ByteArray): Boolean {
            if (bytes32.size != 32) return false
            val le = bytes32.copyOf()
            val signBit = (le[31].toInt() ushr 7) and 1
            le[31] = (le[31].toInt() and 0x7F).toByte()
            val be = le.reversedArray()
            val y = BigInteger(1, be)
            if (y >= ED25519_P) return false
            val y2 = y.multiply(y).mod(ED25519_P)
            val u = y2.subtract(BigInteger.ONE).mod(ED25519_P)
            val v = ED25519_D.multiply(y2).add(BigInteger.ONE).mod(ED25519_P)
            if (v.signum() == 0) return false
            val ratio = u.multiply(v.modInverse(ED25519_P)).mod(ED25519_P)
            if (ratio.signum() == 0) return signBit == 0
            return ratio.modPow(ED25519_EULER_EXP, ED25519_P) == BigInteger.ONE
        }

        internal fun findProgramAddress(seeds: List<ByteArray>, programId: ByteArray): Pair<ByteArray, Int> {
            val marker = "ProgramDerivedAddress".encodeToByteArray()
            for (bump in 255 downTo 0) {
                val md = MessageDigest.getInstance("SHA-256")
                seeds.forEach { md.update(it) }
                md.update(byteArrayOf(bump.toByte()))
                md.update(programId)
                md.update(marker)
                val hash = md.digest()
                if (!isOnEd25519Curve(hash)) return hash to bump
            }
            throw IllegalStateException("Unable to derive program address")
        }

        /** Derives the canonical Associated Token Account for [ownerBase58] and [mintBase58] under [tokenProgramBase58]. */
        fun findAssociatedTokenAddress(
            ownerBase58: String,
            mintBase58: String,
            tokenProgramBase58: String = SPL_TOKEN_PROGRAM_ID,
        ): String {
            val owner = Base58.decode(ownerBase58.trim())
            val mint = Base58.decode(mintBase58.trim())
            val tokenProgram = Base58.decode(tokenProgramBase58.trim())
            require(owner.size == 32 && mint.size == 32 && tokenProgram.size == 32) { "Invalid ATA seed length" }
            val ataProgram = Base58.decode(ASSOCIATED_TOKEN_PROGRAM_ID)
            val (pda, _) = findProgramAddress(listOf(owner, tokenProgram, mint), ataProgram)
            return Base58.encodeToString(pda)
        }

        /**
         * Compiles an unsigned legacy transaction with strict Solana account ordering:
         * writable signers, readonly signers, writable non-signers, readonly non-signers.
         * Slot 0 is always [feePayer]; every required signer slot is zero-filled for the wallet to sign.
         */
        internal fun compileLegacyUnsignedTransaction(
            feePayer: String,
            recentBlockhashBase58: String,
            instructions: List<TxIx>,
        ): ByteArray {
            val blockhash = Base58.decode(recentBlockhashBase58.trim())
            require(blockhash.size == 32) { "Invalid blockhash length" }
            val flags = LinkedHashMap<String, BooleanArray>()
            fun touch(key: String, signer: Boolean, writable: Boolean) {
                val cur = flags.getOrPut(key) { booleanArrayOf(false, false) }
                cur[0] = cur[0] || signer
                cur[1] = cur[1] || writable
            }
            touch(feePayer, true, true)
            instructions.forEach { ix ->
                ix.accounts.forEach { touch(it.pubkey, it.isSigner, it.isWritable) }
                touch(ix.programId, false, false)
            }
            val keys = flags.keys.toList()
            val signerWritable = keys.filter { flags.getValue(it)[0] && flags.getValue(it)[1] }
            val signerReadonly = keys.filter { flags.getValue(it)[0] && !flags.getValue(it)[1] }
            val plainWritable = keys.filter { !flags.getValue(it)[0] && flags.getValue(it)[1] }
            val plainReadonly = keys.filter { !flags.getValue(it)[0] && !flags.getValue(it)[1] }
            val ordered = signerWritable + signerReadonly + plainWritable + plainReadonly
            check(ordered.first() == feePayer) { "Fee payer must be account 0" }
            val indexOf = HashMap<String, Int>(ordered.size)
            ordered.forEachIndexed { i, k -> indexOf[k] = i }
            val numSigners = signerWritable.size + signerReadonly.size

            val out = ByteArrayOutputStream()
            writeCompactU16(out, numSigners)
            repeat(numSigners) { out.write(ByteArray(64)) }
            out.write(numSigners)
            out.write(signerReadonly.size)
            out.write(plainReadonly.size)
            writeCompactU16(out, ordered.size)
            ordered.forEach { k ->
                val decoded = Base58.decode(k)
                require(decoded.size == 32) { "Invalid account key: $k" }
                out.write(decoded)
            }
            out.write(blockhash)
            writeCompactU16(out, instructions.size)
            instructions.forEach { ix ->
                out.write(indexOf.getValue(ix.programId))
                writeCompactU16(out, ix.accounts.size)
                ix.accounts.forEach { out.write(indexOf.getValue(it.pubkey)) }
                writeCompactU16(out, ix.data.size)
                out.write(ix.data)
            }
            val serialized = out.toByteArray()
            check(serialized.size <= SOLANA_MAX_PACKET_BYTES) {
                "Transaction exceeds Solana 1232-byte limit (${serialized.size} bytes)"
            }
            return serialized
        }

        /**
         * Builds an unsigned legacy transfer of an SPL or Token-2022 asset using `TransferChecked` (opcode 12),
         * optionally preceded by `AssociatedTokenProgram::CreateIdempotent` so first-time recipients can receive.
         * [mintBase58] must be the exact on-chain mint (Devnet mirror mint on Devnet).
         */
        fun buildSplTokenTransferTransaction(
            senderBase58: String,
            recipientOwnerBase58: String,
            mintBase58: String,
            sourceTokenAccountBase58: String,
            tokenProgramBase58: String,
            rawAmount: BigInteger,
            decimals: Int,
            createRecipientAta: Boolean,
            recentBlockhashBase58: String,
            memoText: String? = null,
        ): ByteArray {
            require(rawAmount.signum() > 0) { "Transfer amount must be positive" }
            require(rawAmount.bitLength() <= 64) { "Amount exceeds u64" }
            require(decimals in 0..255) { "Invalid token decimals" }
            require(tokenProgramBase58 == SPL_TOKEN_PROGRAM_ID || tokenProgramBase58 == TOKEN_2022_PROGRAM_ID) {
                "Unsupported token program"
            }
            val recipientAta = findAssociatedTokenAddress(recipientOwnerBase58, mintBase58, tokenProgramBase58)
            val ixs = ArrayList<TxIx>(3)
            if (createRecipientAta) {
                ixs += TxIx(
                    programId = ASSOCIATED_TOKEN_PROGRAM_ID,
                    accounts = listOf(
                        TxAcct(senderBase58, isSigner = true, isWritable = true),
                        TxAcct(recipientAta, isSigner = false, isWritable = true),
                        TxAcct(recipientOwnerBase58, isSigner = false, isWritable = false),
                        TxAcct(mintBase58, isSigner = false, isWritable = false),
                        TxAcct(SYSTEM_PROGRAM_ID, isSigner = false, isWritable = false),
                        TxAcct(tokenProgramBase58, isSigner = false, isWritable = false),
                    ),
                    data = byteArrayOf(1),
                )
            }
            val data = ByteArray(10)
            data[0] = TOKEN_IX_TRANSFER_CHECKED.toByte()
            val amountLe = rawAmount.toByteArray().reversedArray()
            for (i in 0 until 8) {
                data[1 + i] = if (i < amountLe.size) amountLe[i] else 0
            }
            data[9] = decimals.toByte()
            ixs += TxIx(
                programId = tokenProgramBase58,
                accounts = listOf(
                    TxAcct(sourceTokenAccountBase58, isSigner = false, isWritable = true),
                    TxAcct(mintBase58, isSigner = false, isWritable = false),
                    TxAcct(recipientAta, isSigner = false, isWritable = true),
                    TxAcct(senderBase58, isSigner = true, isWritable = false),
                ),
                data = data,
            )
            if (!memoText.isNullOrBlank()) {
                ixs += TxIx(
                    programId = MEMO_PROGRAM_ID,
                    accounts = listOf(TxAcct(senderBase58, isSigner = true, isWritable = false)),
                    data = memoText.encodeToByteArray(),
                )
            }
            return compileLegacyUnsignedTransaction(senderBase58, recentBlockhashBase58, ixs)
        }

        internal fun writeCompactU16(out: ByteArrayOutputStream, value: Int) {
            var rem = value
            while (true) {
                var elem = rem and 0x7f
                rem = rem ushr 7
                if (rem == 0) {
                    out.write(elem)
                    break
                } else {
                    elem = elem or 0x80
                    out.write(elem)
                }
            }
        }

        private fun isValid32BytePubkey(base58: String): Boolean =
            runCatching { Base58.decode(base58.trim()).size == 32 }.getOrDefault(false)

        /**
         * Pure deterministic evaluator classifying raw SPL / Token-2022 accounts into:
         * 1. Zero-balance, safely closable rent accounts ([EmptyTokenAccountItem])
         * 2. Active third-party spending approvals ([TokenDelegateApprovalItem])
         */
        internal fun evaluateCleanupCandidates(
            walletAddress: String,
            network: String,
            rawAccounts: List<RawParsedTokenAccount>,
            knownMeta: Map<String, CleanupTokenMeta> = emptyMap(),
            scannedAtMs: Long = System.currentTimeMillis(),
        ): WalletCleanupReport {
            val cleanWallet = walletAddress.trim()
            val emptyMapByAcct = LinkedHashMap<String, EmptyTokenAccountItem>()
            val approvalMapByAcct = LinkedHashMap<String, TokenDelegateApprovalItem>()

            for (acct in rawAccounts) {
                val acctAddr = acct.tokenAccountAddress.trim()
                val mint = acct.mint.trim()
                val prog = acct.programId.trim()
                if (prog != SPL_TOKEN_PROGRAM_ID && prog != TOKEN_2022_PROGRAM_ID) continue
                if (acct.owner.trim() != cleanWallet) continue
                if (acctAddr == cleanWallet) continue
                if (!isValid32BytePubkey(acctAddr) || !isValid32BytePubkey(mint)) continue

                val meta = knownMeta[mint] ?: run {
                    val knownSym = KNOWN_MINT_SYMBOLS[mint]
                    val fallbackPrice = if (knownSym in setOf("USDC", "USDT", "PYUSD", "USDS")) 1.0 else 0.0
                    CleanupTokenMeta(
                        symbol = knownSym ?: mint.take(4).uppercase(),
                        name = knownSym ?: "SPL Token (${mint.take(4)}...${mint.takeLast(4)})",
                        priceUsd = fallbackPrice,
                        imageUrl = null,
                    )
                }

                val isInitialized = acct.state.equals("initialized", ignoreCase = true)
                val isFrozen = acct.state.equals("frozen", ignoreCase = true)
                val closeAuth = acct.closeAuthority?.trim()?.takeIf { it.isNotBlank() }
                val canOwnerClose = closeAuth == null || closeAuth == cleanWallet
                val hasSafeExtensions = !acct.hasNonZeroWithheldFee &&
                    !acct.hasConfidentialTransferExtension &&
                    !acct.isNonTransferableExtension

                if (isInitialized &&
                    acct.rawAmount.trim() == "0" &&
                    acct.lamports > 0L &&
                    canOwnerClose &&
                    hasSafeExtensions
                ) {
                    emptyMapByAcct[acctAddr] = EmptyTokenAccountItem(
                        tokenAccountAddress = acctAddr,
                        mint = mint,
                        programId = prog,
                        lamports = acct.lamports,
                        symbol = meta.symbol,
                        name = meta.name,
                        imageUrl = meta.imageUrl,
                    )
                }

                val delegate = acct.delegateAddress?.trim()?.takeIf { it.isNotBlank() }
                val delegatedBig = acct.delegatedRawAmount.trim().toBigIntegerOrNull()
                if (delegate != null &&
                    delegate != cleanWallet &&
                    isValid32BytePubkey(delegate) &&
                    delegatedBig != null &&
                    delegatedBig > BigInteger.ZERO
                ) {
                    val safeDecimals = acct.decimals.coerceIn(0, 18)
                    val exactDelegatedUi = runCatching {
                        BigDecimal(delegatedBig).movePointLeft(safeDecimals).toDouble()
                    }.getOrDefault(acct.delegatedUiAmount)
                    val delegatedUi = if (exactDelegatedUi.isFinite() && exactDelegatedUi > 0.0) {
                        exactDelegatedUi
                    } else {
                        acct.delegatedUiAmount.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                    }
                    val isUnlimited = delegatedBig >= UNLIMITED_RAW_THRESHOLD || delegatedUi >= 1_000_000_000.0
                    val heldUi = runCatching {
                        acct.rawAmount.trim().toBigIntegerOrNull()?.let { rawHeld ->
                            BigDecimal(rawHeld).movePointLeft(safeDecimals).toDouble()
                        }
                    }.getOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
                        ?: (acct.uiAmount.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0)

                    val safePrice = meta.priceUsd.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                    val exposedTokensNow = minOf(delegatedUi, heldUi)
                    val exposedNowUsd = exposedTokensNow * safePrice

                    approvalMapByAcct[acctAddr] = TokenDelegateApprovalItem(
                        tokenAccountAddress = acctAddr,
                        mint = mint,
                        programId = prog,
                        delegateAddress = delegate,
                        delegatedRawAmount = delegatedBig.toString(),
                        delegatedUiAmount = delegatedUi,
                        isUnlimitedAllowance = isUnlimited,
                        heldUiBalance = heldUi,
                        priceUsd = safePrice,
                        exposedNowUsd = exposedNowUsd,
                        symbol = meta.symbol,
                        name = meta.name,
                        imageUrl = meta.imageUrl,
                        isFrozen = isFrozen,
                    )
                }
            }

            val emptyList = emptyMapByAcct.values.sortedWith(
                compareByDescending<EmptyTokenAccountItem> { it.lamports }.thenBy { it.symbol },
            )
            val approvalList = approvalMapByAcct.values.sortedWith(
                compareByDescending<TokenDelegateApprovalItem> { it.exposedNowUsd }
                    .thenByDescending { it.heldUiBalance }
                    .thenBy { it.symbol },
            )

            return WalletCleanupReport(
                walletAddress = cleanWallet,
                network = if (network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet",
                emptyAccounts = emptyList,
                activeApprovals = approvalList,
                totalReclaimableLamports = emptyList.sumOf { it.lamports },
                totalExposedNowUsd = approvalList.sumOf { it.exposedNowUsd },
                scannedAtMs = scannedAtMs,
            )
        }

        /**
         * Builds an unsigned legacy Solana transaction executing 1..[MAX_CLEANUP_BATCH]
         * `TokenInstruction::CloseAccount` (opcode `9`) instructions across SPL Token and/or Token-2022.
         * 100% of reclaimed rent lamports are sent directly to [feePayerBase58] (0% platform fee).
         */
        fun buildCloseEmptyAccountsTransaction(
            feePayerBase58: String,
            accounts: List<EmptyTokenAccountItem>,
            recentBlockhashBase58: String,
        ): ByteArray {
            val cleanFeePayer = feePayerBase58.trim()
            val feePayer = Base58.decode(cleanFeePayer)
            val blockhash = Base58.decode(recentBlockhashBase58.trim())
            require(feePayer.size == 32 && blockhash.size == 32) {
                "Invalid fee payer public key or recent blockhash length"
            }

            val batch = accounts
                .filter {
                    val addr = it.tokenAccountAddress.trim()
                    val prog = it.programId.trim()
                    addr != cleanFeePayer &&
                        (prog == SPL_TOKEN_PROGRAM_ID || prog == TOKEN_2022_PROGRAM_ID)
                }
                .distinctBy { it.tokenAccountAddress.trim() }
                .take(MAX_CLEANUP_BATCH)
            require(batch.isNotEmpty()) { "Select at least one empty token account to close" }

            val accountBytesList = batch.map { item ->
                val decoded = Base58.decode(item.tokenAccountAddress.trim())
                require(decoded.size == 32) { "Invalid token account public key: ${item.tokenAccountAddress}" }
                decoded
            }

            val usedProgramIds = listOf(SPL_TOKEN_PROGRAM_ID, TOKEN_2022_PROGRAM_ID)
                .filter { pid -> batch.any { it.programId.trim() == pid } }
            val programBytesList = usedProgramIds.map { pid ->
                val decoded = Base58.decode(pid)
                require(decoded.size == 32) { "Invalid token program ID: $pid" }
                decoded
            }

            // Strict Solana Message account ordering:
            // [0] = feePayer (writable signer)
            // [1..K] = token accounts to close (writable non-signers)
            // [K+1..K+P] = SPL Token / Token-2022 program IDs (readonly non-signers)
            val keys = ArrayList<ByteArray>(1 + accountBytesList.size + programBytesList.size)
            keys += feePayer
            keys.addAll(accountBytesList)
            val programIndexById = HashMap<String, Int>(usedProgramIds.size)
            usedProgramIds.forEachIndexed { idx, pid ->
                programIndexById[pid] = keys.size
                keys += programBytesList[idx]
            }

            val out = ByteArrayOutputStream()
            // 1. Signature section (1 empty 64-byte slot for wallet signer)
            writeCompactU16(out, 1)
            out.write(ByteArray(64))

            // 2. Message header: [numRequiredSignatures=1, numReadonlySigned=0, numReadonlyUnsigned=P]
            out.write(1)
            out.write(0)
            out.write(usedProgramIds.size)

            // 3. Account keys
            writeCompactU16(out, keys.size)
            keys.forEach { out.write(it) }

            // 4. Recent blockhash
            out.write(blockhash)

            // 5. Compiled CloseAccount instructions: accounts = [accountToClose, destination=0, owner=0], data = [9]
            writeCompactU16(out, batch.size)
            batch.forEachIndexed { idx, item ->
                val tokenAcctIdx = 1 + idx
                val progIdx = programIndexById.getValue(item.programId.trim())
                out.write(progIdx)
                writeCompactU16(out, 3)
                out.write(tokenAcctIdx)
                out.write(0)
                out.write(0)
                writeCompactU16(out, 1)
                out.write(TOKEN_IX_CLOSE_ACCOUNT)
            }

            val serialized = out.toByteArray()
            check(serialized.size <= SOLANA_MAX_PACKET_BYTES) {
                "CloseAccount transaction exceeds Solana 1232-byte limit (${serialized.size} bytes)"
            }
            return serialized
        }

        /**
         * Builds an unsigned legacy Solana transaction executing 1..[MAX_CLEANUP_BATCH]
         * `TokenInstruction::Revoke` (opcode `5`) instructions across SPL Token and/or Token-2022.
         */
        fun buildRevokeApprovalsTransaction(
            feePayerBase58: String,
            approvals: List<TokenDelegateApprovalItem>,
            recentBlockhashBase58: String,
        ): ByteArray {
            val cleanFeePayer = feePayerBase58.trim()
            val feePayer = Base58.decode(cleanFeePayer)
            val blockhash = Base58.decode(recentBlockhashBase58.trim())
            require(feePayer.size == 32 && blockhash.size == 32) {
                "Invalid fee payer public key or recent blockhash length"
            }

            val batch = approvals
                .filter {
                    val addr = it.tokenAccountAddress.trim()
                    val prog = it.programId.trim()
                    !it.isFrozen &&
                        addr != cleanFeePayer &&
                        (prog == SPL_TOKEN_PROGRAM_ID || prog == TOKEN_2022_PROGRAM_ID)
                }
                .distinctBy { it.tokenAccountAddress.trim() }
                .take(MAX_CLEANUP_BATCH)
            require(batch.isNotEmpty()) { "Select at least one active token approval to revoke" }

            val accountBytesList = batch.map { item ->
                val decoded = Base58.decode(item.tokenAccountAddress.trim())
                require(decoded.size == 32) { "Invalid token account public key: ${item.tokenAccountAddress}" }
                decoded
            }

            val usedProgramIds = listOf(SPL_TOKEN_PROGRAM_ID, TOKEN_2022_PROGRAM_ID)
                .filter { pid -> batch.any { it.programId.trim() == pid } }
            val programBytesList = usedProgramIds.map { pid ->
                val decoded = Base58.decode(pid)
                require(decoded.size == 32) { "Invalid token program ID: $pid" }
                decoded
            }

            val keys = ArrayList<ByteArray>(1 + accountBytesList.size + programBytesList.size)
            keys += feePayer
            keys.addAll(accountBytesList)
            val programIndexById = HashMap<String, Int>(usedProgramIds.size)
            usedProgramIds.forEachIndexed { idx, pid ->
                programIndexById[pid] = keys.size
                keys += programBytesList[idx]
            }

            val out = ByteArrayOutputStream()
            writeCompactU16(out, 1)
            out.write(ByteArray(64))

            out.write(1)
            out.write(0)
            out.write(usedProgramIds.size)

            writeCompactU16(out, keys.size)
            keys.forEach { out.write(it) }

            out.write(blockhash)

            // Compiled Revoke instructions: accounts = [sourceTokenAccount, owner=0], data = [5]
            writeCompactU16(out, batch.size)
            batch.forEachIndexed { idx, item ->
                val tokenAcctIdx = 1 + idx
                val progIdx = programIndexById.getValue(item.programId.trim())
                out.write(progIdx)
                writeCompactU16(out, 2)
                out.write(tokenAcctIdx)
                out.write(0)
                writeCompactU16(out, 1)
                out.write(TOKEN_IX_REVOKE)
            }

            val serialized = out.toByteArray()
            check(serialized.size <= SOLANA_MAX_PACKET_BYTES) {
                "Revoke transaction exceeds Solana 1232-byte limit (${serialized.size} bytes)"
            }
            return serialized
        }
    }

    data class SenderSplAccount(
        val tokenAccount: String,
        val onChainMint: String,
        val canonicalMint: String,
        val tokenProgramId: String,
        val decimals: Int,
        val rawAmount: BigInteger,
    ) {
        val uiAmount: Double
            get() = BigDecimal(rawAmount).movePointLeft(decimals.coerceIn(0, 30)).toDouble()
    }

    /**
     * Finds the sender's funded token account for [targetMint] across SPL Token and Token-2022.
     * On Devnet the target is a canonical Mainnet mint, so each on-chain mint is first decoded through
     * its VIGIL Devnet Mirror mapping before matching.
     */
    suspend fun resolveSenderSplAccount(
        owner: String,
        targetMint: String,
        rpcUrl: String,
        isDevnet: Boolean,
    ): SenderSplAccount? = withContext(Dispatchers.IO) {
        val candidates = ArrayList<SenderSplAccount>()
        val rawRows = ArrayList<Triple<String, String, JSONObject>>()
        for (programId in listOf(SPL_TOKEN_PROGRAM_ID, TOKEN_2022_PROGRAM_ID)) {
            val filter = JSONObject().put("programId", programId)
            val cfg = JSONObject().put("encoding", "jsonParsed")
            val res = rpcPost(rpcUrl, "getTokenAccountsByOwner", JSONArray().put(owner.trim()).put(filter).put(cfg))
            val value = res.optJSONObject("result")?.optJSONArray("value") ?: continue
            for (i in 0 until value.length()) {
                val wrapper = value.optJSONObject(i) ?: continue
                val info = wrapper.optJSONObject("account")?.optJSONObject("data")
                    ?.optJSONObject("parsed")?.optJSONObject("info") ?: continue
                rawRows += Triple(wrapper.optString("pubkey"), programId, info)
            }
        }
        val mirrorMap = if (isDevnet) {
            resolveDevnetMirrorMints(rawRows.map { it.third.optString("mint") }, rpcUrl)
        } else {
            emptyMap()
        }
        for ((pubkey, programId, info) in rawRows) {
            if (!info.optString("state", "initialized").equals("initialized", ignoreCase = true)) continue
            val onChainMint = info.optString("mint").trim()
            val canonical = mirrorMap[onChainMint] ?: onChainMint
            if (canonical != targetMint && onChainMint != targetMint) continue
            val tokenAmount = info.optJSONObject("tokenAmount") ?: continue
            val raw = tokenAmount.optString("amount", "0").toBigIntegerOrNull() ?: BigInteger.ZERO
            if (raw.signum() <= 0) continue
            candidates += SenderSplAccount(
                tokenAccount = pubkey,
                onChainMint = onChainMint,
                canonicalMint = canonical,
                tokenProgramId = programId,
                decimals = tokenAmount.optInt("decimals", 0),
                rawAmount = raw,
            )
        }
        candidates.maxByOrNull { it.rawAmount }
    }

    suspend fun accountExists(address: String, rpcUrl: String): Boolean = withContext(Dispatchers.IO) {
        val cfg = JSONObject().put("encoding", "base64").put("commitment", "confirmed")
        val res = rpcPost(rpcUrl, "getAccountInfo", JSONArray().put(address.trim()).put(cfg))
        val value = res.optJSONObject("result")?.opt("value")
        value != null && value != JSONObject.NULL
    }

    suspend fun getSolBalance(address: String, rpcUrl: String = MAINNET_RPC): Double =
        withContext(Dispatchers.IO) {
            val res = rpcPost(rpcUrl, "getBalance", JSONArray().put(address))
            val lamports = res.optJSONObject("result")?.optLong("value", 0L) ?: 0L
            lamports.toDouble() / 1_000_000_000.0
        }

    suspend fun getLamportsBalance(address: String, rpcUrl: String = MAINNET_RPC): Long =
        withContext(Dispatchers.IO) {
            if (address.isBlank()) return@withContext 0L
            runCatching {
                val res = rpcPost(rpcUrl, "getBalance", JSONArray().put(address.trim()))
                res.optJSONObject("result")?.optLong("value", 0L) ?: 0L
            }.getOrDefault(0L)
        }

    suspend fun isSplMintInitialized(mintAddress: String, rpcUrl: String = MAINNET_RPC): Boolean =
        withContext(Dispatchers.IO) {
            if (mintAddress.isBlank()) return@withContext false
            runCatching {
                val cfg = JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed")
                val res = rpcPost(rpcUrl, "getAccountInfo", JSONArray().put(mintAddress.trim()).put(cfg))
                val value = res.optJSONObject("result")?.optJSONObject("value") ?: return@runCatching false
                val owner = value.optString("owner", "")
                val isInit = value.optJSONObject("data")
                    ?.optJSONObject("parsed")
                    ?.optJSONObject("info")
                    ?.optBoolean("isInitialized", false) ?: false
                owner == SPL_TOKEN_PROGRAM_ID && isInit
            }.getOrDefault(false)
        }

    /**
     * Resolves on-chain VIGIL Devnet Mirror SPL Mints back to their canonical 32-byte Mainnet mints
     * stored inside `freezeAuthority` directly from the phone's device IP on [rpcUrl].
     */
    suspend fun resolveDevnetMirrorMints(
        devnetMints: Collection<String>,
        rpcUrl: String = DEVNET_RPC,
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val unique = devnetMints
            .map { it.trim() }
            .filter { it.length in 32..44 && it != NATIVE_SOL_MINT }
            .distinct()
        if (unique.isEmpty()) return@withContext emptyMap()
        val resolved = LinkedHashMap<String, String>()
        for (chunk in unique.chunked(50)) {
            runCatching {
                val keysArr = JSONArray()
                chunk.forEach { keysArr.put(it) }
                val cfg = JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed")
                val res = rpcPost(rpcUrl, "getMultipleAccounts", JSONArray().put(keysArr).put(cfg))
                val valArr = res.optJSONObject("result")?.optJSONArray("value") ?: return@runCatching
                for (i in 0 until minOf(chunk.size, valArr.length())) {
                    val acc = valArr.optJSONObject(i) ?: continue
                    if (acc.optString("owner") != SPL_TOKEN_PROGRAM_ID) continue
                    val parsed = acc.optJSONObject("data")?.optJSONObject("parsed") ?: continue
                    if (parsed.optString("type") != "mint") continue
                    val info = parsed.optJSONObject("info") ?: continue
                    if (!info.optBoolean("isInitialized", false)) continue
                    val freezeAuth = info.optString("freezeAuthority").trim()
                    val mintAuth = info.optString("mintAuthority").trim()
                    if (mintAuth.length in 32..44 && freezeAuth.length in 32..44) {
                        resolved[chunk[i]] = freezeAuth
                    }
                }
            }
        }
        resolved
    }

    /**
     * Distinguishes a standard Solana wallet address (System Program owned or unfunded wallet)
     * from an SPL/Token-2022 token mint so scanned wallet QR codes never dead-end on a 404.
     */
    suspend fun isLikelyWalletAddress(address: String, rpcUrl: String = MAINNET_RPC): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = JSONObject().put("encoding", "jsonParsed")
                val params = JSONArray().put(address).put(cfg)
                val res = rpcPost(rpcUrl, "getAccountInfo", params)
                val value = res.optJSONObject("result")?.optJSONObject("value")
                    ?: return@runCatching true // unfunded or brand-new wallet keypair
                val owner = value.optString("owner", "")
                val parsedType = value.optJSONObject("data")
                    ?.optJSONObject("parsed")
                    ?.optString("type", "")
                    .orEmpty()
                owner == SYSTEM_PROGRAM_ID || (parsedType != "mint")
            }.getOrDefault(false)
        }

    /**
     * Fetches non-zero fungible SPL & Token-2022 token balances for any Solana wallet
     * directly from Solana RPC using the device's own IP (avoiding shared datacenter RPC limits).
     */
    suspend fun getSplTokenBalances(
        address: String,
        rpcUrl: String = MAINNET_RPC,
    ): Map<String, Double> = withContext(Dispatchers.IO) {
        val balances = linkedMapOf<String, Double>()
        for (programId in listOf(SPL_TOKEN_PROGRAM_ID, TOKEN_2022_PROGRAM_ID)) {
            runCatching {
                val filter = JSONObject().put("programId", programId)
                val cfg = JSONObject().put("encoding", "jsonParsed")
                val params = JSONArray().put(address).put(filter).put(cfg)
                val res = rpcPost(rpcUrl, "getTokenAccountsByOwner", params)
                val accounts = res.optJSONObject("result")?.optJSONArray("value") ?: return@runCatching
                for (i in 0 until accounts.length()) {
                    val info = accounts.optJSONObject(i)
                        ?.optJSONObject("account")
                        ?.optJSONObject("data")
                        ?.optJSONObject("parsed")
                        ?.optJSONObject("info") ?: continue
                    val mint = info.optString("mint").orEmpty()
                    val tokenAmount = info.optJSONObject("tokenAmount") ?: continue
                    val decimals = tokenAmount.optInt("decimals", 0)
                    val uiAmount = tokenAmount.optDouble("uiAmount", 0.0)
                    if (mint.length < 32 || !uiAmount.isFinite() || uiAmount <= 0.0) continue
                    if (decimals == 0 && uiAmount == 1.0) continue // skip NFTs
                    balances[mint] = (balances[mint] ?: 0.0) + uiAmount
                }
            }
        }
        balances
    }

    /**
     * Scans all SPL Token and Token-2022 accounts owned by [address] on [rpcUrl] to detect:
     * 1. Zero-balance empty token accounts whose rent-exempt SOL deposit can be safely reclaimed.
     * 2. Active third-party `delegate` token approvals that can transfer tokens from the wallet.
     */
    suspend fun scanWalletCleanup(
        address: String,
        rpcUrl: String = MAINNET_RPC,
        network: String = "mainnet",
        knownMeta: Map<String, CleanupTokenMeta> = emptyMap(),
    ): WalletCleanupReport = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        val parsedRaw = ArrayList<RawParsedTokenAccount>()

        for (programId in listOf(SPL_TOKEN_PROGRAM_ID, TOKEN_2022_PROGRAM_ID)) {
            val filter = JSONObject().put("programId", programId)
            val cfg = JSONObject().put("encoding", "jsonParsed")
            val params = JSONArray().put(cleanAddr).put(filter).put(cfg)
            val res = rpcPost(rpcUrl, "getTokenAccountsByOwner", params)
            if (res.has("error") && !res.isNull("error")) {
                val errMsg = res.optJSONObject("error")?.optString("message") ?: "Solana RPC error"
                throw IllegalStateException(errMsg)
            }
            val accounts = res.optJSONObject("result")?.optJSONArray("value") ?: JSONArray()
            for (i in 0 until accounts.length()) {
                val wrapper = accounts.optJSONObject(i) ?: continue
                val pubkey = wrapper.optString("pubkey").trim()
                val acctObj = wrapper.optJSONObject("account") ?: continue
                val lamports = acctObj.optLong("lamports", 0L)
                val info = acctObj.optJSONObject("data")
                    ?.optJSONObject("parsed")
                    ?.optJSONObject("info") ?: continue

                val mint = info.optString("mint").trim()
                val owner = info.optString("owner").trim()
                val state = info.optString("state", "initialized").trim()
                val closeAuth = if (info.has("closeAuthority") && !info.isNull("closeAuthority")) {
                    info.optString("closeAuthority").trim().takeIf { it.isNotBlank() && it != "null" }
                } else {
                    null
                }

                val tokenAmount = info.optJSONObject("tokenAmount") ?: continue
                val rawAmount = tokenAmount.optString("amount", "0").trim()
                val decimals = tokenAmount.optInt("decimals", 0)
                val uiAmount = tokenAmount.optString("uiAmountString").toDoubleOrNull()
                    ?: tokenAmount.optDouble("uiAmount", 0.0)

                val delegateAddr = if (info.has("delegate") && !info.isNull("delegate")) {
                    info.optString("delegate").trim().takeIf { it.isNotBlank() && it != "null" }
                } else {
                    null
                }
                val delegatedObj = info.optJSONObject("delegatedAmount")
                val delegatedRaw = delegatedObj?.optString("amount", "0")?.trim() ?: "0"
                val delegatedUi = delegatedObj?.optString("uiAmountString")?.toDoubleOrNull()
                    ?: delegatedObj?.optDouble("uiAmount", 0.0)
                    ?: 0.0

                var hasWithheldFee = false
                var hasConfidentialExt = false
                var isNonTransferable = false
                val extensions = info.optJSONArray("extensions")
                if (extensions != null) {
                    for (j in 0 until extensions.length()) {
                        val ext = extensions.optJSONObject(j) ?: continue
                        when (ext.optString("extension")) {
                            "transferFeeAmount" -> {
                                val withheld = ext.optJSONObject("state")
                                    ?.optString("withheldAmount", "0")
                                    ?.trim() ?: "0"
                                if (withheld != "0" && (withheld.toBigIntegerOrNull() ?: BigInteger.ZERO) > BigInteger.ZERO) {
                                    hasWithheldFee = true
                                }
                            }
                            "confidentialTransferAccount" -> {
                                hasConfidentialExt = true
                            }
                            "nonTransferableAccount", "nonTransferable" -> {
                                isNonTransferable = true
                            }
                        }
                    }
                }

                parsedRaw += RawParsedTokenAccount(
                    tokenAccountAddress = pubkey,
                    programId = programId,
                    lamports = lamports,
                    mint = mint,
                    owner = owner,
                    state = state,
                    closeAuthority = closeAuth,
                    rawAmount = rawAmount,
                    decimals = decimals,
                    uiAmount = if (uiAmount.isFinite()) uiAmount else 0.0,
                    delegateAddress = delegateAddr,
                    delegatedRawAmount = delegatedRaw,
                    delegatedUiAmount = if (delegatedUi.isFinite()) delegatedUi else 0.0,
                    hasNonZeroWithheldFee = hasWithheldFee,
                    hasConfidentialTransferExtension = hasConfidentialExt,
                    isNonTransferableExtension = isNonTransferable,
                )
            }
        }

        evaluateCleanupCandidates(
            walletAddress = cleanAddr,
            network = network,
            rawAccounts = parsedRaw,
            knownMeta = knownMeta,
        )
    }

    suspend fun getLatestBlockhash(rpcUrl: String = DEVNET_RPC): String =
        withContext(Dispatchers.IO) {
            val params = JSONArray().put(JSONObject().put("commitment", "confirmed"))
            val res = rpcPost(rpcUrl, "getLatestBlockhash", params)
            res.getJSONObject("result")
                .getJSONObject("value")
                .getString("blockhash")
        }

    suspend fun requestDevnetAirdrop(address: String, lamports: Long = 1_000_000_000L): String =
        withContext(Dispatchers.IO) {
            val params = JSONArray().put(address).put(lamports)
            val res = rpcPost(DEVNET_RPC, "requestAirdrop", params)
            res.optString("result").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException(
                    res.optJSONObject("error")?.optString("message") ?: "Devnet faucet rate-limited"
                )
        }

    /**
     * Checks whether the connected wallet owns a Seeker Genesis Token (SGT)
     * in the official Token-2022 group GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te.
     */
    suspend fun checkOnChainSgt(address: String, rpcUrl: String = MAINNET_RPC): Pair<Boolean, String?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val filter = JSONObject().put("programId", TOKEN_2022_PROGRAM_ID)
                val cfg = JSONObject().put("encoding", "jsonParsed")
                val params = JSONArray().put(address).put(filter).put(cfg)
                val res = rpcPost(rpcUrl, "getTokenAccountsByOwner", params)
                val accounts = res.optJSONObject("result")?.optJSONArray("value") ?: return@runCatching false to null

                val mints = mutableListOf<String>()
                for (i in 0 until minOf(20, accounts.length())) {
                    val info = accounts.getJSONObject(i)
                        .optJSONObject("account")
                        ?.optJSONObject("data")
                        ?.optJSONObject("parsed")
                        ?.optJSONObject("info")
                    val amount = info?.optJSONObject("tokenAmount")?.optString("amount")?.toLongOrNull() ?: 0L
                    val mint = info?.optString("mint").orEmpty()
                    if (amount >= 1L && mint.length > 20) mints += mint
                }
                if (mints.isEmpty()) return@runCatching false to null

                val multiParams = JSONArray()
                    .put(JSONArray(mints))
                    .put(JSONObject().put("encoding", "jsonParsed"))
                val mintRes = rpcPost(rpcUrl, "getMultipleAccounts", multiParams)
                val values = mintRes.optJSONObject("result")?.optJSONArray("value") ?: return@runCatching false to null
                for (i in 0 until values.length()) {
                    if (values.isNull(i)) continue
                    val extensions = values.getJSONObject(i)
                        .optJSONObject("data")
                        ?.optJSONObject("parsed")
                        ?.optJSONObject("info")
                        ?.optJSONArray("extensions") ?: continue
                    for (j in 0 until extensions.length()) {
                        val ext = extensions.getJSONObject(j)
                        if (ext.optString("extension") == "tokenGroupMember" &&
                            ext.optJSONObject("state")?.optString("group") == SGT_GROUP_ADDRESS
                        ) {
                            return@runCatching true to mints[i]
                        }
                    }
                }
                false to null
            }.getOrElse { false to null }
        }

    enum class TxConfirmation {
        CONFIRMED,
        FAILED,
        SUBMITTED_PENDING,
    }

    /**
     * Polls Solana JSON-RPC `getSignatureStatuses` for up to [timeoutMs] until the
     * transaction reaches `confirmed` or `finalized`, or reports an on-chain error.
     */
    suspend fun pollSignatureConfirmation(
        signatureBase58: String,
        rpcUrl: String = MAINNET_RPC,
        timeoutMs: Long = 28_000L,
    ): TxConfirmation = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            runCatching {
                val params = JSONArray()
                    .put(JSONArray().put(signatureBase58))
                    .put(JSONObject().put("searchTransactionHistory", true))
                val res = rpcPost(rpcUrl, "getSignatureStatuses", params)
                val statusObj = res.optJSONObject("result")
                    ?.optJSONArray("value")
                    ?.optJSONObject(0)
                if (statusObj != null) {
                    if (!statusObj.isNull("err")) {
                        return@withContext TxConfirmation.FAILED
                    }
                    val conf = statusObj.optString("confirmationStatus", "")
                    if (conf == "confirmed" || conf == "finalized") {
                        return@withContext TxConfirmation.CONFIRMED
                    }
                }
            }
            kotlinx.coroutines.delay(1_800L)
        }
        TxConfirmation.SUBMITTED_PENDING
    }

    /**
     * Fetches full archival Solana wallet transaction history directly from official Solana RPC
     * using the phone's own IP (avoids datacenter RPC blocks and pruned 36h public nodes!).
     * Supports unlimited cursor pagination via [before] all the way back to wallet genesis.
     */
    suspend fun fetchArchivalWalletHistory(
        address: String,
        network: String = "mainnet",
        limit: Int = 20,
        before: String? = null,
        solPriceUsd: Double = 0.0,
        solImageUrl: String? = null,
        knownTokens: Map<String, Triple<String, Double, String?>> = emptyMap(),
    ): WalletHistoryPage = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        val safeLimit = limit.coerceIn(1, 25)
        val isDevnet = network.equals("devnet", ignoreCase = true)
        val rpcUrl = if (isDevnet) DEVNET_RPC else MAINNET_RPC
        val clusterQuery = if (isDevnet) "?cluster=devnet" else ""

        val sigCfg = JSONObject().put("limit", safeLimit)
        if (!before.isNullOrBlank() && before.trim().length >= 60) {
            sigCfg.put("before", before.trim())
        }
        val sigRes = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(cleanAddr).put(sigCfg), preferArchival = true)
        val sigArr = sigRes.optJSONArray("result") ?: JSONArray()
        if (sigArr.length() == 0) {
            return@withContext WalletHistoryPage(
                address = cleanAddr,
                network = if (isDevnet) "devnet" else "mainnet",
                items = emptyList(),
                nextBefore = null,
                hasMore = false,
            )
        }

        data class SigRow(
            val signature: String,
            val err: Boolean,
            val blockTimeSec: Long,
            val memo: String?,
        )

        val rows = ArrayList<SigRow>(sigArr.length())
        for (i in 0 until sigArr.length()) {
            val o = sigArr.optJSONObject(i) ?: continue
            val sig = o.optString("signature").trim()
            if (sig.isBlank()) continue
            val rawMemo = if (o.isNull("memo")) null else o.optString("memo")
                ?.replace(Regex("^\\[\\d+]\\s*"), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            rows += SigRow(
                signature = sig,
                err = !o.isNull("err"),
                blockTimeSec = o.optLong("blockTime", 0L),
                memo = rawMemo,
            )
        }

        // Batch getTransaction in chunks of 10 with maxSupportedTransactionVersion = 1
        val txMap = HashMap<String, JSONObject>(rows.size)
        for (offset in rows.indices step 10) {
            val chunk = rows.subList(offset, minOf(offset + 10, rows.size))
            val batchReq = JSONArray()
            chunk.forEachIndexed { idx, row ->
                batchReq.put(
                    JSONObject()
                        .put("jsonrpc", "2.0")
                        .put("id", idx)
                        .put("method", "getTransaction")
                        .put(
                            "params",
                            JSONArray()
                                .put(row.signature)
                                .put(
                                    JSONObject()
                                        .put("encoding", "jsonParsed")
                                        .put("maxSupportedTransactionVersion", 1),
                                ),
                        ),
                )
            }
            runCatching {
                val respArr = rpcBatchPost(rpcUrl, batchReq, preferArchival = true)
                for (i in 0 until respArr.length()) {
                    val entry = respArr.optJSONObject(i) ?: continue
                    val id = entry.optInt("id", -1)
                    val txObj = entry.optJSONObject("result") ?: continue
                    if (id in chunk.indices) {
                        txMap[chunk[id].signature] = txObj
                    }
                }
            }
        }

        val devnetHistoryMirrorMap: Map<String, String> = if (network == "devnet") {
            val txMints = HashSet<String>()
            for (tx in txMap.values) {
                val m = tx.optJSONObject("meta") ?: continue
                for (field in listOf("preTokenBalances", "postTokenBalances")) {
                    val arr = m.optJSONArray(field) ?: continue
                    for (i in 0 until arr.length()) {
                        val mintStr = arr.optJSONObject(i)?.optString("mint")?.trim().orEmpty()
                        if (mintStr.length in 32..44 && mintStr != NATIVE_SOL_MINT) txMints += mintStr
                    }
                }
            }
            resolveDevnetMirrorMints(txMints, rpcUrl)
        } else {
            emptyMap()
        }

        fun shortAddr(a: String): String =
            if (a.length <= 12) a else "${a.take(4)}...${a.takeLast(4)}"

        fun canonicalMintOf(mint: String): String = devnetHistoryMirrorMap[mint] ?: mint

        fun resolveMeta(mint: String): Triple<String, Double, String?> {
            if (mint == NATIVE_SOL_MINT) return Triple("SOL", solPriceUsd, solImageUrl)
            val canonical = canonicalMintOf(mint)
            knownTokens[canonical]?.let { return it }
            knownTokens[mint]?.let { return it }
            val sym = KNOWN_MINT_SYMBOLS[canonical] ?: canonical.take(4).uppercase()
            val price = if (sym == "USDC" || sym == "USDT" || sym == "PYUSD" || sym == "USDS") 1.0 else 0.0
            return Triple(sym, price, null)
        }

        val items = rows.map { row ->
            val tx = txMap[row.signature]
            val meta = tx?.optJSONObject("meta")
            val message = tx?.optJSONObject("transaction")?.optJSONObject("message")
            val failed = row.err || (meta != null && !meta.isNull("err"))
            val feeLamports = meta?.optLong("fee", 5_000L) ?: 5_000L
            val feeSol = feeLamports.toDouble() / 1_000_000_000.0

            val pubkeys = ArrayList<String>()
            val rawKeys = message?.optJSONArray("accountKeys")
            if (rawKeys != null) {
                for (i in 0 until rawKeys.length()) {
                    val item = rawKeys.opt(i)
                    val pk = when (item) {
                        is String -> item
                        is JSONObject -> item.optString("pubkey")
                        else -> ""
                    }
                    if (pk.isNotBlank()) pubkeys += pk
                }
            }
            val loaded = meta?.optJSONObject("loadedAddresses")
            for (field in listOf("writable", "readonly")) {
                val arr = loaded?.optJSONArray(field) ?: continue
                for (i in 0 until arr.length()) {
                    val pk = arr.optString(i)
                    if (pk.isNotBlank()) pubkeys += pk
                }
            }

            val walletIdx = pubkeys.indexOf(cleanAddr)
            val isFeePayer = walletIdx == 0
            var solDelta = 0.0
            val preBals = meta?.optJSONArray("preBalances")
            val postBals = meta?.optJSONArray("postBalances")
            if (walletIdx >= 0 && preBals != null && postBals != null &&
                walletIdx < preBals.length() && walletIdx < postBals.length()
            ) {
                val pre = preBals.optLong(walletIdx, 0L)
                val post = postBals.optLong(walletIdx, 0L)
                val netLamports = post - pre + if (isFeePayer) feeLamports else 0L
                if (abs(netLamports) >= 1_000L) {
                    solDelta = netLamports.toDouble() / 1_000_000_000.0
                }
            }

            val preTokens = HashMap<String, Double>()
            val postTokens = HashMap<String, Double>()
            fun ingestTokenBalances(arr: JSONArray?, target: HashMap<String, Double>) {
                if (arr == null) return
                for (i in 0 until arr.length()) {
                    val tb = arr.optJSONObject(i) ?: continue
                    if (tb.optString("owner") != cleanAddr) continue
                    val mint = tb.optString("mint").trim()
                    if (mint.isBlank()) continue
                    val uiObj = tb.optJSONObject("uiTokenAmount") ?: continue
                    val amt = uiObj.optString("uiAmountString").toDoubleOrNull()
                        ?: uiObj.optDouble("uiAmount", 0.0)
                    if (amt.isFinite()) {
                        target[mint] = (target[mint] ?: 0.0) + amt
                    }
                }
            }
            ingestTokenBalances(meta?.optJSONArray("preTokenBalances"), preTokens)
            ingestTokenBalances(meta?.optJSONArray("postTokenBalances"), postTokens)

            val legs = ArrayList<Pair<String, Double>>()
            val allMints = (preTokens.keys + postTokens.keys)
            for (mint in allMints) {
                val delta = (postTokens[mint] ?: 0.0) - (preTokens[mint] ?: 0.0)
                if (abs(delta) > 1e-9) {
                    if (mint == NATIVE_SOL_MINT) {
                        solDelta += delta
                    } else {
                        legs += mint to delta
                    }
                }
            }
            if (abs(solDelta) >= 0.00001) {
                legs += NATIVE_SOL_MINT to solDelta
            }

            val nonDexProtocols = setOf("Memo", "Solana Stake", "Solana Vote", "Compute")
            var protocol: String? = null
            var fallbackNonDexProtocol: String? = null
            for (pk in pubkeys) {
                val pName = KNOWN_PROGRAMS[pk] ?: continue
                if (pName == "Compute") continue
                if (pName !in nonDexProtocols) {
                    protocol = pName
                    break
                } else if (fallbackNonDexProtocol == null) {
                    fallbackNonDexProtocol = pName
                }
            }
            if (protocol == null) {
                protocol = fallbackNonDexProtocol
            }

            var counterparty: String? = null
            val ixs = message?.optJSONArray("instructions")
            if (ixs != null) {
                for (i in 0 until ixs.length()) {
                    val parsed = ixs.optJSONObject(i)?.optJSONObject("parsed") ?: continue
                    val type = parsed.optString("type")
                    if (type == "transfer" || type == "transferChecked") {
                        val info = parsed.optJSONObject("info") ?: continue
                        val src = info.optString("source").takeIf { it.isNotBlank() }
                        val dst = info.optString("destination").takeIf { it.isNotBlank() }
                        val auth = info.optString("authority").takeIf { it.isNotBlank() }
                        if (src != null && src != cleanAddr && dst == cleanAddr) counterparty = src
                        else if (dst != null && dst != cleanAddr && (src == cleanAddr || auth == cleanAddr)) counterparty = dst
                        if (counterparty != null) break
                    }
                }
            }
            if (counterparty == null && pubkeys.size >= 2) {
                counterparty = pubkeys.firstOrNull { pk ->
                    pk != cleanAddr &&
                        !KNOWN_PROGRAMS.containsKey(pk) &&
                        pk != SPL_TOKEN_PROGRAM_ID &&
                        pk != TOKEN_2022_PROGRAM_ID &&
                        pk != SYSTEM_PROGRAM_ID &&
                        pk != "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"
                }
            }

            val inflows = legs.filter { it.second > 0.0 }
            val outflows = legs.filter { it.second < 0.0 }

            val kind: WalletTxKind
            val title: String
            val subtitle: String
            var primaryMint: String? = NATIVE_SOL_MINT
            var primaryDelta = 0.0
            var secondaryMint: String? = null
            var secondaryDelta: Double? = null

            when {
                failed -> {
                    kind = WalletTxKind.FAILED
                    title = if (protocol != null) "$protocol failed" else "Transaction failed"
                    subtitle = protocol ?: shortAddr(row.signature)
                    primaryDelta = solDelta
                }
                inflows.isNotEmpty() && outflows.isNotEmpty() -> {
                    kind = WalletTxKind.SWAP
                    val rec = inflows.first()
                    val sp = outflows.first()
                    val recMeta = resolveMeta(rec.first)
                    val spMeta = resolveMeta(sp.first)
                    primaryMint = canonicalMintOf(rec.first)
                    primaryDelta = rec.second
                    secondaryMint = canonicalMintOf(sp.first)
                    secondaryDelta = sp.second
                    title = "Swapped ${spMeta.first} to ${recMeta.first}"
                    subtitle = protocol ?: if (network == "devnet") "VIGIL Devnet Pool" else "Solana DEX"
                }
                inflows.isNotEmpty() -> {
                    kind = WalletTxKind.RECEIVE
                    val rec = inflows.first()
                    val recMeta = resolveMeta(rec.first)
                    primaryMint = canonicalMintOf(rec.first)
                    primaryDelta = rec.second
                    title = "Received ${recMeta.first}"
                    subtitle = counterparty?.let { "From ${shortAddr(it)}" } ?: protocol ?: "Solana transfer"
                }
                outflows.isNotEmpty() -> {
                    kind = WalletTxKind.SEND
                    val sp = outflows.first()
                    val spMeta = resolveMeta(sp.first)
                    primaryMint = canonicalMintOf(sp.first)
                    primaryDelta = sp.second
                    title = "Sent ${spMeta.first}"
                    subtitle = counterparty?.let { "To ${shortAddr(it)}" } ?: protocol ?: "Solana transfer"
                }
                else -> {
                    kind = WalletTxKind.CONTRACT
                    primaryMint = NATIVE_SOL_MINT
                    primaryDelta = 0.0
                    title = if (protocol != null) "$protocol interaction" else "App interaction"
                    subtitle = row.memo ?: shortAddr(row.signature)
                }
            }

            val pMeta = resolveMeta(primaryMint ?: NATIVE_SOL_MINT)
            val sMeta = secondaryMint?.let { resolveMeta(it) }
            val usdVal = if (pMeta.second > 0.0 && abs(primaryDelta) > 0.0) abs(primaryDelta) * pMeta.second else null
            val blockTimeMs = if (row.blockTimeSec > 0L) row.blockTimeSec * 1_000L else System.currentTimeMillis()

            WalletHistoryItem(
                signature = row.signature,
                blockTimeMs = blockTimeMs,
                status = if (failed) "Failed" else "Confirmed",
                kind = kind,
                title = title,
                subtitle = subtitle,
                primarySymbol = pMeta.first,
                primaryMint = primaryMint,
                primaryImageUrl = pMeta.third,
                primaryDelta = primaryDelta,
                primaryUsdValue = usdVal,
                secondarySymbol = sMeta?.first,
                secondaryMint = secondaryMint,
                secondaryDelta = secondaryDelta,
                counterparty = counterparty,
                protocol = protocol,
                feeSol = feeSol,
                memo = row.memo,
                network = if (isDevnet) "devnet" else "mainnet",
                explorerUrl = "https://solscan.io/tx/${row.signature}$clusterQuery",
            )
        }

        val nextBefore = rows.lastOrNull()?.signature
        val hasMore = rows.size >= safeLimit
        WalletHistoryPage(
            address = cleanAddr,
            network = if (isDevnet) "devnet" else "mainnet",
            items = items,
            nextBefore = nextBefore,
            hasMore = hasMore,
        )
    }

    private fun rpcEndpointsFor(rpcUrl: String, preferArchival: Boolean): List<String> = when {
        rpcUrl == DEVNET_RPC -> listOf(DEVNET_RPC)
        rpcUrl == MAINNET_RPC || rpcUrl == PUBLICNODE_MAINNET_RPC ->
            if (preferArchival) MAINNET_RPCS_ARCHIVAL else MAINNET_RPCS_FAST
        else -> listOf(rpcUrl, PUBLICNODE_MAINNET_RPC, MAINNET_RPC).distinct()
    }

    private fun rpcBatchPost(
        rpcUrl: String,
        batchPayload: JSONArray,
        preferArchival: Boolean = false,
    ): JSONArray {
        val endpoints = rpcEndpointsFor(rpcUrl, preferArchival)
        var lastError: Throwable? = null
        for (endpoint in endpoints) {
            val res = runCatching { rpcBatchPostSingle(endpoint, batchPayload) }
            if (res.isSuccess) return res.getOrThrow()
            lastError = res.exceptionOrNull()
        }
        throw (lastError as? Exception) ?: IllegalStateException("Solana RPC batch request failed")
    }

    private fun rpcBatchPostSingle(rpcUrl: String, batchPayload: JSONArray): JSONArray {
        val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 14_000
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { it.write(batchPayload.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it)).use { br -> br.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Solana RPC Batch HTTP $code: ${body.take(160)}")
            }
            JSONArray(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun rpcPost(
        rpcUrl: String,
        method: String,
        params: JSONArray,
        preferArchival: Boolean = false,
    ): JSONObject {
        val endpoints = rpcEndpointsFor(rpcUrl, preferArchival)
        var lastError: Throwable? = null
        for (endpoint in endpoints) {
            val res = runCatching { rpcPostSingle(endpoint, method, params) }
            if (res.isSuccess) return res.getOrThrow()
            lastError = res.exceptionOrNull()
        }
        throw (lastError as? Exception) ?: IllegalStateException("Solana RPC $method failed")
    }

    private fun rpcPostSingle(rpcUrl: String, method: String, params: JSONArray): JSONObject {
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 1)
            .put("method", method)
            .put("params", params)
            .toString()

        val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it)).use { br -> br.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Solana RPC HTTP $code: ${body.take(160)}")
            }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }
}
