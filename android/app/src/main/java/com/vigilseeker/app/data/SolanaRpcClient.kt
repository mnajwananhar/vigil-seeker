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
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Pure-Kotlin Solana JSON-RPC client & Legacy SPL Memo transaction builder.
 * Handles Devnet/Mainnet SOL balances, Token-2022 Seeker Genesis Token (SGT) verification,
 * Devnet airdrop faucet helper, and exact Solana wire-format Memo transactions for Seeker Connect.
 */
class SolanaRpcClient {

    companion object {
        const val DEVNET_RPC = "https://api.devnet.solana.com"
        const val MAINNET_RPC = "https://api.mainnet-beta.solana.com"
        const val SYSTEM_PROGRAM_ID = "11111111111111111111111111111111"
        const val MEMO_PROGRAM_ID = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"
        const val SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
        const val TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
        const val SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
        const val NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112"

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
    }

    suspend fun getSolBalance(address: String, rpcUrl: String = DEVNET_RPC): Double =
        withContext(Dispatchers.IO) {
            val res = rpcPost(rpcUrl, "getBalance", JSONArray().put(address))
            val lamports = res.optJSONObject("result")?.optLong("value", 0L) ?: 0L
            lamports.toDouble() / 1_000_000_000.0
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
        val sigRes = rpcPost(rpcUrl, "getSignaturesForAddress", JSONArray().put(cleanAddr).put(sigCfg))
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
                val respArr = rpcBatchPost(rpcUrl, batchReq)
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

        fun shortAddr(a: String): String =
            if (a.length <= 12) a else "${a.take(4)}...${a.takeLast(4)}"

        fun resolveMeta(mint: String): Triple<String, Double, String?> {
            if (mint == NATIVE_SOL_MINT) return Triple("SOL", solPriceUsd, solImageUrl)
            knownTokens[mint]?.let { return it }
            val sym = KNOWN_MINT_SYMBOLS[mint] ?: mint.take(4).uppercase()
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

            var protocol: String? = null
            for (pk in pubkeys) {
                val pName = KNOWN_PROGRAMS[pk]
                if (pName != null && pName != "Compute") {
                    protocol = pName
                    break
                }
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
                    primaryMint = rec.first
                    primaryDelta = rec.second
                    secondaryMint = sp.first
                    secondaryDelta = sp.second
                    title = "Swapped ${spMeta.first} to ${recMeta.first}"
                    subtitle = protocol ?: "Solana DEX"
                }
                inflows.isNotEmpty() -> {
                    kind = WalletTxKind.RECEIVE
                    val rec = inflows.first()
                    val recMeta = resolveMeta(rec.first)
                    primaryMint = rec.first
                    primaryDelta = rec.second
                    title = "Received ${recMeta.first}"
                    subtitle = counterparty?.let { "From ${shortAddr(it)}" } ?: protocol ?: "Solana transfer"
                }
                outflows.isNotEmpty() -> {
                    kind = WalletTxKind.SEND
                    val sp = outflows.first()
                    val spMeta = resolveMeta(sp.first)
                    primaryMint = sp.first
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

    private fun rpcBatchPost(rpcUrl: String, batchPayload: JSONArray): JSONArray {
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

    private fun rpcPost(rpcUrl: String, method: String, params: JSONArray): JSONObject {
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
