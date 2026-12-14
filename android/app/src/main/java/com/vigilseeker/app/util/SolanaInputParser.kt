package com.vigilseeker.app.util

import com.vigilseeker.app.data.SolanaRpcClient

sealed class ParsedSolanaTarget {
    data class Address(val base58: String, val sourceLabel: String) : ParsedSolanaTarget()
    data class SkrDomain(val domain: String) : ParsedSolanaTarget()
    data class SolanaPayUri(
        val recipient: String,
        val amountSol: Double? = null,
        val splToken: String? = null,
        val reference: String? = null,
        val label: String? = null,
        val memo: String? = null,
    ) : ParsedSolanaTarget()
    data class WebOrBlinkUrl(
        val url: String,
        val isBlink: Boolean,
    ) : ParsedSolanaTarget()
}

/**
 * Extracts Solana mint addresses, wallets, .skr domains, Solana Pay URIs, and Solana Blinks / web dApp URLs
 * from raw text, clipboard snippets, QR codes, or shared chat links.
 */
object SolanaInputParser {
    private val SKR_REGEX = Regex("\\b([a-zA-Z0-9][a-zA-Z0-9_-]{0,31}\\.skr)\\b", RegexOption.IGNORE_CASE)
    private val HTTP_URL_REGEX = Regex("(https?://[^\\s<>\"']+)", RegexOption.IGNORE_CASE)
    private val URL_MINT_REGEXES = listOf(
        "pump.fun" to Regex("pump\\.fun/(?:coin/)?([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE),
        "dexscreener" to Regex("dexscreener\\.com/solana/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE),
        "birdeye" to Regex("birdeye\\.so/token/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE),
        "solscan" to Regex("solscan\\.io/(?:token|account)/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE),
        "geckoterminal" to Regex("geckoterminal\\.com/solana/(?:pools|tokens)/([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE),
        "jupiter" to Regex("jup\\.ag/(?:swap|tokens)/[^\\s?#]*?([1-9A-HJ-NP-Za-km-z]{32,44})", RegexOption.IGNORE_CASE),
    )
    private val STANDALONE_BASE58_REGEX = Regex("(?<![1-9A-HJ-NP-Za-km-z])([1-9A-HJ-NP-Za-km-z]{32,44})(?![1-9A-HJ-NP-Za-km-z])")

    fun parse(rawInput: String?): ParsedSolanaTarget? {
        val text = rawInput?.trim().orEmpty()
        if (text.isEmpty()) return null

        // 0. Solana Action / Blink scheme: solana-action:<url> or solana:https://...
        if (text.startsWith("solana-action:", ignoreCase = true)) {
            val inner = text.substring("solana-action:".length).trim()
            if (inner.isNotEmpty()) {
                return ParsedSolanaTarget.WebOrBlinkUrl(url = text, isBlink = true)
            }
        }
        if (text.startsWith("solana:http://", ignoreCase = true) ||
            text.startsWith("solana:https://", ignoreCase = true)
        ) {
            return ParsedSolanaTarget.WebOrBlinkUrl(url = text, isBlink = true)
        }

        // 1. Solana Pay Transfer URI: solana:<recipient>?amount=0.1&spl-token=...&reference=...&memo=...
        if (text.startsWith("solana:", ignoreCase = true)) {
            val withoutScheme = text.substring(7)
            val qIdx = withoutScheme.indexOf('?')
            val recipient = (if (qIdx >= 0) withoutScheme.substring(0, qIdx) else withoutScheme).trim()
            if (SolanaMath.isValidBase58Address(recipient) || recipient.endsWith(".skr", ignoreCase = true)) {
                val params = mutableMapOf<String, String>()
                if (qIdx >= 0) {
                    withoutScheme.substring(qIdx + 1).split('&').forEach { kv ->
                        val eq = kv.indexOf('=')
                        if (eq > 0) {
                            val k = kv.substring(0, eq).lowercase()
                            val v = runCatching { java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8") }
                                .getOrDefault(kv.substring(eq + 1))
                            params[k] = v
                        }
                    }
                }
                return ParsedSolanaTarget.SolanaPayUri(
                    recipient = recipient,
                    amountSol = params["amount"]?.toDoubleOrNull(),
                    splToken = params["spl-token"]?.takeIf { SolanaMath.isValidBase58Address(it) },
                    reference = params["reference"]?.takeIf { SolanaMath.isValidBase58Address(it) },
                    label = params["label"],
                    memo = params["memo"] ?: params["message"],
                )
            }
        }

        // 2. Clickable VIGIL HTTPS Payment Link: https://.../pay?to=<recipient>&a=1.81&t=USDC&ref=...
        val httpCheck = HTTP_URL_REGEX.find(text)
        if (httpCheck != null) {
            val candidateUrl = httpCheck.groupValues[1].trimEnd('.', ',', ')', ']', ';')
            val qPos = candidateUrl.indexOf('?')
            val pathPart = (if (qPos >= 0) candidateUrl.substring(0, qPos) else candidateUrl).lowercase()
            if (qPos >= 0 && pathPart.endsWith("/pay")) {
                val params = mutableMapOf<String, String>()
                candidateUrl.substring(qPos + 1).split('&').forEach { kv ->
                    val eq = kv.indexOf('=')
                    if (eq > 0) {
                        val k = kv.substring(0, eq).lowercase()
                        val v = runCatching { java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8") }
                            .getOrDefault(kv.substring(eq + 1))
                        params[k] = v
                    }
                }
                val recipient = (params["to"] ?: params["r"]).orEmpty().trim()
                if (SolanaMath.isValidBase58Address(recipient) || recipient.endsWith(".skr", ignoreCase = true)) {
                    val isDevnet = (params["c"] ?: params["cluster"]).equals("devnet", ignoreCase = true)
                    val tokenSym = (params["t"] ?: params["token"]).orEmpty().trim().uppercase()
                    val explicitMint = (params["m"] ?: params["mint"] ?: params["spl-token"])
                        ?.trim()
                        ?.takeIf { SolanaMath.isValidBase58Address(it) }
                    val resolvedMint = explicitMint ?: when (tokenSym) {
                        "USDC" -> if (isDevnet) SolanaRpcClient.DEVNET_USDC_MINT else SolanaRpcClient.MAINNET_USDC_MINT
                        else -> null
                    }
                    val label = (params["l"] ?: params["label"])?.takeIf { it.isNotBlank() }
                    val participant = (params["p"] ?: params["for"])?.takeIf { it.isNotBlank() }
                    val memo = when {
                        label != null && participant != null -> "$label ($participant)"
                        label != null -> label
                        else -> params["memo"] ?: params["message"]
                    }
                    return ParsedSolanaTarget.SolanaPayUri(
                        recipient = recipient,
                        amountSol = (params["a"] ?: params["amount"])?.toDoubleOrNull(),
                        splToken = resolvedMint,
                        reference = (params["ref"] ?: params["reference"])?.takeIf { SolanaMath.isValidBase58Address(it) },
                        label = label,
                        memo = memo,
                    )
                }
            }
        }

        // 3. Known Solana DEX / Explorer URLs containing a specific token or wallet address
        for ((source, regex) in URL_MINT_REGEXES) {
            val m = regex.find(text)
            if (m != null) {
                val candidate = m.groupValues[1]
                if (SolanaMath.isValidBase58Address(candidate)) {
                    return ParsedSolanaTarget.Address(candidate, source)
                }
            }
        }

        // 3. Web dApp URLs & Dialect / Blink links (https://dial.to/?action=..., phishing/claim URLs, dApps)
        val urlMatch = HTTP_URL_REGEX.find(text)
        if (urlMatch != null) {
            val cleanUrl = urlMatch.groupValues[1].trimEnd('.', ',', ')', ']', ';')
            val isBlink = cleanUrl.contains("dial.to", ignoreCase = true) ||
                cleanUrl.contains("action=", ignoreCase = true) ||
                cleanUrl.contains("solana-action", ignoreCase = true)
            return ParsedSolanaTarget.WebOrBlinkUrl(url = cleanUrl, isBlink = isBlink)
        }

        // 4. .skr domain name
        val skrMatch = SKR_REGEX.find(text)
        if (skrMatch != null) {
            return ParsedSolanaTarget.SkrDomain(skrMatch.groupValues[1].lowercase())
        }

        // 5. Direct or embedded Solana Base58 address
        if (SolanaMath.isValidBase58Address(text)) {
            return ParsedSolanaTarget.Address(text, "address")
        }
        val embedded = STANDALONE_BASE58_REGEX.find(text)
        if (embedded != null) {
            val candidate = embedded.groupValues[1]
            val hasDigit = candidate.any { it.isDigit() }
            val hasUpper = candidate.any { it.isUpperCase() }
            val hasLower = candidate.any { it.isLowerCase() }
            if (hasDigit && (hasUpper || hasLower)) {
                return ParsedSolanaTarget.Address(candidate, "text")
            }
        }
        return null
    }
}
