package com.vigilseeker.app.assist

import android.app.assist.AssistStructure
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SolanaMath
import java.math.BigInteger
import java.util.Locale

sealed class VoiceCommandIntent {
    data class AuditMint(val mint: String, val label: String, val autoBuy: Boolean = false) : VoiceCommandIntent()
    data class SearchTokenQuery(val query: String, val autoBuy: Boolean = false) : VoiceCommandIntent()
    data class InspectSkrDomain(val domain: String) : VoiceCommandIntent()
    data object ScanClipboard : VoiceCommandIntent()
    data object Dismiss : VoiceCommandIntent()
}

/**
 * Pure-Kotlin screen intelligence parser used by VIGIL's Hold-Power Digital Assistant
 * (`VigilVoiceInteractionService`) and `QuickAuditActivity`:
 * - Walks Android's live `AssistStructure` and ML Kit OCR text lines from ANY foreground app
 *   (WhatsApp, Telegram, X, Discord, Chrome, Messages, Gallery) without manual text selection or copying.
 * - Strictly prioritizes real on-screen signals:
 *   1. Decoded on-screen QR codes (Solana Pay, token CA, wallet, dApp link)
 *   2. Solana Pay URIs
 *   3. Verified 32-byte Ed25519 Solana Contract Addresses & Wallets (including 2-line wrapped CAs & token URLs)
 *   4. `.skr` Seeker domains
 *   5. Specific external dApp / Blink / phishing URLs (never bare generic launchpad/social homepages)
 */
object AssistScreenScanner {

    private const val BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    private val BASE58_CANDIDATE_RE =
        Regex("(?<![1-9A-HJ-NP-Za-km-z])([1-9A-HJ-NP-Za-km-z]{32,44})(?![1-9A-HJ-NP-Za-km-z])")
    private val SKR_RE =
        Regex("\\b([a-zA-Z0-9][a-zA-Z0-9_-]{0,31}\\.skr)\\b", RegexOption.IGNORE_CASE)
    private val URL_RE =
        Regex("(https?://[^\\s<>\"'\\)]+|solana-action:[^\\s<>\"']+|solana:[^\\s<>\"']+)", RegexOption.IGNORE_CASE)
    private val WRAPPED_BASE58_LINEBREAK_RE =
        Regex("([1-9A-HJ-NP-Za-km-z]{6,40})\\s*[\\r\\n]+\\s*([1-9A-HJ-NP-Za-km-z]{4,38})(?:\\s*[\\r\\n]+\\s*([1-9A-HJ-NP-Za-km-z]{2,30}))?")
    private val INVISIBLE_FORMAT_CHARS_RE =
        Regex("[\\u200B\\u200C\\u200D\\u200E\\u200F\\uFEFF\\u00AD]")
    private val BARE_SOLANA_HOST_URL_RE = Regex(
        "(?<![a-zA-Z0-9:/.-])((?:pump\\.fun|dexscreener\\.com|birdeye\\.so|solscan\\.io|geckoterminal\\.com|jup\\.ag|dial\\.to)/[^\\s<>\"'\\)]+)",
        RegexOption.IGNORE_CASE,
    )

    // Generic OS / social chrome domains that should never crowd out real crypto targets
    private val GENERIC_CHROME_HOSTS = setOf(
        "google.com",
        "www.google.com",
        "accounts.google.com",
        "policies.google.com",
        "support.google.com",
        "play.google.com",
        "t.me",
        "telegram.org",
        "whatsapp.com",
        "wa.me",
        "x.com",
        "twitter.com",
        "instagram.com",
        "facebook.com",
        "youtube.com",
        "youtu.be",
        "tiktok.com",
        "android.com",
        "vigil.dejanmna.my.id",
    )

    // Launchpad / explorer root domains that are meaningless when bare (no token CA path/query)
    private val BARE_EXPLORER_OR_LAUNCHPAD_HOSTS = setOf(
        "pump.fun",
        "www.pump.fun",
        "dexscreener.com",
        "www.dexscreener.com",
        "birdeye.so",
        "www.birdeye.so",
        "solscan.io",
        "www.solscan.io",
        "explorer.solana.com",
        "jup.ag",
        "www.jup.ag",
        "raydium.io",
        "www.raydium.io",
        "gmgn.ai",
        "www.gmgn.ai",
        "axiom.trade",
        "photon-sol.tinyastro.io",
        "phantom.app",
        "solflare.com",
        "coingecko.com",
        "www.coingecko.com",
    )

    // Instant zero-latency map for top Solana tokens
    private val CANONICAL_VOICE_MINTS = mapOf(
        "sol" to ("So11111111111111111111111111111111111111112" to "SOL"),
        "solana" to ("So11111111111111111111111111111111111111112" to "SOL"),
        "usdc" to ("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" to "USDC"),
        "usdt" to ("Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" to "USDT"),
        "bonk" to ("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" to "BONK"),
        "jup" to ("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" to "JUP"),
        "jupiter" to ("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" to "JUP"),
        "wif" to ("EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" to "WIF"),
        "dogwifhat" to ("EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" to "WIF"),
        "popcat" to ("7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr" to "POPCAT"),
        "pop cat" to ("7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr" to "POPCAT"),
        "ray" to ("4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R" to "RAY"),
        "raydium" to ("4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R" to "RAY"),
        "jto" to ("jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL" to "JTO"),
        "jito" to ("jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL" to "JTO"),
        "pyth" to ("HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3" to "PYTH"),
        "render" to ("rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof" to "RENDER"),
        "pengu" to ("2zMMhcVQEXDtdEjfvsFS7oL7H13fA26zK1zQ8E7Zpump" to "PENGU"),
        "trump" to ("6p6xgHyF7AeE6TZkSmFsko444wqoP15icUSqi2jfGiPN" to "TRUMP"),
        "fartcoin" to ("9BB6NFEcjBCtnNLFko2FqVQBq8HHM13kCyYcdQbgpump" to "FARTCOIN"),
        "skr" to ("SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3" to "SKR"),
        "seeker" to ("SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3" to "SKR"),
        "orca" to ("orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE" to "ORCA"),
        "drift" to ("DriFtupJYLTosbwoN8koMbEYSx54aFAVLddWsbksjwg7" to "DRIFT"),
    )

    private val VOICE_FILLER_PREFIX_RE = Regex(
        "^(?:hey\\s+|hai\\s+|halo\\s+|ok\\s+|oke\\s+)?(?:vigil\\s+)?(?:tolong\\s+|coba\\s+|please\\s+)?(?:cek|check|audit|scan|lihat|liat|periksa|harga|price|info|inspect|analisa|analisis|beli|buy|swap|cari|search)\\s+",
        RegexOption.IGNORE_CASE,
    )
    private val VOICE_FILLER_WORDS_RE = Regex(
        "\\b(?:token|koin|coin|crypto|kripto|solana|ini|dong|ya|nya|sekarang|now|please|tolong)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun extractRawStringsFromStructure(structure: AssistStructure?): List<String> {
        if (structure == null) return emptyList()
        val texts = ArrayList<String>(128)
        val visited = intArrayOf(0)
        // WhatsApp chat RecyclerViews routinely hold 1,000-2,000 ViewNodes; keep headroom so bottom messages aren't truncated
        val maxNodes = 2500
        for (w in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(w)?.rootViewNode ?: continue
            collectViewNodeTexts(root, texts, visited, maxNodes)
            if (visited[0] >= maxNodes) break
        }
        return texts
    }

    fun extractTargetsFromStructure(structure: AssistStructure?, maxTargets: Int = 6): List<String> {
        val texts = extractRawStringsFromStructure(structure)
        return extractTargetsFromStrings(texts, maxTargets = maxTargets)
    }

    private fun collectViewNodeTexts(
        node: AssistStructure.ViewNode,
        out: MutableList<String>,
        visited: IntArray,
        maxNodes: Int,
    ) {
        if (visited[0] >= maxNodes) return
        visited[0]++

        if (node.visibility == android.view.View.GONE) return

        // Intentionally do NOT manufacture synthetic "https://<webDomain>" strings from node.webDomain:
        // stale/hidden WebView domains (e.g. pump.fun) otherwise crowd out real visible CAs & QRs!
        node.text?.toString()?.trim()?.takeIf { it.length >= 4 }?.let { out += it }
        node.contentDescription?.toString()?.trim()?.takeIf { it.length >= 4 }?.let { out += it }

        val count = node.childCount
        for (i in 0 until count) {
            if (visited[0] >= maxNodes) return
            val child = node.getChildAt(i) ?: continue
            collectViewNodeTexts(child, out, visited, maxNodes)
        }
    }

    /**
     * Combines decoded on-screen QR payloads and all screen text strings (from AssistStructure +
     * ML Kit OCR) into a strictly prioritized deduplicated target list:
     * 1. Decoded on-screen QR codes (unwrapped to embedded CA if token URL, or raw Solana Pay / CA / URL)
     * 2. Solana Pay URIs
     * 3. Verified 32-byte Ed25519 Solana addresses / CAs (standalone, 2-line wrapped, or embedded in token URLs)
     * 4. `.skr` Seeker domains
     * 5. Specific external dApp / Blink / phishing URLs (excluding generic social chrome & bare root homepages)
     */
    fun combineAndRankScreenTargets(
        qrPayloads: Iterable<String>,
        screenTexts: Iterable<String>,
        maxTargets: Int = 6,
    ): List<String> {
        val qrOrdered = LinkedHashSet<String>()
        for (rawQr in qrPayloads) {
            val clean = rawQr.trim()
            if (clean.isEmpty()) continue
            val parsed = SolanaInputParser.parse(clean) ?: continue
            when (parsed) {
                is ParsedSolanaTarget.SolanaPayUri -> qrOrdered += parsed.rawUri
                is ParsedSolanaTarget.Address -> if (isStrictSolanaPubkey(parsed.base58)) qrOrdered += parsed.base58
                is ParsedSolanaTarget.SkrDomain -> qrOrdered += parsed.domain.lowercase(Locale.US)
                is ParsedSolanaTarget.WebOrBlinkUrl -> {
                    val embeddedCa = extractEmbeddedBase58FromUrl(parsed.url)
                    if (embeddedCa != null) {
                        qrOrdered += embeddedCa
                    } else {
                        qrOrdered += parsed.url
                    }
                }
            }
        }

        val textRanked = extractTargetsFromStrings(screenTexts, maxTargets = maxTargets)
        val merged = LinkedHashSet<String>()
        merged.addAll(qrOrdered)
        merged.addAll(textRanked)
        return merged.take(maxTargets)
    }

    fun sanitizeInvisibleChars(input: String): String {
        return INVISIBLE_FORMAT_CHARS_RE.replace(input, "").replace('\u00A0', ' ')
    }

    private fun unwrapMultilineUrls(text: String): List<String> {
        if (!text.contains('\n') && !text.contains('\r')) return emptyList()
        val lines = text.split(Regex("[\\r\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return emptyList()
        val rebuilt = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val startMatch = URL_RE.find(line)
            if (startMatch != null && startMatch.range.last >= line.length - 2) {
                val sb = StringBuilder(startMatch.groupValues[1])
                var j = i + 1
                while (j < lines.size && j <= i + 6) {
                    val next = lines[j]
                    // Stop if the continuation line clearly starts a new sentence with spaces
                    if (next.contains(' ') && !next.startsWith("=") && !next.startsWith("&")) {
                        val firstToken = next.substringBefore(' ')
                        if (firstToken.length >= 4 && (firstToken.contains('=') || firstToken.contains('&') || firstToken.all { it in BASE58_ALPHABET })) {
                            sb.append(firstToken)
                        }
                        break
                    }
                    sb.append(next)
                    j++
                }
                if (sb.length > startMatch.groupValues[1].length) {
                    rebuilt += sb.toString()
                }
                i = j
            } else {
                i++
            }
        }
        return rebuilt
    }

    fun extractTargetsFromStrings(texts: Iterable<String>, maxTargets: Int = 6): List<String> {
        val payUris = LinkedHashSet<String>()
        val addresses = LinkedHashSet<String>()
        val skrDomains = LinkedHashSet<String>()
        val externalUrls = LinkedHashSet<String>()

        // Clean WhatsApp/Telegram invisible BiDi/zero-width chars & unwrap 2-3 line wrapped CAs and URLs
        val rawList = texts.map { sanitizeInvisibleChars(it).trim() }.filter { it.length >= 4 }
        val expandedTexts = ArrayList<String>(rawList.size * 3)
        for (i in rawList.indices) {
            val t = rawList[i]
            val normalized = if (t.contains('\n') || t.contains('\r')) {
                WRAPPED_BASE58_LINEBREAK_RE.replace(t) { m ->
                    val merged3 = m.groupValues[1] + m.groupValues[2] + m.groupValues[3]
                    val merged2 = m.groupValues[1] + m.groupValues[2]
                    when {
                        m.groupValues[3].isNotEmpty() && isStrictSolanaPubkey(merged3) -> merged3
                        isStrictSolanaPubkey(merged2) -> merged2
                        else -> m.value
                    }
                }
            } else {
                t
            }
            expandedTexts += normalized
            expandedTexts.addAll(unwrapMultilineUrls(t))

            // Stitch adjacent OCR lines (2-line and 3-line wrapped CAs, even after prefixes like "CA:" or "coin/")
            if (i + 1 < rawList.size) {
                val tail = t.takeLastWhile { it in BASE58_ALPHABET }
                val head1 = rawList[i + 1].takeWhile { it in BASE58_ALPHABET }
                val stitched2 = tail + head1
                if (tail.length in 6..40 && head1.length in 4..38 && isStrictSolanaPubkey(stitched2)) {
                    expandedTexts += stitched2
                } else if (i + 2 < rawList.size && tail.length >= 6 && head1.length == rawList[i + 1].length) {
                    val head2 = rawList[i + 2].takeWhile { it in BASE58_ALPHABET }
                    val stitched3 = tail + head1 + head2
                    if (head2.length in 2..30 && isStrictSolanaPubkey(stitched3)) {
                        expandedTexts += stitched3
                    }
                }
            }
        }

        for (text in expandedTexts) {
            // 1. Check URLs / Solana schemes inside text
            for (m in URL_RE.findAll(text)) {
                val url = m.groupValues[1].trimEnd('.', ',', ';', ')', ']', '>', '"', '\'', '*', '_', '`')
                val parsed = SolanaInputParser.parse(url)
                when (parsed) {
                    is ParsedSolanaTarget.SolanaPayUri -> payUris += parsed.rawUri
                    is ParsedSolanaTarget.Address -> if (isStrictSolanaPubkey(parsed.base58)) addresses += parsed.base58
                    is ParsedSolanaTarget.WebOrBlinkUrl -> {
                        val embeddedCa = extractEmbeddedBase58FromUrl(parsed.url)
                        if (embeddedCa != null) {
                            addresses += embeddedCa
                        } else if (parsed.isBlink || (!isGenericChromeHost(parsed.url) && !isBareGenericHomepage(parsed.url))) {
                            externalUrls += parsed.url
                        }
                    }
                    else -> Unit
                }
            }

            // 1b. Check scheme-less Solana DEX / launchpad links (e.g. "pump.fun/coin/<CA>" in WA/Telegram chat)
            for (m in BARE_SOLANA_HOST_URL_RE.findAll(text)) {
                val bare = "https://" + m.groupValues[1].trimEnd('.', ',', ';', ')', ']', '>', '"', '\'', '*', '_', '`')
                val embeddedCa = extractEmbeddedBase58FromUrl(bare)
                if (embeddedCa != null) {
                    addresses += embeddedCa
                } else if (!isGenericChromeHost(bare) && !isBareGenericHomepage(bare)) {
                    externalUrls += bare
                }
            }

            // 2. Check standalone Solana Base58 addresses (verified via strict 32-byte Ed25519 decode)
            for (m in BASE58_CANDIDATE_RE.findAll(text)) {
                val cand = m.groupValues[1]
                if (isStrictSolanaPubkey(cand)) {
                    addresses += cand
                }
            }

            // 3. Check .skr Seeker domains
            for (m in SKR_RE.findAll(text)) {
                skrDomains += m.groupValues[1].lowercase(Locale.US)
            }
        }

        val cleanPayUris = payUris.filterNot { candidate ->
            payUris.any { fuller -> fuller.length > candidate.length && fuller.startsWith(candidate) }
        }
        val cleanAddresses = addresses.filterNot { candidate ->
            addresses.any { fuller -> fuller.length > candidate.length && fuller.contains(candidate) }
        }

        val ordered = LinkedHashSet<String>()
        ordered.addAll(cleanPayUris)
        ordered.addAll(cleanAddresses)
        ordered.addAll(skrDomains)
        ordered.addAll(externalUrls)
        return ordered.take(maxTargets)
    }

    private fun extractEmbeddedBase58FromUrl(url: String): String? {
        for (m in BASE58_CANDIDATE_RE.findAll(url)) {
            val cand = m.groupValues[1]
            if (isStrictSolanaPubkey(cand)) return cand
        }
        return null
    }

    private fun isStrictSolanaPubkey(input: String): Boolean {
        if (!SolanaMath.isValidBase58Address(input)) return false
        var value = BigInteger.ZERO
        val base = BigInteger.valueOf(58L)
        for (ch in input) {
            val digit = BASE58_ALPHABET.indexOf(ch)
            if (digit < 0) return false
            value = value.multiply(base).add(BigInteger.valueOf(digit.toLong()))
        }
        val raw = value.toByteArray()
        val stripped = if (raw.isNotEmpty() && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
        val leadingZeros = input.takeWhile { it == '1' }.length
        val decodedLen = leadingZeros + if (value == BigInteger.ZERO) 0 else stripped.size
        return decodedLen == 32
    }

    private fun isGenericChromeHost(url: String): Boolean {
        val host = extractHost(url)
        if (host.isBlank()) return true
        return host in GENERIC_CHROME_HOSTS || GENERIC_CHROME_HOSTS.any { host.endsWith(".$it") }
    }

    private fun isBareGenericHomepage(url: String): Boolean {
        val host = extractHost(url)
        if (host !in BARE_EXPLORER_OR_LAUNCHPAD_HOSTS) return false
        val afterScheme = url.substringAfter("://", "")
        val pathAndQuery = afterScheme.substringAfter('/', "").trim('/')
        // Ignore bare homepages like https://pump.fun or https://pump.fun/board with no token CA
        return pathAndQuery.isEmpty() || pathAndQuery.equals("board", ignoreCase = true) ||
            pathAndQuery.equals("home", ignoreCase = true)
    }

    private fun extractHost(url: String): String {
        return runCatching {
            val afterScheme = url.substringAfter("://", "")
            afterScheme.substringBefore('/').substringBefore('?').substringBefore(':').lowercase(Locale.US)
        }.getOrDefault("")
    }

    fun parseVoiceCommand(rawTranscript: String): VoiceCommandIntent? {
        val clean = rawTranscript.trim()
        if (clean.isEmpty()) return null
        val lower = clean.lowercase(Locale.US)

        if (lower in setOf("close", "tutup", "keluar", "batal", "cancel", "dismiss")) {
            return VoiceCommandIntent.Dismiss
        }
        if (lower.contains("clipboard") || lower.contains("tempel") || lower.contains("paste") ||
            lower == "scan" || lower == "scan layar" || lower == "scan screen" || lower == "cek layar"
        ) {
            return VoiceCommandIntent.ScanClipboard
        }

        val directParsed = SolanaInputParser.parse(clean)
        when (directParsed) {
            is ParsedSolanaTarget.Address -> return VoiceCommandIntent.AuditMint(directParsed.base58, directParsed.base58.take(6))
            is ParsedSolanaTarget.SkrDomain -> return VoiceCommandIntent.InspectSkrDomain(directParsed.domain)
            else -> Unit
        }

        val wantsBuy = lower.startsWith("beli ") || lower.startsWith("buy ") || lower.startsWith("swap ") ||
            lower.contains(" beli ") || lower.contains(" buy ")

        var stripped = clean
        repeat(3) {
            val next = VOICE_FILLER_PREFIX_RE.replaceFirst(stripped, "").trim()
            if (next == stripped) return@repeat
            stripped = next
        }
        stripped = VOICE_FILLER_WORDS_RE.replace(stripped, " ").replace(Regex("\\s+"), " ").trim()
        if (stripped.isEmpty()) return null

        val lookupKey = stripped.lowercase(Locale.US)
        CANONICAL_VOICE_MINTS[lookupKey]?.let { (mint, sym) ->
            return VoiceCommandIntent.AuditMint(mint = mint, label = sym, autoBuy = wantsBuy)
        }
        val firstWord = lookupKey.substringBefore(' ')
        CANONICAL_VOICE_MINTS[firstWord]?.let { (mint, sym) ->
            return VoiceCommandIntent.AuditMint(mint = mint, label = sym, autoBuy = wantsBuy)
        }

        return VoiceCommandIntent.SearchTokenQuery(query = stripped.take(36), autoBuy = wantsBuy)
    }
}
