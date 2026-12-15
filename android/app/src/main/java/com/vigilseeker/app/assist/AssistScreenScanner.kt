package com.vigilseeker.app.assist

import android.app.assist.AssistStructure
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SolanaMath
import java.util.Locale

sealed class VoiceCommandIntent {
    data class AuditMint(val mint: String, val label: String, val autoBuy: Boolean = false) : VoiceCommandIntent()
    data class SearchTokenQuery(val query: String, val autoBuy: Boolean = false) : VoiceCommandIntent()
    data class InspectSkrDomain(val domain: String) : VoiceCommandIntent()
    data object ScanClipboard : VoiceCommandIntent()
    data object Dismiss : VoiceCommandIntent()
}

/**
 * Pure-Kotlin screen & voice intelligence parser used by VIGIL's system-wide Android Digital Assistant
 * (`VigilVoiceInteractionService`) and `QuickAuditActivity`:
 * - Walks Android's live `AssistStructure` from ANY foreground app (WhatsApp, Telegram, X, Discord, Chrome,
 *   Messages, Notes) to extract visible Solana contract addresses, wallets, `.skr` domains, Solana Pay URIs,
 *   and dApp / Blink / phishing URLs with ZERO manual text highlighting or copying required.
 * - Parses English & Indonesian voice commands ("cek bonk", "audit jup", "beli wif", "scan clipboard").
 */
object AssistScreenScanner {

    private val BASE58_CANDIDATE_RE =
        Regex("(?<![1-9A-HJ-NP-Za-km-z])([1-9A-HJ-NP-Za-km-z]{32,44})(?![1-9A-HJ-NP-Za-km-z])")
    private val SKR_RE =
        Regex("\\b([a-zA-Z0-9][a-zA-Z0-9_-]{0,31}\\.skr)\\b", RegexOption.IGNORE_CASE)
    private val URL_RE =
        Regex("(https?://[^\\s<>\"'\\)]+|solana-action:[^\\s<>\"']+|solana:[^\\s<>\"']+)", RegexOption.IGNORE_CASE)

    // Domains belonging to generic social/OS chrome that shouldn't crowd out real crypto links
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

    // Instant zero-latency map for top Solana voice queries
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

    fun extractTargetsFromStructure(structure: AssistStructure?, maxTargets: Int = 6): List<String> {
        if (structure == null) return emptyList()
        val texts = ArrayList<String>(64)
        val visited = intArrayOf(0)
        val maxNodes = 800
        for (w in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(w)?.rootViewNode ?: continue
            collectViewNodeTexts(root, texts, visited, maxNodes)
            if (visited[0] >= maxNodes) break
        }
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

        // Skip invisible off-screen clutter where possible
        if (node.visibility == android.view.View.GONE) return

        node.text?.toString()?.trim()?.takeIf { it.length >= 4 }?.let { out += it }
        node.contentDescription?.toString()?.trim()?.takeIf { it.length >= 4 }?.let { out += it }
        node.webDomain?.trim()?.takeIf { it.contains('.') }?.let { dom ->
            out += "https://$dom"
        }

        val count = node.childCount
        for (i in 0 until count) {
            if (visited[0] >= maxNodes) return
            val child = node.getChildAt(i) ?: continue
            collectViewNodeTexts(child, out, visited, maxNodes)
        }
    }

    private val WRAPPED_BASE58_LINEBREAK_RE =
        Regex("([1-9A-HJ-NP-Za-km-z]{8,40})\\s*[\\r\\n]+\\s*([1-9A-HJ-NP-Za-km-z]{4,36})")

    /**
     * Pure-Kotlin prioritized extraction from raw UI text strings (AssistStructure or OCR):
     * Priority 1: Solana Pay URIs & explicit Solana URLs with embedded mints
     * Priority 2: Valid 32-44 char Base58 Solana addresses / CAs (including line-wrapped chat/OCR CAs)
     * Priority 3: `.skr` domains
     * Priority 4: External dApp / Blink / phishing URLs (excluding generic Google/Telegram/WA chrome)
     */
    fun extractTargetsFromStrings(texts: Iterable<String>, maxTargets: Int = 6): List<String> {
        val payUris = LinkedHashSet<String>()
        val addresses = LinkedHashSet<String>()
        val skrDomains = LinkedHashSet<String>()
        val externalUrls = LinkedHashSet<String>()

        // Normalize wrapped Base58 CAs across both intra-string newlines and adjacent OCR lines
        val rawList = texts.map { it.trim() }.filter { it.length >= 4 }
        val expandedTexts = ArrayList<String>(rawList.size * 2)
        for (i in rawList.indices) {
            val t = rawList[i]
            val normalized = if (t.contains('\n') || t.contains('\r')) {
                WRAPPED_BASE58_LINEBREAK_RE.replace(t) { m ->
                    val merged = m.groupValues[1] + m.groupValues[2]
                    if (isStrictSolanaPubkey(merged)) merged else m.value
                }
            } else {
                t
            }
            expandedTexts += normalized
            // Also stitch adjacent OCR/chat lines where a 44-char CA wrapped onto the next line
            if (i + 1 < rawList.size) {
                val tail = t.substringAfterLast(' ').trim()
                val head = rawList[i + 1].substringBefore(' ').trim()
                val stitched = tail + head
                if (tail.length in 8..40 && head.length in 4..36 && isStrictSolanaPubkey(stitched)) {
                    expandedTexts += stitched
                }
            }
        }

        for (text in expandedTexts) {

            // 1. Check URLs / Solana schemes inside text
            for (m in URL_RE.findAll(text)) {
                val url = m.groupValues[1].trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
                val parsed = SolanaInputParser.parse(url)
                when (parsed) {
                    is ParsedSolanaTarget.SolanaPayUri -> payUris += parsed.rawUri
                    is ParsedSolanaTarget.Address -> if (isStrictSolanaPubkey(parsed.base58)) addresses += parsed.base58
                    is ParsedSolanaTarget.WebOrBlinkUrl -> {
                        if (parsed.isBlink || !isGenericChromeHost(parsed.url)) {
                            externalUrls += parsed.url
                        }
                    }
                    else -> Unit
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

        val cleanAddresses = addresses.filterNot { candidate ->
            addresses.any { fuller -> fuller.length > candidate.length && fuller.contains(candidate) }
        }

        val ordered = LinkedHashSet<String>()
        ordered.addAll(payUris)
        ordered.addAll(cleanAddresses)
        ordered.addAll(skrDomains)
        ordered.addAll(externalUrls)
        return ordered.take(maxTargets)
    }

    private const val BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    private fun isStrictSolanaPubkey(input: String): Boolean {
        if (!SolanaMath.isValidBase58Address(input)) return false
        var value = java.math.BigInteger.ZERO
        val base = java.math.BigInteger.valueOf(58L)
        for (ch in input) {
            val digit = BASE58_ALPHABET.indexOf(ch)
            if (digit < 0) return false
            value = value.multiply(base).add(java.math.BigInteger.valueOf(digit.toLong()))
        }
        val raw = value.toByteArray()
        val stripped = if (raw.isNotEmpty() && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
        val leadingZeros = input.takeWhile { it == '1' }.length
        val decodedLen = leadingZeros + if (value == java.math.BigInteger.ZERO) 0 else stripped.size
        return decodedLen == 32
    }

    private fun isGenericChromeHost(url: String): Boolean {
        val host = runCatching {
            val afterScheme = url.substringAfter("://", "")
            afterScheme.substringBefore('/').substringBefore('?').substringBefore(':').lowercase(Locale.US)
        }.getOrDefault("")
        if (host.isBlank()) return true
        return host in GENERIC_CHROME_HOSTS || GENERIC_CHROME_HOSTS.any { host.endsWith(".$it") }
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

        // If user somehow spoke/dictated a .skr domain or exact Base58 address
        val directParsed = SolanaInputParser.parse(clean)
        when (directParsed) {
            is ParsedSolanaTarget.Address -> return VoiceCommandIntent.AuditMint(directParsed.base58, directParsed.base58.take(6))
            is ParsedSolanaTarget.SkrDomain -> return VoiceCommandIntent.InspectSkrDomain(directParsed.domain)
            else -> Unit
        }

        val wantsBuy = lower.startsWith("beli ") || lower.startsWith("buy ") || lower.startsWith("swap ") ||
            lower.contains(" beli ") || lower.contains(" buy ")

        // Strip polite / command prefixes repeatedly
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
        // Check first word if user said e.g. "bonk aman ga" or "jupiter safe"
        val firstWord = lookupKey.substringBefore(' ')
        CANONICAL_VOICE_MINTS[firstWord]?.let { (mint, sym) ->
            return VoiceCommandIntent.AuditMint(mint = mint, label = sym, autoBuy = wantsBuy)
        }

        return VoiceCommandIntent.SearchTokenQuery(query = stripped.take(36), autoBuy = wantsBuy)
    }
}
