package com.vigilseeker.app.data

import com.funkatronics.encoders.Base58
import kotlinx.coroutines.CancellationException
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
import java.util.Base64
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

    data class IncomingSplitTransfer(
        val signature: String,
        val receivedAmount: Double,
        val blockTimeMs: Long,
        val accountKeys: Set<String> = emptySet(),
    )

    companion object {
        const val DEVNET_RPC = "https://api.devnet.solana.com"
        const val MAGICBLOCK_DEVNET_RPC = "https://rpc.magicblock.app/devnet"
        const val RPCPOOL_DEVNET_RPC = "https://devnet.rpcpool.com"
        const val ONFINALITY_DEVNET_RPC = "https://solana-devnet.api.onfinality.io/public"
        const val MAINNET_RPC = "https://api.mainnet-beta.solana.com"
        const val PUBLICNODE_MAINNET_RPC = "https://solana-rpc.publicnode.com"
        val DEVNET_PROXY_RPC = "${VigilApiClient.DEFAULT_PROXY_URL}/api/v1/rpc?network=devnet"
        val MAINNET_PROXY_RPC = "${VigilApiClient.DEFAULT_PROXY_URL}/api/v1/rpc?network=mainnet"
        val DEVNET_LEGACY_PROXY_RPC = "${VigilApiClient.LEGACY_WORKERS_PROXY_URL}/api/v1/rpc?network=devnet"
        val MAINNET_LEGACY_PROXY_RPC = "${VigilApiClient.LEGACY_WORKERS_PROXY_URL}/api/v1/rpc?network=mainnet"
        val DEVNET_RPCS = listOf(
            DEVNET_PROXY_RPC,
            MAGICBLOCK_DEVNET_RPC,
            RPCPOOL_DEVNET_RPC,
            ONFINALITY_DEVNET_RPC,
            DEVNET_RPC,
            DEVNET_LEGACY_PROXY_RPC,
        )
        val MAINNET_RPCS_FAST = listOf(PUBLICNODE_MAINNET_RPC, MAINNET_RPC, MAINNET_PROXY_RPC, MAINNET_LEGACY_PROXY_RPC)
        val MAINNET_RPCS_INDEXED = listOf(MAINNET_RPC, MAINNET_PROXY_RPC, PUBLICNODE_MAINNET_RPC, MAINNET_LEGACY_PROXY_RPC)
        val MAINNET_RPCS_ARCHIVAL = listOf(MAINNET_RPC, MAINNET_PROXY_RPC, PUBLICNODE_MAINNET_RPC, MAINNET_LEGACY_PROXY_RPC)
        const val SYSTEM_PROGRAM_ID = "11111111111111111111111111111111"
        const val MEMO_PROGRAM_ID = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"
        const val SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
        const val TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
        const val SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
        const val SGT_MINT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4"

        /**
         * Spec-compliant Seeker Genesis Token (SGT) mint validator matching `@solana-mobile/skr-genesis-token`:
         * requires ALL THREE on-chain proofs on the Token-2022 mint:
         * 1. `mintAuthority` == GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4
         * 2. `tokenGroupMember` extension group == GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te
         * 3. `metadataPointer` extension metadataAddress == GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te
         */
        fun isOfficialSgtMint(
            mintAuthority: String?,
            tokenGroupMemberGroup: String?,
            metadataPointerAddress: String?,
        ): Boolean =
            mintAuthority == SGT_MINT_AUTHORITY &&
                tokenGroupMemberGroup == SGT_GROUP_ADDRESS &&
                metadataPointerAddress == SGT_GROUP_ADDRESS
        const val NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112"
        const val MAINNET_USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val DEVNET_USDC_MINT = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU"
        const val MAX_CLEANUP_BATCH = 12
        const val MAX_DUST_BURN_BATCH = 5
        const val TOKEN_IX_REVOKE: Int = 5
        const val TOKEN_IX_CLOSE_ACCOUNT: Int = 9
        const val TOKEN_IX_BURN_CHECKED: Int = 15
        private const val SOLANA_MAX_PACKET_BYTES = 1232
        private val UNLIMITED_RAW_THRESHOLD = BigInteger("1000000000000000000")
        private val U64_MAX_BIG = BigInteger("18446744073709551615")

        val CANONICAL_DEVNET_MIRROR_MINTS = listOf(
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
            "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
            "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
            "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
            "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", // EURC
            "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So", // mSOL
            "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
            "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1", // bSOL
            "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v", // JupSOL
            "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", // SKR
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", // JUP
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", // BONK
            "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", // RAY
            "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE", // ORCA
            "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL", // JTO
            "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3", // PYTH
            "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", // WIF
            "2zMMhcVQEXDtdEjfvsFS7oL7H13fA26zK1zQ8E7Zpump", // PENGU
            "6p6xgHyF7AeE6TZkSmFsko444wqoP15icUSqi2jfGiPN", // TRUMP
            "rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof", // RENDER
            "hntyVP6YFm1Hg25TN9WGLqM12b8TQmcknKrdu1oxWux", // HNT
            "7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr", // POPCAT
            "9BB6NFEcjBCtnNLFko2FqVQBq8HHM13kCyYcdQbgpump", // FARTCOIN
            "MEW1gQWJ3nEXg2qgERiKu7FAFj79PHvQVREQUzScPP5", // MEW
            "KMNo3nJsBXfcpJTVhZcXLW7RmTwTt4GVFE7suUBo9sS", // KMNO
            "DriFtupJYLTosbwoN8koMbEYSx54aFAVLddWsbksjwg7", // DRIFT
            "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh", // WBTC
            "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij", // cbBTC
            "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs", // WETH
        )

        private val DEVNET_MIRROR_MEMO_REGEX =
            Regex("VIGIL_M2:([1-9A-HJ-NP-Za-km-z]{32,44}):([1-9A-HJ-NP-Za-km-z]{32,44})")
        private val MEMO_PREFIX_REGEX = Regex("^\\[\\d+]\\s*")
        private val mintDecimalsCache = java.util.concurrent.ConcurrentHashMap<String, Int>()
        private val derivedAtaCache = java.util.concurrent.ConcurrentHashMap<String, String>()

        /**
         * Exact byte-for-byte mirror of proxy/src/devnetDex.ts `deriveDevnetMirrorMint`:
         * Pubkey::create_with_seed(vaultPubkey, "v2:" + sha256("vigil-devnet-mint-v1:" + mainnetMint)[0..12], SPL_TOKEN_PROGRAM_ID)
         */
        fun deriveDevnetMirrorMint(mainnetMint: String, vaultPubkeyBase58: String): String {
            val cleanMainnet = mainnetMint.trim()
            val cleanVault = vaultPubkeyBase58.trim()
            val sha = MessageDigest.getInstance("SHA-256")
            val digest = sha.digest("vigil-devnet-mint-v1:$cleanMainnet".toByteArray(Charsets.UTF_8))
            val hexSb = StringBuilder(24)
            for (i in 0 until 12) {
                val b = digest[i].toInt() and 0xFF
                hexSb.append("0123456789abcdef"[b ushr 4])
                hexSb.append("0123456789abcdef"[b and 0x0F])
            }
            val seedBytes = "v2:$hexSb".toByteArray(Charsets.UTF_8)
            val baseBytes = Base58.decode(cleanVault)
            val ownerBytes = Base58.decode(SPL_TOKEN_PROGRAM_ID)
            val combined = ByteArray(baseBytes.size + seedBytes.size + ownerBytes.size)
            System.arraycopy(baseBytes, 0, combined, 0, baseBytes.size)
            System.arraycopy(seedBytes, 0, combined, baseBytes.size, seedBytes.size)
            System.arraycopy(ownerBytes, 0, combined, baseBytes.size + seedBytes.size, ownerBytes.size)
            val derived = sha.digest(combined)
            return Base58.encodeToString(derived)
        }

        fun parseDevnetMirrorMemo(memoText: String?, expectedDevnetMint: String): String? {
            if (memoText.isNullOrBlank()) return null
            DEVNET_MIRROR_MEMO_REGEX.findAll(memoText).forEach { m ->
                if (m.groupValues[1] == expectedDevnetMint && m.groupValues[2].length in 32..44) {
                    return m.groupValues[2]
                }
            }
            return null
        }

        val PROTECTED_NEVER_BURN_MINTS = setOf(
            NATIVE_SOL_MINT,
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
            DEVNET_USDC_MINT, // Devnet USDC
            "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
            "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
            "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
            "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", // EURC
            "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
            "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v", // JupSOL
            "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So", // mSOL
            "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1", // bSOL
            "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh", // WBTC
            "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij", // cbBTC
            "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs", // WETH
        )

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
            referencePubkeyBase58: String? = null,
        ): ByteArray {
            val cleanRef = referencePubkeyBase58?.trim()?.takeIf { isValid32BytePubkey(it) }
            if (cleanRef != null) {
                require(lamports > 0L) { "Transfer amount must be positive" }
                val transferData = ByteArray(12)
                transferData[0] = 2
                for (i in 0 until 8) {
                    transferData[4 + i] = ((lamports ushr (i * 8)) and 0xFFL).toByte()
                }
                val ixs = ArrayList<TxIx>(2)
                ixs += TxIx(
                    programId = SYSTEM_PROGRAM_ID,
                    accounts = listOf(
                        TxAcct(feePayerBase58.trim(), isSigner = true, isWritable = true),
                        TxAcct(recipientBase58.trim(), isSigner = false, isWritable = true),
                        TxAcct(cleanRef, isSigner = false, isWritable = false),
                    ),
                    data = transferData,
                )
                if (!memoText.isNullOrBlank()) {
                    ixs += TxIx(
                        programId = MEMO_PROGRAM_ID,
                        accounts = listOf(TxAcct(feePayerBase58.trim(), isSigner = true, isWritable = false)),
                        data = memoText.encodeToByteArray(),
                    )
                }
                return compileLegacyUnsignedTransaction(feePayerBase58.trim(), recentBlockhashBase58.trim(), ixs)
            }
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
            if (memoText != null) {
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
        private const val MIN_CONTEXT_SLOT_CUSHION = 16L

        /**
         * Extracts the primary 64-byte Ed25519 signature (the canonical Solana transaction ID)
         * from a signed legacy or v0 wire transaction. Returns null if malformed or unsigned (all-zero).
         */
        fun extractFirstSignatureBytes(signedTxBytes: ByteArray): ByteArray? {
            if (signedTxBytes.size < 65) return null
            var offset = 0
            var sigCount = 0
            var shift = 0
            while (offset < signedTxBytes.size && shift <= 14) {
                val b = signedTxBytes[offset++].toInt() and 0xFF
                sigCount = sigCount or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            if (sigCount <= 0 || sigCount > 32 || offset + 64 > signedTxBytes.size) return null
            val sig = signedTxBytes.copyOfRange(offset, offset + 64)
            if (sig.all { it == 0.toByte() }) return null
            return sig
        }

        fun extractFirstSignatureBase58(signedTxBytes: ByteArray): String? =
            extractFirstSignatureBytes(signedTxBytes)?.let { Base58.encodeToString(it) }

        /**
         * Computes a non-null MWA `min_context_slot` integer safe against cross-RPC lag
         * and Phantom Android's MWA `sign_and_send_transactions` required-number schema bug (#1146).
         */
        fun computeSafeMinContextSlot(currentSlot: Long?, cachedSlot: Int? = null): Int {
            if (currentSlot != null && currentSlot > 0L) {
                return (currentSlot - MIN_CONTEXT_SLOT_CUSHION)
                    .coerceIn(0L, Int.MAX_VALUE.toLong())
                    .toInt()
            }
            return cachedSlot?.coerceAtLeast(0) ?: 0
        }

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
            val md = MessageDigest.getInstance("SHA-256")
            val bumpByte = ByteArray(1)
            for (bump in 255 downTo 0) {
                md.reset()
                seeds.forEach { md.update(it) }
                bumpByte[0] = bump.toByte()
                md.update(bumpByte)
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
            val cleanOwner = ownerBase58.trim()
            val cleanMint = mintBase58.trim()
            val cleanProg = tokenProgramBase58.trim()
            val cacheKey = "$cleanOwner|$cleanMint|$cleanProg"
            derivedAtaCache[cacheKey]?.let { return it }
            val owner = Base58.decode(cleanOwner)
            val mint = Base58.decode(cleanMint)
            val tokenProgram = Base58.decode(cleanProg)
            require(owner.size == 32 && mint.size == 32 && tokenProgram.size == 32) { "Invalid ATA seed length" }
            val ataProgram = Base58.decode(ASSOCIATED_TOKEN_PROGRAM_ID)
            val (pda, _) = findProgramAddress(listOf(owner, tokenProgram, mint), ataProgram)
            val encoded = Base58.encodeToString(pda)
            if (derivedAtaCache.size < 512) {
                derivedAtaCache[cacheKey] = encoded
            }
            return encoded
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
            referencePubkeyBase58: String? = null,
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
            val cleanRef = referencePubkeyBase58?.trim()?.takeIf { isValid32BytePubkey(it) }
            val transferAccounts = buildList {
                add(TxAcct(sourceTokenAccountBase58, isSigner = false, isWritable = true))
                add(TxAcct(mintBase58, isSigner = false, isWritable = false))
                add(TxAcct(recipientAta, isSigner = false, isWritable = true))
                add(TxAcct(senderBase58, isSigner = true, isWritable = false))
                if (cleanRef != null) {
                    add(TxAcct(cleanRef, isSigner = false, isWritable = false))
                }
            }
            ixs += TxIx(
                programId = tokenProgramBase58,
                accounts = transferAccounts,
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
            unpricedSkipDustMints: Set<String> = emptySet(),
        ): WalletCleanupReport {
            val cleanWallet = walletAddress.trim()
            val emptyMapByAcct = LinkedHashMap<String, EmptyTokenAccountItem>()
            val dustMapByAcct = LinkedHashMap<String, DustTokenAccountItem>()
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
                } else if (isInitialized &&
                    !isFrozen &&
                    acct.lamports > 0L &&
                    canOwnerClose &&
                    hasSafeExtensions &&
                    mint !in PROTECTED_NEVER_BURN_MINTS &&
                    mint !in unpricedSkipDustMints
                ) {
                    val rawBig = acct.rawAmount.trim().toBigIntegerOrNull()
                    val safeDecimals = acct.decimals.coerceIn(0, 18)
                    val isLikelyNft = safeDecimals == 0 && rawBig == BigInteger.ONE
                    if (!isLikelyNft && rawBig != null && rawBig > BigInteger.ZERO && rawBig <= U64_MAX_BIG) {
                        val heldUi = runCatching {
                            BigDecimal(rawBig).movePointLeft(safeDecimals).toDouble()
                        }.getOrDefault(acct.uiAmount).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                        val safePrice = meta.priceUsd.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                        val valUsd = heldUi * safePrice
                        if (heldUi > 0.0 && valUsd < 1.00) {
                            dustMapByAcct[acctAddr] = DustTokenAccountItem(
                                tokenAccountAddress = acctAddr,
                                mint = mint,
                                programId = prog,
                                lamports = acct.lamports,
                                rawAmount = rawBig.toString(),
                                decimals = safeDecimals,
                                uiBalance = heldUi,
                                valueUsd = valUsd,
                                symbol = meta.symbol,
                                name = meta.name,
                                imageUrl = meta.imageUrl,
                            )
                        }
                    }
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
            val dustList = dustMapByAcct.values.sortedWith(
                compareBy<DustTokenAccountItem> { it.valueUsd }.thenByDescending { it.lamports }.thenBy { it.symbol },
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
                dustAccounts = dustList,
                activeApprovals = approvalList,
                totalReclaimableLamports = emptyList.sumOf { it.lamports },
                totalDustReclaimableLamports = dustList.sumOf { it.lamports },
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
         * Builds an unsigned legacy Solana transaction atomically executing:
         * - `TokenInstruction::BurnChecked` (opcode `15`) + `TokenInstruction::CloseAccount` (opcode `9`) for selected [dustAccounts]
         * - `TokenInstruction::CloseAccount` (opcode `9`) for selected [emptyAccounts]
         * Automatically enforces Solana account-key ordering and 1232-byte wire MTU.
         */
        fun buildBurnAndCloseAccountsTransaction(
            feePayerBase58: String,
            emptyAccounts: List<EmptyTokenAccountItem>,
            dustAccounts: List<DustTokenAccountItem>,
            recentBlockhashBase58: String,
        ): ByteArray {
            val cleanFeePayer = feePayerBase58.trim()
            val validProgs = setOf(SPL_TOKEN_PROGRAM_ID, TOKEN_2022_PROGRAM_ID)
            val cleanDust = dustAccounts
                .filter {
                    val addr = it.tokenAccountAddress.trim()
                    addr != cleanFeePayer &&
                        it.programId.trim() in validProgs &&
                        it.mint.trim() !in PROTECTED_NEVER_BURN_MINTS
                }
                .distinctBy { it.tokenAccountAddress.trim() }
                .take(MAX_DUST_BURN_BATCH)
            val dustAddrSet = cleanDust.map { it.tokenAccountAddress.trim() }.toHashSet()
            val remainingSlots = (MAX_CLEANUP_BATCH - cleanDust.size * 2).coerceAtLeast(0)
            val cleanEmpty = emptyAccounts
                .filter {
                    val addr = it.tokenAccountAddress.trim()
                    addr != cleanFeePayer &&
                        addr !in dustAddrSet &&
                        it.programId.trim() in validProgs
                }
                .distinctBy { it.tokenAccountAddress.trim() }
                .take(if (cleanDust.isEmpty()) MAX_CLEANUP_BATCH else remainingSlots)

            require(cleanEmpty.isNotEmpty() || cleanDust.isNotEmpty()) {
                "Select at least one empty or dust token account to reclaim"
            }

            if (cleanDust.isEmpty()) {
                return buildCloseEmptyAccountsTransaction(cleanFeePayer, cleanEmpty, recentBlockhashBase58)
            }

            val ixs = ArrayList<TxIx>(cleanDust.size * 2 + cleanEmpty.size)
            for (dust in cleanDust) {
                val rawBig = dust.rawAmount.trim().toBigIntegerOrNull()
                require(rawBig != null && rawBig > BigInteger.ZERO && rawBig <= U64_MAX_BIG) {
                    "Invalid dust raw token amount for ${dust.symbol}"
                }
                require(dust.decimals in 0..18) { "Invalid decimals for ${dust.symbol}" }
                val burnData = ByteArray(10)
                burnData[0] = TOKEN_IX_BURN_CHECKED.toByte()
                val amountLe = rawBig.toByteArray().reversedArray()
                for (i in 0 until 8) {
                    burnData[1 + i] = if (i < amountLe.size) amountLe[i] else 0
                }
                burnData[9] = dust.decimals.toByte()
                val prog = dust.programId.trim()
                val acctAddr = dust.tokenAccountAddress.trim()
                val mintAddr = dust.mint.trim()
                ixs += TxIx(
                    programId = prog,
                    accounts = listOf(
                        TxAcct(acctAddr, isSigner = false, isWritable = true),
                        TxAcct(mintAddr, isSigner = false, isWritable = true),
                        TxAcct(cleanFeePayer, isSigner = true, isWritable = false),
                    ),
                    data = burnData,
                )
                ixs += TxIx(
                    programId = prog,
                    accounts = listOf(
                        TxAcct(acctAddr, isSigner = false, isWritable = true),
                        TxAcct(cleanFeePayer, isSigner = false, isWritable = true),
                        TxAcct(cleanFeePayer, isSigner = true, isWritable = false),
                    ),
                    data = byteArrayOf(TOKEN_IX_CLOSE_ACCOUNT.toByte()),
                )
            }
            for (empty in cleanEmpty) {
                ixs += TxIx(
                    programId = empty.programId.trim(),
                    accounts = listOf(
                        TxAcct(empty.tokenAccountAddress.trim(), isSigner = false, isWritable = true),
                        TxAcct(cleanFeePayer, isSigner = false, isWritable = true),
                        TxAcct(cleanFeePayer, isSigner = true, isWritable = false),
                    ),
                    data = byteArrayOf(TOKEN_IX_CLOSE_ACCOUNT.toByte()),
                )
            }
            return compileLegacyUnsignedTransaction(cleanFeePayer, recentBlockhashBase58, ixs)
        }

        /**
         * Generates a cryptographically valid 32-byte Ed25519 curve public key for Solana Pay `reference=` tracking.
         */
        fun generateSolanaPayReferencePubkey(): String {
            val rng = java.security.SecureRandom()
            val buf = ByteArray(32)
            repeat(128) {
                rng.nextBytes(buf)
                if (isOnEd25519Curve(buf)) {
                    return Base58.encodeToString(buf)
                }
            }
            error("Unable to sample Ed25519 reference public key")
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

        /**
         * Translates a Solana `simulateTransaction` error + program logs into a clear user-facing message.
         */
        internal fun formatSimulationError(errRaw: String?, logs: List<String>): String {
            val combined = (errRaw.orEmpty() + " " + logs.joinToString(" ")).lowercase()
            return when {
                combined.contains("account is frozen") || combined.contains("custom\":17") || combined.contains("0x11") ->
                    "This token account is frozen by its issuer and cannot be burned or closed."
                combined.contains("non-native account can only be closed if its balance is zero") ||
                    combined.contains("custom\":11") || combined.contains("0xb") ->
                    "Token balance changed while preparing cleanup. Pull to refresh and try again."
                combined.contains("insufficient funds") || combined.contains("custom\":1") || combined.contains("0x1") ->
                    "Insufficient SOL for network fees or token balance changed."
                combined.contains("withheld") || combined.contains("transfer fee") ->
                    "This Token-2022 account has withheld transfer fees and cannot be closed directly."
                combined.contains("owner does not match") || combined.contains("custom\":4") || combined.contains("0x4") ->
                    "Connected wallet does not own this token account."
                combined.contains("accountnotfound") ->
                    "This token account is already closed on Solana."
                combined.contains("nontransferable") || combined.contains("non-transferable") ->
                    "This soulbound Token-2022 account cannot be burned or closed."
                else -> "Solana simulation rejected this cleanup transaction (${errRaw?.take(90) ?: "program error"})."
            }
        }

        internal fun isProviderRejectError(errObj: JSONObject?): Boolean {
            if (errObj == null) return false
            return isProviderRejectError(errObj.optInt("code", 0), errObj.optString("message"))
        }

        internal fun isProviderRejectError(code: Int, message: String?): Boolean {
            if (code == 403 || code == 429 || code == -32029 || code == -32005 || code == -16401) {
                return true
            }
            val msg = message.orEmpty().lowercase()
            return msg.contains("too many requests") ||
                msg.contains("rate limit") ||
                msg.contains("request blocked") ||
                msg.contains("indexed requests require") ||
                msg.contains("personal token") ||
                msg.contains("provider is blocked") ||
                msg.contains("ip or provider is blocked") ||
                msg.contains("paid plans only") ||
                msg.contains("upgrade to paid") ||
                msg.contains("must authenticate") ||
                msg.contains("access forbidden") ||
                msg.contains("forbidden") ||
                msg.contains("not allowed") ||
                msg.contains("unauthorized")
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
            resolveDevnetMirrorMints(
                devnetMints = rawRows.map { it.third.optString("mint") },
                rpcUrl = rpcUrl,
                candidateMainnetMints = listOf(targetMint),
            )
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
     * Resolves exact on-chain SPL / Token-2022 decimals for any Solana mint address.
     * Cached in-memory per process so repeated swap pair switches incur zero extra RPC calls.
     */
    suspend fun fetchMintDecimals(mintAddress: String, rpcUrl: String = MAINNET_RPC): Int? =
        withContext(Dispatchers.IO) {
            val clean = mintAddress.trim()
            if (clean.isBlank()) return@withContext null
            if (clean == NATIVE_SOL_MINT) return@withContext 9
            mintDecimalsCache[clean]?.let { return@withContext it }
            runCatching {
                val cfg = JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed")
                val res = rpcPost(rpcUrl, "getAccountInfo", JSONArray().put(clean).put(cfg))
                val info = res.optJSONObject("result")
                    ?.optJSONObject("value")
                    ?.optJSONObject("data")
                    ?.optJSONObject("parsed")
                    ?.optJSONObject("info")
                if (info != null && info.has("decimals") && !info.isNull("decimals")) {
                    val dec = info.optInt("decimals", -1)
                    if (dec in 0..18) {
                        mintDecimalsCache[clean] = dec
                        return@runCatching dec
                    }
                }
                null
            }.getOrNull()
        }

    /**
     * Checks whether a Solana Pay `reference` public key has an on-chain confirmed non-error transaction.
     * Returns the confirmed signature Base58 immediately upon settlement, or null while unpaid.
     */
    suspend fun findConfirmedSignatureForReference(
        referencePubkey: String,
        rpcUrl: String = MAINNET_RPC,
    ): String? = withContext(Dispatchers.IO) {
        val clean = referencePubkey.trim()
        if (clean.length !in 32..44) return@withContext null
        runCatching {
            val cfg = JSONObject().put("limit", 3).put("commitment", "confirmed")
            val res = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(clean).put(cfg))
            val arr = res.optJSONArray("result") ?: return@runCatching null
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.isNull("err")) {
                    val sig = item.optString("signature", "").trim()
                    if (sig.length >= 40) return@runCatching sig
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Layer-2 Split Bill Auto-Detection: fetches recent confirmed incoming SOL or USDC transfers
     * to [hostWalletAddress] (polling the host's USDC ATA directly for SPL transfers because standard
     * SPL TransferChecked instructions do not list the recipient wallet pubkey in accountKeys).
     *
     * Catches payments from Phantom, Solflare, Backpack, exchanges, or manual sends even when the
     * sender wallet did not attach the Solana Pay `reference` account key.
     */
    suspend fun fetchRecentIncomingTransfersForSplit(
        hostWalletAddress: String,
        tokenSymbol: String,
        cluster: String,
        sinceMs: Long,
        excludeSignatures: Set<String> = emptySet(),
    ): List<IncomingSplitTransfer> = withContext(Dispatchers.IO) {
        val cleanHost = hostWalletAddress.trim()
        if (cleanHost.length !in 32..44) return@withContext emptyList()
        val isDevnet = cluster.equals("devnet", ignoreCase = true)
        val rpcUrl = if (isDevnet) DEVNET_RPC else MAINNET_RPC
        val isUsdc = tokenSymbol.equals("USDC", ignoreCase = true)
        val expectedUsdcMint = if (isDevnet) DEVNET_USDC_MINT else MAINNET_USDC_MINT

        val watchAddresses = if (isUsdc) {
            val ata = runCatching {
                findAssociatedTokenAddress(cleanHost, expectedUsdcMint, SPL_TOKEN_PROGRAM_ID)
            }.getOrNull()
            listOfNotNull(ata, cleanHost).distinct()
        } else {
            listOf(cleanHost)
        }

        val cutoffMs = (sinceMs - 60_000L).coerceAtLeast(0L)
        val candidateSigs = LinkedHashSet<String>()
        for (watchAddr in watchAddresses) {
            val sigArr = runCatching {
                val cfg = JSONObject().put("limit", 15).put("commitment", "confirmed")
                rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(watchAddr).put(cfg))
                    .optJSONArray("result")
            }.getOrNull() ?: continue
            for (i in 0 until sigArr.length()) {
                val item = sigArr.optJSONObject(i) ?: continue
                if (!item.isNull("err")) continue
                val blockTimeSec = item.optLong("blockTime", 0L)
                val blockTimeMs = if (blockTimeSec > 0L) blockTimeSec * 1000L else 0L
                if (blockTimeMs > 0L && blockTimeMs < cutoffMs) continue
                val sig = item.optString("signature", "").trim()
                if (sig.length >= 40 && sig !in excludeSignatures) {
                    candidateSigs += sig
                }
                if (candidateSigs.size >= 10) break
            }
            if (candidateSigs.size >= 10) break
        }
        if (candidateSigs.isEmpty()) return@withContext emptyList()

        val sigList = candidateSigs.toList()
        val batchPayload = JSONArray()
        sigList.forEachIndexed { idx, sig ->
            val opts = JSONObject()
                .put("encoding", "jsonParsed")
                .put("commitment", "confirmed")
                .put("maxSupportedTransactionVersion", 0)
            batchPayload.put(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", idx + 1)
                    .put("method", "getTransaction")
                    .put("params", JSONArray().put(sig).put(opts)),
            )
        }

        val batchResp = runCatching {
            rpcBatchPost(rpcUrl, batchPayload, preferArchival = false)
        }.getOrNull() ?: return@withContext emptyList()

        val results = mutableListOf<IncomingSplitTransfer>()
        for (i in 0 until batchResp.length()) {
            val row = batchResp.optJSONObject(i) ?: continue
            val reqId = row.optInt("id", -1)
            if (reqId !in 1..sigList.size) continue
            val sig = sigList[reqId - 1]
            val txObj = row.optJSONObject("result") ?: continue
            val meta = txObj.optJSONObject("meta") ?: continue
            if (!meta.isNull("err")) continue

            val blockTimeSec = txObj.optLong("blockTime", 0L)
            val blockTimeMs = if (blockTimeSec > 0L) blockTimeSec * 1000L else 0L
            if (blockTimeMs > 0L && blockTimeMs < cutoffMs) continue

            val accountKeysArr = txObj.optJSONObject("transaction")
                ?.optJSONObject("message")
                ?.optJSONArray("accountKeys")
                ?: continue
            val keys = LinkedHashSet<String>()
            var hostIndex = -1
            for (k in 0 until accountKeysArr.length()) {
                val elem = accountKeysArr.opt(k)
                val pubkey = when (elem) {
                    is JSONObject -> elem.optString("pubkey", "").trim()
                    is String -> elem.trim()
                    else -> ""
                }
                if (pubkey.isNotEmpty()) {
                    keys += pubkey
                    if (pubkey == cleanHost && hostIndex == -1) hostIndex = k
                }
            }

            val receivedAmount = if (isUsdc) {
                fun sumUsdcForHost(arr: JSONArray?): Double {
                    if (arr == null) return 0.0
                    var sum = 0.0
                    for (j in 0 until arr.length()) {
                        val b = arr.optJSONObject(j) ?: continue
                        if (b.optString("mint") != expectedUsdcMint) continue
                        if (b.optString("owner") != cleanHost) continue
                        val ui = b.optJSONObject("uiTokenAmount") ?: continue
                        val amt = ui.optString("uiAmountString", "").toDoubleOrNull()
                            ?: ui.optDouble("uiAmount", 0.0)
                        if (amt.isFinite() && amt > 0.0) sum += amt
                    }
                    return sum
                }
                val pre = sumUsdcForHost(meta.optJSONArray("preTokenBalances"))
                val post = sumUsdcForHost(meta.optJSONArray("postTokenBalances"))
                post - pre
            } else {
                if (hostIndex < 0) {
                    0.0
                } else {
                    val preArr = meta.optJSONArray("preBalances")
                    val postArr = meta.optJSONArray("postBalances")
                    val preLamports = preArr?.optLong(hostIndex, -1L) ?: -1L
                    val postLamports = postArr?.optLong(hostIndex, -1L) ?: -1L
                    if (preLamports >= 0L && postLamports > preLamports) {
                        (postLamports - preLamports).toDouble() / 1_000_000_000.0
                    } else {
                        0.0
                    }
                }
            }

            val minDelta = if (isUsdc) 0.0001 else 0.00001
            if (receivedAmount >= minDelta) {
                results += IncomingSplitTransfer(
                    signature = sig,
                    receivedAmount = receivedAmount,
                    blockTimeMs = blockTimeMs,
                    accountKeys = keys,
                )
            }
        }

        // Oldest first so multiple equal-share transfers settle participants cleanly in arrival order
        results.sortedBy { if (it.blockTimeMs > 0L) it.blockTimeMs else Long.MAX_VALUE }
    }

    data class DetectedIncomingPayment(
        val signature: String,
        val assetSymbol: String,
        val amount: Double,
        val senderAddress: String?,
        val memo: String?,
        val blockTimeMs: Long,
    )

    /**
     * Lightweight single-RPC-batch head signature check across BOTH [walletOwner] and its canonical
     * USDC ATA (0 CoinGecko calls). Used by foreground wallet activity watcher to detect incoming
     * SOL or USDC transfers without polling heavy history endpoints when nothing changed.
     */
    suspend fun fetchLatestWalletHeadSignature(
        walletOwner: String,
        cluster: String,
    ): String? = withContext(Dispatchers.IO) {
        val cleanOwner = walletOwner.trim()
        if (cleanOwner.length !in 32..44) return@withContext null
        val isDevnet = cluster.equals("devnet", ignoreCase = true)
        val rpcUrl = if (isDevnet) DEVNET_RPC else MAINNET_RPC
        val usdcMint = if (isDevnet) DEVNET_USDC_MINT else MAINNET_USDC_MINT
        val usdcAta = runCatching {
            findAssociatedTokenAddress(cleanOwner, usdcMint, SPL_TOKEN_PROGRAM_ID)
        }.getOrNull()
        val targets = listOfNotNull(cleanOwner, usdcAta).distinct()
        val batch = JSONArray()
        val cfg = JSONObject().put("limit", 2).put("commitment", "confirmed")
        targets.forEachIndexed { idx, addr ->
            batch.put(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", idx + 1)
                    .put("method", "getSignaturesForAddress")
                    .put("params", JSONArray().put(addr).put(cfg)),
            )
        }
        val resp = runCatching { rpcBatchPost(rpcUrl, batch, preferArchival = false) }.getOrNull()
            ?: return@withContext null
        var bestSig: String? = null
        var bestSlot = -1L
        for (i in 0 until resp.length()) {
            val arr = resp.optJSONObject(i)?.optJSONArray("result") ?: continue
            for (j in 0 until arr.length()) {
                val item = arr.optJSONObject(j) ?: continue
                if (!item.isNull("err")) continue
                val sig = item.optString("signature", "").trim()
                val slot = item.optLong("slot", 0L)
                if (sig.length >= 40 && slot >= bestSlot) {
                    bestSlot = slot
                    bestSig = sig
                }
            }
        }
        bestSig
    }

    /**
     * Inspects a confirmed transaction on [cluster] and extracts the exact net incoming SOL or SPL token
     * received by [recipientOwner], along with sender address and memo.
     */
    suspend fun inspectConfirmedTransactionForRecipient(
        signature: String,
        recipientOwner: String,
        cluster: String,
        knownTokenSymbols: Map<String, String> = emptyMap(),
    ): DetectedIncomingPayment? = withContext(Dispatchers.IO) {
        val cleanSig = signature.trim()
        val cleanRecipient = recipientOwner.trim()
        if (cleanSig.length < 40 || cleanRecipient.length !in 32..44) return@withContext null
        val isDevnet = cluster.equals("devnet", ignoreCase = true)
        val rpcUrl = if (isDevnet) DEVNET_RPC else MAINNET_RPC
        val opts = JSONObject()
            .put("encoding", "jsonParsed")
            .put("commitment", "confirmed")
            .put("maxSupportedTransactionVersion", 1)
        val txObj = runCatching {
            rpcPost(rpcUrl, "getTransaction", JSONArray().put(cleanSig).put(opts))
                .optJSONObject("result")
        }.getOrNull() ?: return@withContext null
        val meta = txObj.optJSONObject("meta") ?: return@withContext null
        if (!meta.isNull("err")) return@withContext null

        val blockTimeSec = txObj.optLong("blockTime", 0L)
        val blockTimeMs = if (blockTimeSec > 0L) blockTimeSec * 1000L else System.currentTimeMillis()
        val messageObj = txObj.optJSONObject("transaction")?.optJSONObject("message") ?: return@withContext null
        val accountKeysArr = messageObj.optJSONArray("accountKeys") ?: return@withContext null

        var recipientIndex = -1
        var feePayer: String? = null
        for (k in 0 until accountKeysArr.length()) {
            val elem = accountKeysArr.opt(k)
            val pubkey = when (elem) {
                is JSONObject -> elem.optString("pubkey", "").trim()
                is String -> elem.trim()
                else -> ""
            }
            if (k == 0 && pubkey.isNotEmpty()) feePayer = pubkey
            if (pubkey == cleanRecipient && recipientIndex == -1) recipientIndex = k
        }

        // 1. Check incoming SPL token balance increase for recipientOwner
        val preTok = meta.optJSONArray("preTokenBalances")
        val postTok = meta.optJSONArray("postTokenBalances")
        val preByMint = HashMap<String, Double>()
        if (preTok != null) {
            for (i in 0 until preTok.length()) {
                val b = preTok.optJSONObject(i) ?: continue
                if (b.optString("owner") != cleanRecipient) continue
                val mint = b.optString("mint", "").trim()
                val ui = b.optJSONObject("uiTokenAmount") ?: continue
                val amt = ui.optString("uiAmountString", "").toDoubleOrNull() ?: ui.optDouble("uiAmount", 0.0)
                if (mint.isNotEmpty() && amt.isFinite()) {
                    preByMint[mint] = (preByMint[mint] ?: 0.0) + amt
                }
            }
        }
        var bestSplMint: String? = null
        var bestSplDelta = 0.0
        if (postTok != null) {
            val postByMint = HashMap<String, Double>()
            for (i in 0 until postTok.length()) {
                val b = postTok.optJSONObject(i) ?: continue
                if (b.optString("owner") != cleanRecipient) continue
                val mint = b.optString("mint", "").trim()
                val ui = b.optJSONObject("uiTokenAmount") ?: continue
                val amt = ui.optString("uiAmountString", "").toDoubleOrNull() ?: ui.optDouble("uiAmount", 0.0)
                if (mint.isNotEmpty() && amt.isFinite()) {
                    postByMint[mint] = (postByMint[mint] ?: 0.0) + amt
                }
            }
            for ((mint, postAmt) in postByMint) {
                val delta = postAmt - (preByMint[mint] ?: 0.0)
                if (delta > bestSplDelta + 1e-9) {
                    bestSplDelta = delta
                    bestSplMint = mint
                }
            }
        }

        // 2. Check incoming native SOL balance increase for recipientOwner
        val solDelta = if (recipientIndex >= 0) {
            val preLamports = meta.optJSONArray("preBalances")?.optLong(recipientIndex, -1L) ?: -1L
            val postLamports = meta.optJSONArray("postBalances")?.optLong(recipientIndex, -1L) ?: -1L
            if (preLamports >= 0L && postLamports > preLamports) {
                (postLamports - preLamports).toDouble() / 1_000_000_000.0
            } else {
                0.0
            }
        } else {
            0.0
        }

        // Extract SPL Memo instruction if present
        var memoText: String? = null
        val instructions = messageObj.optJSONArray("instructions")
        if (instructions != null) {
            for (i in 0 until instructions.length()) {
                val ix = instructions.optJSONObject(i) ?: continue
                val prog = ix.optString("program", "").lowercase()
                val progId = ix.optString("programId", "")
                if (prog == "spl-memo" || progId == MEMO_PROGRAM_ID) {
                    val parsedStr = ix.optString("parsed", "").trim()
                    if (parsedStr.isNotEmpty() && !parsedStr.startsWith("{")) {
                        memoText = parsedStr
                        break
                    }
                }
            }
        }

        val sender = feePayer?.takeIf { it != cleanRecipient }
        when {
            bestSplMint != null && bestSplDelta > 0.0 -> {
                val sym = when {
                    bestSplMint == MAINNET_USDC_MINT || bestSplMint == DEVNET_USDC_MINT -> "USDC"
                    knownTokenSymbols[bestSplMint] != null -> knownTokenSymbols.getValue(bestSplMint)
                    else -> bestSplMint.take(4).uppercase()
                }
                DetectedIncomingPayment(
                    signature = cleanSig,
                    assetSymbol = sym,
                    amount = bestSplDelta,
                    senderAddress = sender,
                    memo = memoText,
                    blockTimeMs = blockTimeMs,
                )
            }
            solDelta >= 0.000005 -> {
                DetectedIncomingPayment(
                    signature = cleanSig,
                    assetSymbol = "SOL",
                    amount = solDelta,
                    senderAddress = sender,
                    memo = memoText,
                    blockTimeMs = blockTimeMs,
                )
            }
            else -> null
        }
    }

    /**
     * Resolves on-chain VIGIL Devnet Mirror SPL Mints back to their canonical Mainnet mints
     * directly from the phone's device IP across ALL 4 tiers:
     *   1. Local persisted mirror registry (`localKnownMirrors`)
     *   2. Legacy v1 mirrors (`freezeAuthority` == canonical Mainnet mint)
     *   3. Freeze-free v2 mirrors matched via deterministic `deriveDevnetMirrorMint` against
     *      canonical + live Markets/Watchlist/Recent `candidateMainnetMints`
     *   4. Universal on-chain SPL Memo (`VIGIL_M2:<devnet>:<mainnet>`) via `getSignaturesForAddress`
     */
    suspend fun resolveDevnetMirrorMints(
        devnetMints: Collection<String>,
        rpcUrl: String = DEVNET_RPC,
        localKnownMirrors: Map<String, String> = emptyMap(),
        candidateMainnetMints: Collection<String> = emptyList(),
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val unique = devnetMints
            .map { it.trim() }
            .filter { it.length in 32..44 && it != NATIVE_SOL_MINT }
            .distinct()
        if (unique.isEmpty()) return@withContext emptyMap()

        val resolved = LinkedHashMap<String, String>()
        val unresolved = mutableListOf<String>()
        for (devMint in unique) {
            val localHit = localKnownMirrors[devMint]?.trim()?.takeIf { it.length in 32..44 }
            if (localHit != null) {
                resolved[devMint] = localHit
            } else {
                unresolved += devMint
            }
        }
        if (unresolved.isEmpty()) return@withContext resolved

        val v2VaultCandidates = mutableListOf<Pair<String, String>>() // (devnetMint, vaultPubkey)
        for (chunk in unresolved.chunked(50)) {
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
                    val freezeAuth = if (info.isNull("freezeAuthority")) "" else info.optString("freezeAuthority").trim()
                    val mintAuth = if (info.isNull("mintAuthority")) "" else info.optString("mintAuthority").trim()
                    if (mintAuth.length in 32..44 && freezeAuth.length in 32..44) {
                        // Legacy v1 mirror
                        resolved[chunk[i]] = freezeAuth
                    } else if (mintAuth.length in 32..44) {
                        // Freeze-free v2 mirror candidate
                        v2VaultCandidates += chunk[i] to mintAuth
                    }
                }
            }
        }

        if (v2VaultCandidates.isEmpty()) return@withContext resolved

        // Tier 3: Instant local deterministic SHA-256 reverse index against canonical + live app mints
        val allCandidates = LinkedHashSet<String>()
        CANONICAL_DEVNET_MIRROR_MINTS.forEach { allCandidates += it }
        candidateMainnetMints.forEach { m ->
            val clean = m.trim()
            if (clean.length in 32..44 && clean != NATIVE_SOL_MINT) allCandidates += clean
        }

        val byVault = v2VaultCandidates.groupBy({ it.second }, { it.first })
        val stillNeedMemo = mutableListOf<String>()
        for ((vaultPubkey, devMintList) in byVault) {
            val wanted = devMintList.toMutableSet()
            for (candMain in allCandidates) {
                if (wanted.isEmpty()) break
                val derived = runCatching { deriveDevnetMirrorMint(candMain, vaultPubkey) }.getOrNull() ?: continue
                if (derived in wanted) {
                    resolved[derived] = candMain
                    wanted.remove(derived)
                }
            }
            stillNeedMemo.addAll(wanted)
        }

        // Tier 4: Universal on-chain SPL Memo lookup (`VIGIL_M2:<devnet>:<mainnet>`) for any other v2 mirror
        for (devMint in stillNeedMemo.take(8)) {
            runCatching {
                val cfg = JSONObject().put("limit", 5).put("commitment", "confirmed")
                val res = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(devMint).put(cfg))
                val arr = res.optJSONArray("result") ?: return@runCatching
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val memo = if (item.isNull("memo")) null else item.optString("memo", "")
                    val main = parseDevnetMirrorMemo(memo, devMint)
                    if (main != null) {
                        resolved[devMint] = main
                        break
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

    data class LiveTokenAccountState(
        val address: String,
        val rawAmount: String,
        val decimals: Int,
        val isFrozen: Boolean,
        val hasNonZeroWithheldFee: Boolean,
    )

    /**
     * Fetches live on-chain parsed state for specific SPL/Token-2022 accounts via `getMultipleAccounts`
     * right before signing Burn & Close so cached dust balances never cause `InsufficientFunds` or `NonNativeHasBalance`.
     */
    suspend fun fetchFreshTokenAccountStates(
        addresses: List<String>,
        rpcUrl: String = MAINNET_RPC,
    ): Map<String, LiveTokenAccountState?> = withContext(Dispatchers.IO) {
        val cleanAddrs = addresses.map { it.trim() }.filter { it.length in 32..44 }.distinct()
        if (cleanAddrs.isEmpty()) return@withContext emptyMap()
        val cfg = JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed")
        val params = JSONArray().put(JSONArray(cleanAddrs)).put(cfg)
        val res = rpcPost(rpcUrl, "getMultipleAccounts", params)
        val values = res.optJSONObject("result")?.optJSONArray("value") ?: return@withContext emptyMap()
        val out = LinkedHashMap<String, LiveTokenAccountState?>(cleanAddrs.size)
        for (i in cleanAddrs.indices) {
            val addr = cleanAddrs[i]
            val acctObj = if (i < values.length() && !values.isNull(i)) values.optJSONObject(i) else null
            if (acctObj == null) {
                out[addr] = null
                continue
            }
            val info = acctObj.optJSONObject("data")?.optJSONObject("parsed")?.optJSONObject("info")
            val tokenAmt = info?.optJSONObject("tokenAmount")
            if (info == null || tokenAmt == null) {
                out[addr] = null
                continue
            }
            val raw = tokenAmt.optString("amount", "0").trim()
            val dec = tokenAmt.optInt("decimals", 0).coerceIn(0, 18)
            val frozen = info.optString("state", "initialized").equals("frozen", ignoreCase = true)
            var withheldFee = false
            val exts = info.optJSONArray("extensions")
            if (exts != null) {
                for (j in 0 until exts.length()) {
                    val ext = exts.optJSONObject(j) ?: continue
                    if (ext.optString("extension") == "transferFeeAmount") {
                        val w = ext.optJSONObject("state")?.optString("withheldAmount", "0")?.trim() ?: "0"
                        if (w != "0" && (w.toBigIntegerOrNull() ?: BigInteger.ZERO) > BigInteger.ZERO) {
                            withheldFee = true
                        }
                    }
                }
            }
            out[addr] = LiveTokenAccountState(
                address = addr,
                rawAmount = raw,
                decimals = dec,
                isFrozen = frozen,
                hasNonZeroWithheldFee = withheldFee,
            )
        }
        out
    }

    /**
     * Runs a pre-flight `simulateTransaction` (`sigVerify = false`) against live Solana RPC.
     * Returns `null` when simulation passes (or if simulation itself cannot be reached),
     * or a user-friendly error message when Solana's BPF runtime deterministically rejects the transaction.
     */
    suspend fun simulateUnsignedTransaction(
        unsignedTxBytes: ByteArray,
        rpcUrl: String = MAINNET_RPC,
    ): String? = withContext(Dispatchers.IO) {
        val encoded = Base64.getEncoder().encodeToString(unsignedTxBytes)
        val cfg = JSONObject()
            .put("encoding", "base64")
            .put("sigVerify", false)
            .put("replaceRecentBlockhash", true)
            .put("commitment", "confirmed")
        val params = JSONArray().put(encoded).put(cfg)
        val res = runCatching { rpcPost(rpcUrl, "simulateTransaction", params) }.getOrNull() ?: return@withContext null
        val value = res.optJSONObject("result")?.optJSONObject("value") ?: return@withContext null
        if (value.isNull("err") || !value.has("err")) return@withContext null
        val errRaw = value.opt("err")?.toString()
        val logsArr = value.optJSONArray("logs")
        val logs = buildList {
            if (logsArr != null) {
                for (i in 0 until logsArr.length()) {
                    add(logsArr.optString(i))
                }
            }
        }
        android.util.Log.w("VIGIL_MWA", "Pre-flight simulateTransaction failed err=$errRaw logs=${logs.takeLast(4)}")
        formatSimulationError(errRaw, logs)
    }

    suspend fun getLatestBlockhash(rpcUrl: String = DEVNET_RPC): String =
        withContext(Dispatchers.IO) {
            val params = JSONArray().put(JSONObject().put("commitment", "confirmed"))
            val res = rpcPost(rpcUrl, "getLatestBlockhash", params)
            res.getJSONObject("result")
                .getJSONObject("value")
                .getString("blockhash")
        }

    suspend fun getSlot(rpcUrl: String = MAINNET_RPC): Long =
        withContext(Dispatchers.IO) {
            val params = JSONArray().put(JSONObject().put("commitment", "confirmed"))
            val res = rpcPost(rpcUrl, "getSlot", params)
            res.getLong("result")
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
     * Checks whether the connected wallet owns a genuine Seeker Genesis Token (SGT) on Mainnet.
     * - Scans ALL non-zero Token-2022 NFT accounts (`decimals == 0`, `amount >= 1`) in batches of 100
     *   (never truncating at 20 accounts on active wallets).
     * - Verifies mintAuthority (`GT2zuH...`), tokenGroupMember group (`GT22s8...`), AND metadataPointer
     *   (`GT22s8...`) so fake Token-2022 mints cannot spoof SGT ownership.
     * - Returns `null` on transient RPC failure so callers never wipe an already-verified SGT status
     *   during a public RPC outage/429.
     */
    suspend fun checkOnChainSgt(address: String, rpcUrl: String = MAINNET_RPC): Pair<Boolean, String?>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val filter = JSONObject().put("programId", TOKEN_2022_PROGRAM_ID)
                val cfg = JSONObject().put("encoding", "jsonParsed")
                val params = JSONArray().put(address).put(filter).put(cfg)
                val res = rpcPost(rpcUrl, "getTokenAccountsByOwner", params)
                val accounts = res.optJSONObject("result")?.optJSONArray("value")
                    ?: return@runCatching null

                // Filter ALL Token-2022 accounts to held NFT candidates (decimals == 0, amount >= 1;
                // intentionally allows frozen accounts because legitimately held SGTs can be frozen).
                val mints = LinkedHashSet<String>()
                for (i in 0 until accounts.length()) {
                    val info = accounts.getJSONObject(i)
                        .optJSONObject("account")
                        ?.optJSONObject("data")
                        ?.optJSONObject("parsed")
                        ?.optJSONObject("info") ?: continue
                    val tokenAmt = info.optJSONObject("tokenAmount") ?: continue
                    val decimals = tokenAmt.optInt("decimals", -1)
                    val amount = tokenAmt.optString("amount").toLongOrNull() ?: 0L
                    val mint = info.optString("mint").orEmpty()
                    if (decimals == 0 && amount >= 1L && mint.length in 32..44) {
                        mints += mint
                    }
                }
                if (mints.isEmpty()) return@runCatching false to null

                for (batch in mints.toList().chunked(100)) {
                    val multiParams = JSONArray()
                        .put(JSONArray(batch))
                        .put(JSONObject().put("encoding", "jsonParsed"))
                    val mintRes = rpcPost(rpcUrl, "getMultipleAccounts", multiParams)
                    val values = mintRes.optJSONObject("result")?.optJSONArray("value")
                        ?: return@runCatching null
                    for (i in 0 until minOf(values.length(), batch.size)) {
                        if (values.isNull(i)) continue
                        val mintInfo = values.getJSONObject(i)
                            .optJSONObject("data")
                            ?.optJSONObject("parsed")
                            ?.optJSONObject("info") ?: continue
                        val mintAuthority = mintInfo.optString("mintAuthority").ifBlank { null }
                        val extensions = mintInfo.optJSONArray("extensions") ?: continue
                        var groupAddr: String? = null
                        var metadataAddr: String? = null
                        for (j in 0 until extensions.length()) {
                            val ext = extensions.getJSONObject(j)
                            val extName = ext.optString("extension")
                            val extState = ext.optJSONObject("state") ?: continue
                            when (extName) {
                                "tokenGroupMember" -> groupAddr = extState.optString("group").ifBlank { null }
                                "metadataPointer" -> metadataAddr = extState.optString("metadataAddress").ifBlank { null }
                            }
                        }
                        if (isOfficialSgtMint(mintAuthority, groupAddr, metadataAddr)) {
                            return@runCatching true to batch[i]
                        }
                    }
                }
                false to null
            }.getOrNull()
        }

    /**
     * Send Firewall on-chain probe: inspects a candidate recipient address via `getAccountInfo`
     * (jsonParsed) and, when unfunded (null account), checks `getSignaturesForAddress` (limit 1)
     * to distinguish brand-new 0-tx wallets from active personal wallets, executable Programs,
     * SPL / Token-2022 Mints, PDAs, and Token Accounts (ATAs, recovering the real owner wallet).
     */
    suspend fun inspectRecipientAccount(
        address: String,
        rpcUrl: String = MAINNET_RPC,
    ): OnChainRecipientAccountProbe = withContext(Dispatchers.IO) {
        val clean = address.trim()
        try {
            val infoParams = JSONArray()
                .put(clean)
                .put(JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed"))
            val res = rpcPost(rpcUrl, "getAccountInfo", infoParams)
            val resultObj = res.optJSONObject("result")
            val valObj = if (resultObj != null && !resultObj.isNull("value")) {
                resultObj.optJSONObject("value")
            } else {
                null
            }
            if (valObj != null) {
                val lamports = valObj.optLong("lamports", 0L)
                val ownerProgram = valObj.optString("owner").trim().takeIf { it.isNotBlank() }
                val executable = valObj.optBoolean("executable", false)
                val dataObj = valObj.optJSONObject("data")
                val parsedObj = dataObj?.optJSONObject("parsed")
                val parsedType = parsedObj?.optString("type")?.trim()?.takeIf { it.isNotBlank() }
                val tokenAccountOwner = if (parsedType.equals("account", ignoreCase = true)) {
                    parsedObj?.optJSONObject("info")?.optString("owner")?.trim()?.takeIf { it.length in 32..44 }
                } else {
                    null
                }
                return@withContext OnChainRecipientAccountProbe(
                    address = clean,
                    exists = true,
                    lamports = lamports,
                    ownerProgram = ownerProgram,
                    executable = executable,
                    parsedType = parsedType,
                    tokenAccountOwner = tokenAccountOwner,
                    hasPastTransactions = true,
                    probeSucceeded = true,
                )
            }

            // Account is unfunded (0 lamports). Check if it has ever transacted before.
            val hasPastTx = runCatching {
                val sigCfg = JSONObject().put("limit", 1).put("commitment", "confirmed")
                val sigRes = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(clean).put(sigCfg))
                (sigRes.optJSONArray("result")?.length() ?: 0) > 0
            }.getOrDefault(false)

            OnChainRecipientAccountProbe(
                address = clean,
                exists = false,
                lamports = 0L,
                ownerProgram = null,
                executable = false,
                parsedType = null,
                tokenAccountOwner = null,
                hasPastTransactions = hasPastTx,
                probeSucceeded = true,
            )
        } catch (_: Exception) {
            OnChainRecipientAccountProbe(
                address = clean,
                exists = false,
                lamports = 0L,
                ownerProgram = null,
                executable = false,
                parsedType = null,
                tokenAccountOwner = null,
                hasPastTransactions = false,
                probeSucceeded = false,
            )
        }
    }

    enum class TxConfirmation {
        CONFIRMED,
        FAILED,
        SUBMITTED_PENDING,
    }

    /**
     * Broadcasts a wallet-signed Solana wire transaction directly from the device to Solana RPC.
     * Avoids Phantom Android MWA `sign_and_send_transactions` RPC confirmation hangs and treats
     * idempotent `AlreadyProcessed` responses as success using the transaction's deterministic primary signature.
     */
    suspend fun sendRawTransaction(
        signedTxBytes: ByteArray,
        rpcUrl: String = MAINNET_RPC,
    ): ByteArray = withContext(Dispatchers.IO) {
        val expectedSig = extractFirstSignatureBytes(signedTxBytes)
        val encoded = Base64.getEncoder().encodeToString(signedTxBytes)
        val cfg = JSONObject()
            .put("encoding", "base64")
            .put("skipPreflight", false)
            .put("preflightCommitment", "confirmed")
            .put("maxRetries", 3)
        val params = JSONArray().put(encoded).put(cfg)
        val endpoints = rpcEndpointsFor(rpcUrl, preferArchival = false)
        var firstRpcError: Exception? = null
        var lastErr: Exception? = null
        // Android 15+ freezes backgrounded UID network access until ~60-400ms after returning
        // from an external MWA wallet (Phantom/Solflare/FakeWallet). Retry across quick wake waves
        // whenever every endpoint fails with a transient DNS/transport error.
        val wakeDelaysMs = longArrayOf(0L, 280L, 650L, 1_100L)
        for (wave in wakeDelaysMs.indices) {
            if (wave > 0) {
                android.util.Log.i(
                    "VIGIL_MWA",
                    "sendRawTransaction wake retry wave=$wave after ${wakeDelaysMs[wave]}ms (waiting for post-wallet network restore)",
                )
                kotlinx.coroutines.delay(wakeDelaysMs[wave])
            }
            var hadNonTransportError = false
            for (endpoint in endpoints) {
                try {
                    val res = rpcPostSingle(endpoint, "sendTransaction", params)
                    val sigStr = res.optString("result").trim()
                    if (sigStr.length in 64..100) {
                        android.util.Log.i("VIGIL_MWA", "sendRawTransaction[$endpoint] OK sig=$sigStr (wave=$wave)")
                        return@withContext Base58.decode(sigStr)
                    }
                    val errObj = res.optJSONObject("error")
                    val errMsg = errObj?.optString("message")?.trim().orEmpty()
                    android.util.Log.w("VIGIL_MWA", "sendRawTransaction[$endpoint] RPC error: $errMsg (raw=${errObj?.toString()?.take(220)})")
                    if (errMsg.contains("already been processed", ignoreCase = true) ||
                        errMsg.contains("AlreadyProcessed", ignoreCase = true)
                    ) {
                        if (expectedSig != null) return@withContext expectedSig
                    }
                    val isHardTxError = errMsg.contains("custom program error", ignoreCase = true) ||
                        errMsg.contains("insufficient", ignoreCase = true) ||
                        errMsg.contains("InstructionError", ignoreCase = true) ||
                        errMsg.contains("Transaction simulation failed", ignoreCase = true) ||
                        errMsg.contains("signature verification", ignoreCase = true) ||
                        errMsg.contains("Blockhash not found", ignoreCase = true) ||
                        errMsg.contains("failed to deserialize", ignoreCase = true) ||
                        errMsg.contains("invalid transaction", ignoreCase = true)
                    val ex = IllegalStateException(
                        errMsg.takeIf { it.isNotBlank() } ?: "Solana RPC rejected transaction",
                    )
                    hadNonTransportError = true
                    if (firstRpcError == null && errMsg.isNotBlank()) firstRpcError = ex
                    if (isHardTxError) throw ex
                    lastErr = ex
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: IllegalStateException) {
                    val msg = e.message.orEmpty()
                    android.util.Log.w("VIGIL_MWA", "sendRawTransaction[$endpoint] ISE: $msg")
                    hadNonTransportError = true
                    if (msg.contains("simulation failed", ignoreCase = true) ||
                        msg.contains("insufficient", ignoreCase = true) ||
                        msg.contains("custom program error", ignoreCase = true) ||
                        msg.contains("signature verification", ignoreCase = true) ||
                        msg.contains("Blockhash not found", ignoreCase = true) ||
                        msg.contains("failed to deserialize", ignoreCase = true) ||
                        msg.contains("invalid transaction", ignoreCase = true)
                    ) {
                        throw e
                    }
                    lastErr = e
                } catch (e: Exception) {
                    android.util.Log.w("VIGIL_MWA", "sendRawTransaction[$endpoint] EXC: ${e.javaClass.simpleName}: ${e.message}")
                    lastErr = e
                    val raw = e.message.orEmpty()
                    val isTransientNetworkWake = e is java.net.UnknownHostException ||
                        e is java.net.ConnectException ||
                        e is java.net.NoRouteToHostException ||
                        e is java.net.SocketException ||
                        raw.contains("Unable to resolve host", ignoreCase = true) ||
                        raw.contains("No address associated", ignoreCase = true) ||
                        raw.contains("Network is unreachable", ignoreCase = true) ||
                        raw.contains("Failed to connect", ignoreCase = true)
                    if (!isTransientNetworkWake) {
                        hadNonTransportError = true
                    }
                }
            }
            if (hadNonTransportError) break
        }
        val preferredErr = firstRpcError ?: lastErr
        val rawMsg = preferredErr?.message?.trim().orEmpty()
        val friendly = when {
            rawMsg.contains("Unable to resolve host", ignoreCase = true) ||
                rawMsg.contains("Failed to connect", ignoreCase = true) ||
                rawMsg.contains("timeout", ignoreCase = true) ->
                "Network unreachable. Check your internet connection and try again."
            rawMsg.isNotBlank() -> rawMsg
            else -> "Could not broadcast transaction to Solana right now"
        }
        throw IllegalStateException(friendly, preferredErr)
    }

    /** Lightweight snapshot of the wallet's latest confirmed signature right before invoking MWA. */
    suspend fun getLatestWalletSignature(
        address: String,
        rpcUrl: String = MAINNET_RPC,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val cfg = JSONObject().put("limit", 1).put("commitment", "confirmed")
            val res = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(address.trim()).put(cfg))
            res.optJSONArray("result")
                ?.optJSONObject(0)
                ?.optString("signature")
                ?.trim()
                ?.takeIf { it.length in 64..100 }
        }.getOrNull()
    }

    /**
     * Post-handoff safety net: if an external wallet session drops after the user pressed Confirm
     * (e.g., user hit Back during wallet confirmation UI), checks whether a brand-new successful
     * (`err == null`) transaction from [address] actually landed on-chain since [sinceEpochSec].
     */
    suspend fun findRecentConfirmedSignatureSince(
        address: String,
        rpcUrl: String = MAINNET_RPC,
        previousHeadSig: String?,
        sinceEpochSec: Long,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        if (cleanAddr.length !in 32..44) return@withContext null
        repeat(3) { attempt ->
            if (attempt > 0) kotlinx.coroutines.delay(1_100L)
            val found = runCatching {
                val cfg = JSONObject().put("limit", 5).put("commitment", "confirmed")
                val res = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(cleanAddr).put(cfg))
                val arr = res.optJSONArray("result") ?: return@runCatching null
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val sig = item.optString("signature").trim()
                    if (sig.length !in 64..100) continue
                    if (previousHeadSig != null && sig == previousHeadSig) break
                    if (!item.isNull("err")) continue
                    val blockTime = item.optLong("blockTime", 0L)
                    val timeMatches = if (previousHeadSig != null) {
                        blockTime == 0L || blockTime >= sinceEpochSec
                    } else {
                        blockTime > 0L && blockTime >= sinceEpochSec
                    }
                    if (timeMatches) {
                        return@runCatching Base58.decode(sig)
                    }
                }
                null
            }.getOrNull()
            if (found != null) return@withContext found
        }
        null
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
        localKnownMirrors: Map<String, String> = emptyMap(),
        candidateMainnetMints: Collection<String> = emptyList(),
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
        val ataSigArr = if (before.isNullOrBlank()) {
            val usdcMint = if (isDevnet) DEVNET_USDC_MINT else MAINNET_USDC_MINT
            val usdcAta = runCatching {
                findAssociatedTokenAddress(cleanAddr, usdcMint, SPL_TOKEN_PROGRAM_ID)
            }.getOrNull()
            if (!usdcAta.isNullOrBlank()) {
                val ataCfg = JSONObject().put("limit", minOf(8, safeLimit))
                runCatching {
                    rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(usdcAta).put(ataCfg), preferArchival = true)
                        .optJSONArray("result")
                }.getOrNull()
            } else {
                null
            }
        } else {
            null
        }
        if (sigArr.length() == 0 && (ataSigArr == null || ataSigArr.length() == 0)) {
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

        val seenSigs = HashSet<String>()
        val rows = ArrayList<SigRow>(sigArr.length() + (ataSigArr?.length() ?: 0))
        fun appendSigRows(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sig = o.optString("signature").trim()
                if (sig.isBlank() || !seenSigs.add(sig)) continue
                val rawMemo = if (o.isNull("memo")) null else o.optString("memo")
                    .replace(MEMO_PREFIX_REGEX, "")
                    .trim()
                    .takeIf { it.isNotBlank() }
                rows += SigRow(
                    signature = sig,
                    err = !o.isNull("err"),
                    blockTimeSec = o.optLong("blockTime", 0L),
                    memo = rawMemo,
                )
            }
        }
        appendSigRows(sigArr)
        appendSigRows(ataSigArr)
        if (ataSigArr != null && ataSigArr.length() > 0) {
            rows.sortByDescending { it.blockTimeSec }
        }
        if (rows.size > safeLimit) {
            rows.subList(safeLimit, rows.size).clear()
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
            resolveDevnetMirrorMints(
                devnetMints = txMints,
                rpcUrl = rpcUrl,
                localKnownMirrors = localKnownMirrors,
                candidateMainnetMints = knownTokens.keys + candidateMainnetMints,
            )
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

    private fun rpcEndpointsFor(rpcUrl: String, preferArchival: Boolean, method: String = ""): List<String> = when {
        // Route Devnet through VIGIL Cloudflare Worker RPC relay + independent Devnet RPCs
        // so carrier DNS blocks on api.devnet.solana.com never fail Swap, Token Accounts, Send, or History.
        rpcUrl == DEVNET_RPC || rpcUrl == DEVNET_PROXY_RPC || rpcUrl == MAGICBLOCK_DEVNET_RPC ->
            DEVNET_RPCS
        rpcUrl == MAINNET_RPC || rpcUrl == PUBLICNODE_MAINNET_RPC || rpcUrl == MAINNET_PROXY_RPC -> when {
            method == "getTokenAccountsByOwner" -> MAINNET_RPCS_INDEXED
            preferArchival -> MAINNET_RPCS_ARCHIVAL
            else -> MAINNET_RPCS_FAST
        }
        else -> listOf(rpcUrl, MAINNET_RPC, MAINNET_PROXY_RPC, PUBLICNODE_MAINNET_RPC).distinct()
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
            val err = res.exceptionOrNull()
            if (err is CancellationException) throw err
            lastError = err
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
            val arr = JSONArray(body)
            if (arr.length() > 0 && isProviderRejectError(arr.optJSONObject(0)?.optJSONObject("error"))) {
                throw IllegalStateException("Solana RPC Batch provider rejected request")
            }
            arr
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
        val endpoints = rpcEndpointsFor(rpcUrl, preferArchival, method)
        var lastError: Throwable? = null
        endpoints.forEachIndexed { idx, endpoint ->
            if (idx > 0 && endpoint == endpoints[idx - 1]) {
                runCatching { Thread.sleep(450L) }
            }
            val res = runCatching { rpcPostSingle(endpoint, method, params) }
            if (res.isSuccess) return res.getOrThrow()
            val err = res.exceptionOrNull()
            if (err is CancellationException) throw err
            lastError = err
        }
        val cleanMsg = lastError?.message?.trim()?.trimEnd(':')?.takeIf { it.isNotBlank() }
        val friendly = when {
            cleanMsg == null -> "Solana RPC $method failed"
            cleanMsg.contains("Unable to resolve host", ignoreCase = true) ||
                cleanMsg.contains("UnknownHostException", ignoreCase = true) ||
                cleanMsg.contains("No address associated", ignoreCase = true) ||
                cleanMsg.contains("Failed to connect", ignoreCase = true) ||
                cleanMsg.contains("ECONNREFUSED", ignoreCase = true) ->
                "Network unreachable. Check your internet connection and try again."
            cleanMsg.contains("timeout", ignoreCase = true) ||
                cleanMsg.contains("timed out", ignoreCase = true) ->
                "Connection timed out. Please try again."
            else -> cleanMsg
        }
        throw IllegalStateException(friendly, lastError)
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
            val json = JSONObject(body)
            val errObj = json.optJSONObject("error")
            if (isProviderRejectError(errObj)) {
                throw IllegalStateException("Solana RPC provider unavailable: ${errObj?.optString("message").orEmpty()}")
            }
            json
        } finally {
            conn.disconnect()
        }
    }
}
