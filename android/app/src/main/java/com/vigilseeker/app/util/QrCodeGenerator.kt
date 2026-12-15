package com.vigilseeker.app.util

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

sealed class ScannedPayload {
    data class SolanaPayUri(
        val recipient: String,
        val amountSol: Double?,
        val label: String?,
        val message: String?,
    ) : ScannedPayload()

    data class SkrDomain(val domain: String) : ScannedPayload()
    data class SolanaAddress(val address: String) : ScannedPayload()
    data class Unknown(val raw: String) : ScannedPayload()
}

object QrCodeGenerator {

    private val BASE58_REGEX = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")

    const val DEFAULT_PAY_BASE_URL = "https://vigil.dejanmna.my.id"

    fun buildShareablePayUrl(
        recipientWallet: String,
        tokenAmount: Double,
        tokenSymbol: String,
        referencePubkey: String? = null,
        billTitle: String? = null,
        participantLabel: String? = null,
        fiatDisplay: String? = null,
        cluster: String = "mainnet",
        baseUrl: String = DEFAULT_PAY_BASE_URL,
    ): String {
        val cleanBase = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_PAY_BASE_URL }
        fun enc(v: String): String = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val params = mutableListOf("to=${enc(recipientWallet.trim())}")
        if (tokenAmount > 0.0) {
            val formattedAmt = java.math.BigDecimal.valueOf(tokenAmount).stripTrailingZeros().toPlainString()
            params += "a=${enc(formattedAmt)}"
        }
        val cleanSym = tokenSymbol.trim().uppercase(java.util.Locale.US).ifBlank { "SOL" }
        params += "t=${enc(cleanSym)}"
        if (!referencePubkey.isNullOrBlank()) {
            params += "ref=${enc(referencePubkey.trim())}"
        }
        if (!billTitle.isNullOrBlank()) {
            params += "l=${enc(billTitle.trim().take(64))}"
        }
        if (!participantLabel.isNullOrBlank()) {
            params += "p=${enc(participantLabel.trim().take(40))}"
        }
        if (!fiatDisplay.isNullOrBlank()) {
            params += "f=${enc(fiatDisplay.trim().take(32))}"
        }
        if (cluster.equals("devnet", ignoreCase = true)) {
            params += "c=devnet"
        }
        return "$cleanBase/pay?${params.joinToString("&")}"
    }

    fun buildSolanaPayUri(
        recipient: String,
        amountSol: Double?,
        splTokenMint: String? = null,
        referencePubkey: String? = null,
        label: String = "VIGIL Seeker Pay",
        message: String? = null,
    ): String {
        fun urlEnc(s: String): String =
            java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        val sb = StringBuilder("solana:").append(recipient.trim())
        val params = mutableListOf<String>()
        if (amountSol != null && amountSol > 0.0) {
            params += "amount=${String.format(java.util.Locale.US, "%.6f", amountSol).trimEnd('0').trimEnd('.')}"
        }
        if (!splTokenMint.isNullOrBlank() && splTokenMint != "So11111111111111111111111111111111111111112") {
            params += "spl-token=${splTokenMint.trim()}"
        }
        if (!referencePubkey.isNullOrBlank()) {
            params += "reference=${referencePubkey.trim()}"
        }
        if (label.isNotBlank()) {
            params += "label=${urlEnc(label)}"
        }
        if (!message.isNullOrBlank()) {
            params += "message=${urlEnc(message)}"
        }
        if (params.isNotEmpty()) {
            sb.append("?").append(params.joinToString("&"))
        }
        return sb.toString()
    }

    fun parseScannedText(rawInput: String): ScannedPayload {
        val clean = rawInput.trim()
        if (clean.isBlank()) return ScannedPayload.Unknown("")

        if (clean.lowercase().startsWith("solana:")) {
            val withoutScheme = clean.substringAfter(":")
            val recipient = withoutScheme.substringBefore("?").trim()
            val query = withoutScheme.substringAfter("?", "")
            val uri = runCatching { Uri.parse("https://pay.local/?$query") }.getOrNull()
            val amount = uri?.getQueryParameter("amount")?.toDoubleOrNull()
            val label = uri?.getQueryParameter("label")
            val message = uri?.getQueryParameter("message")
            if (BASE58_REGEX.matches(recipient) || recipient.lowercase().endsWith(".skr")) {
                return ScannedPayload.SolanaPayUri(recipient, amount, label, message)
            }
        }

        if (clean.lowercase().endsWith(".skr") && !clean.contains(" ")) {
            return ScannedPayload.SkrDomain(clean.lowercase())
        }

        if (BASE58_REGEX.matches(clean)) {
            return ScannedPayload.SolanaAddress(clean)
        }

        // Only extract embedded address from known Solana DEX / explorer URLs
        val lower = clean.lowercase()
        val isSolanaLink = listOf(
            "geckoterminal.com",
            "solscan.io",
            "birdeye.so",
            "dexscreener.com",
            "jup.ag",
            "pump.fun",
            "raydium.io",
            "explorer.solana.com",
            "solanabeach.io",
            "phantom.app",
        ).any { lower.contains(it) }
        if (isSolanaLink) {
            val match = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}").find(clean)?.value
            if (match != null) {
                return ScannedPayload.SolanaAddress(match)
            }
        }

        return ScannedPayload.Unknown(clean)
    }

    fun generateBitmap(
        content: String,
        sizePx: Int = 560,
        foreground: Int = Color.parseColor("#07080A"),
        background: Int = Color.WHITE,
    ): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix[x, y]) foreground else background
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}
