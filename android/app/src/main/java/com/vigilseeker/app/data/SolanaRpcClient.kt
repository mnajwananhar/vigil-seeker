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
