package com.vigilseeker.app.util

sealed class ParsedSolanaTarget {
    data class Address(val base58: String, val sourceLabel: String) : ParsedSolanaTarget()
    data class SkrDomain(val domain: String) : ParsedSolanaTarget()
    data class SolanaPayUri(
        val recipient: String,
        val amountSol: Double? = null,
        val splToken: String? = null,
        val label: String? = null,
        val memo: String? = null,
    ) : ParsedSolanaTarget()
}

/**
 * Extracts Solana mint addresses, wallets, .skr domains, and Solana Pay URIs from
 * raw text, clipboard snippets, or shared DEX links (pump.fun, dexscreener, birdeye,
 * solscan, geckoterminal, coingecko, jup.ag).
 */
object SolanaInputParser {
    private val SKR_REGEX = Regex("\\b([a-zA-Z0-9][a-zA-Z0-9_-]{0,31}\\.skr)\\b", RegexOption.IGNORE_CASE)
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

        // 1. Solana Pay URI: solana:<recipient>?amount=0.1&spl-token=...&memo=...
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
                            val v = java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8")
                            params[k] = v
                        }
                    }
                }
                return ParsedSolanaTarget.SolanaPayUri(
                    recipient = recipient,
                    amountSol = params["amount"]?.toDoubleOrNull(),
                    splToken = params["spl-token"]?.takeIf { SolanaMath.isValidBase58Address(it) },
                    label = params["label"],
                    memo = params["memo"] ?: params["message"],
                )
            }
        }

        // 2. Known Solana DEX / Explorer URLs
        for ((source, regex) in URL_MINT_REGEXES) {
            val m = regex.find(text)
            if (m != null) {
                val candidate = m.groupValues[1]
                if (SolanaMath.isValidBase58Address(candidate)) {
                    return ParsedSolanaTarget.Address(candidate, source)
                }
            }
        }

        // 3. .skr domain name
        val skrMatch = SKR_REGEX.find(text)
        if (skrMatch != null) {
            return ParsedSolanaTarget.SkrDomain(skrMatch.groupValues[1].lowercase())
        }

        // 4. Direct or embedded Solana Base58 address
        if (SolanaMath.isValidBase58Address(text)) {
            return ParsedSolanaTarget.Address(text, "address")
        }
        val embedded = STANDALONE_BASE58_REGEX.find(text)
        if (embedded != null) {
            val candidate = embedded.groupValues[1]
            // Avoid accidentally matching plain English 32+ char URL slugs with no digits/mixed case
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
