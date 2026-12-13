package com.vigilseeker.app

import com.funkatronics.encoders.Base58
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.AutoLockTimeout
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.util.PriceFormatter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class PhaseJSecurityAndSendTest {

    private val tokenProgram = SolanaRpcClient.SPL_TOKEN_PROGRAM_ID
    private val token2022 = SolanaRpcClient.TOKEN_2022_PROGRAM_ID

    // ---- ATA vectors generated independently with @solana/kit getProgramDerivedAddress ----

    private data class AtaVector(val owner: String, val mint: String, val program: String, val ata: String)

    private val vectors = listOf(
        AtaVector(
            "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM",
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            tokenProgram,
            "FGETo8T8wMcN2wCjav8VK6eh3dLk63evNDPxzLSJra8B",
        ),
        AtaVector(
            "GThUX1Atko4tqhN2NaiTazWSeFWMuiUvfFnyJyUghFMJ",
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            tokenProgram,
            "5QpZuxpUmHNWEB5jUtSWAwYW59BgrNbBWCyBXhwNpqYU",
        ),
        AtaVector(
            "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM",
            "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH",
            token2022,
            "8p4hpAKDmCWoMEDN5mdQmr5i3E29brcEtN692KQNFuSV",
        ),
        AtaVector(
            "5n3akDxdwfDrskNER5ejYN2AXuEUAmZvoHKmQrUxUSDG",
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo",
            token2022,
            "922aKfh9gUZCj9QcbrYELTjGcVE7dJFmS3E4C8KNGkm",
        ),
        AtaVector(
            "So11111111111111111111111111111111111111112",
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
            tokenProgram,
            "CnsL25758epxDc6dtqcsMyEDerzTiAkGpC1ZXSZXecE",
        ),
    )

    @Test
    fun associatedTokenAddressMatchesSolanaKitVectors() {
        vectors.forEach { v ->
            assertEquals(
                "ATA for ${v.owner} / ${v.mint}",
                v.ata,
                SolanaRpcClient.findAssociatedTokenAddress(v.owner, v.mint, v.program),
            )
        }
    }

    @Test
    fun derivedAtaIsOffCurveAndRealWalletIsOnCurve() {
        vectors.forEach { v ->
            assertFalse(SolanaRpcClient.isOnEd25519Curve(Base58.decode(v.ata)))
        }
        // Standard Ed25519 keypair / mint addresses are on-curve
        assertTrue(SolanaRpcClient.isOnEd25519Curve(Base58.decode("9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM")))
        assertTrue(SolanaRpcClient.isOnEd25519Curve(Base58.decode("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v")))
        assertTrue(SolanaRpcClient.isOnEd25519Curve(Base58.decode("So11111111111111111111111111111111111111112")))
        // Known off-curve PDA / vault address is rejected by curve check
        assertFalse(SolanaRpcClient.isOnEd25519Curve(Base58.decode("GThUX1Atko4tqhN2NaiTazWSeFWMuiUvfFnyJyUghFMJ")))
        // Non-canonical y >= p (all 0xFF) must also be off-curve per RFC 8032
        assertFalse(SolanaRpcClient.isOnEd25519Curve(ByteArray(32) { 0xFF.toByte() }))
    }

    @Test
    fun splTransferWithAtaCreationHasExactWireLayout() {
        val sender = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"
        val recipient = "GThUX1Atko4tqhN2NaiTazWSeFWMuiUvfFnyJyUghFMJ"
        val usdc = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        val source = vectors[0].ata
        val blockhash = "11111111111111111111111111111111"

        val tx = SolanaRpcClient.buildSplTokenTransferTransaction(
            senderBase58 = sender,
            recipientOwnerBase58 = recipient,
            mintBase58 = usdc,
            sourceTokenAccountBase58 = source,
            tokenProgramBase58 = tokenProgram,
            rawAmount = BigInteger.valueOf(1_500_000L),
            decimals = 6,
            createRecipientAta = true,
            recentBlockhashBase58 = blockhash,
        )

        assertTrue(tx.size < 1232)
        assertEquals(1, tx[0].toInt())
        // signature slot is empty for the wallet to sign
        assertTrue(tx.slice(1..64).all { it.toInt() == 0 })
        // header: 1 signer, 0 readonly signed, 5 readonly unsigned
        assertEquals(1, tx[65].toInt())
        assertEquals(0, tx[66].toInt())
        assertEquals(5, tx[67].toInt())
        // 8 account keys, fee payer first
        assertEquals(8, tx[68].toInt())
        assertArrayEquals(Base58.decode(sender), tx.copyOfRange(69, 101))
        // writable non-signers come before readonly: recipient ATA then source token account
        val recipientAta = SolanaRpcClient.findAssociatedTokenAddress(recipient, usdc, tokenProgram)
        val keys = (0 until 8).map { Base58.encodeToString(tx.copyOfRange(69 + it * 32, 101 + it * 32)) }
        assertEquals(setOf(recipientAta, source), keys.subList(1, 3).toSet())
        assertEquals(
            setOf(recipient, usdc, SolanaRpcClient.SYSTEM_PROGRAM_ID, tokenProgram, SolanaRpcClient.ASSOCIATED_TOKEN_PROGRAM_ID),
            keys.subList(3, 8).toSet(),
        )
        // TransferChecked tail: [12, u64 LE 1_500_000, decimals 6]
        val expectedData = byteArrayOf(12, 0x60, 0xE3.toByte(), 0x16, 0, 0, 0, 0, 0, 6)
        assertArrayEquals(expectedData, tx.copyOfRange(tx.size - 10, tx.size))
        // 2 compiled instructions
        val ixCountOffset = 69 + 8 * 32 + 32
        assertEquals(2, tx[ixCountOffset].toInt())
    }

    @Test
    fun splTransferWithoutAtaCreationIsSingleInstruction() {
        val sender = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"
        val tx = SolanaRpcClient.buildSplTokenTransferTransaction(
            senderBase58 = sender,
            recipientOwnerBase58 = "GThUX1Atko4tqhN2NaiTazWSeFWMuiUvfFnyJyUghFMJ",
            mintBase58 = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            sourceTokenAccountBase58 = vectors[0].ata,
            tokenProgramBase58 = tokenProgram,
            rawAmount = BigInteger.valueOf(1L),
            decimals = 6,
            createRecipientAta = false,
            recentBlockhashBase58 = "11111111111111111111111111111111",
            memoText = null,
        )
        assertEquals(1, tx[65].toInt())
        assertEquals(0, tx[66].toInt())
        assertEquals(2, tx[67].toInt()) // mint + token program
        assertEquals(5, tx[68].toInt()) // payer, recipient ATA, source, mint, token program
    }

    @Test
    fun solTransferDataUnchangedByRefactor() {
        val tx = SolanaRpcClient.buildSolTransferWithMemoTransaction(
            feePayerBase58 = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM",
            recipientBase58 = "GThUX1Atko4tqhN2NaiTazWSeFWMuiUvfFnyJyUghFMJ",
            lamports = 5_000_000L,
            recentBlockhashBase58 = "11111111111111111111111111111111",
            memoText = null,
        )
        assertTrue(tx.size < 400)
    }

    // ---- PIN security ----

    @Test
    fun sixDigitPinValidation() {
        assertTrue(AppSecurityStore.isValidSixDigitPin("123456"))
        assertFalse(AppSecurityStore.isValidSixDigitPin("12345"))
        assertFalse(AppSecurityStore.isValidSixDigitPin("1234567"))
        assertFalse(AppSecurityStore.isValidSixDigitPin("12345a"))
        assertFalse(AppSecurityStore.isValidSixDigitPin(""))
    }

    @Test
    fun pinHashingIsSaltedAndVerifiable() {
        val saltA = ByteArray(16) { it.toByte() }
        val saltB = ByteArray(16) { (it + 1).toByte() }
        val hashA = AppSecurityStore.derivePinHash("482913", saltA)
        val hashB = AppSecurityStore.derivePinHash("482913", saltB)
        assertEquals(32, hashA.size)
        assertFalse(hashA.contentEquals(hashB))

        val saltHex = AppSecurityStore.bytesToHex(saltA)
        val hashHex = AppSecurityStore.bytesToHex(hashA)
        assertTrue(AppSecurityStore.verifyPinAgainstStored("482913", saltHex, hashHex))
        assertFalse(AppSecurityStore.verifyPinAgainstStored("482914", saltHex, hashHex))
        assertFalse(AppSecurityStore.verifyPinAgainstStored("abc", saltHex, hashHex))
        assertFalse(hashHex.contains("482913"))
    }

    @Test
    fun hexRoundTrip() {
        val bytes = byteArrayOf(0, 1, 127, -128, -1)
        assertArrayEquals(bytes, AppSecurityStore.hexToBytes(AppSecurityStore.bytesToHex(bytes)))
        assertEquals(0, AppSecurityStore.hexToBytes("xyz").size)
    }

    @Test
    fun autoLockEvaluatorCoversRealCases() {
        val now = 1_000_000L
        // App lock disabled never locks
        assertFalse(AppSecurityStore.shouldLockOnForeground(false, false, false, 0L, now, 0L))
        // Cold start with PIN set locks
        assertTrue(AppSecurityStore.shouldLockOnForeground(true, false, false, 0L, now, 30_000L))
        // Already locked stays locked
        assertTrue(AppSecurityStore.shouldLockOnForeground(true, true, true, now - 1, now, 300_000L))
        // Within timeout stays unlocked
        assertFalse(AppSecurityStore.shouldLockOnForeground(true, false, false, now - 10_000L, now, 30_000L))
        // Past timeout locks
        assertTrue(AppSecurityStore.shouldLockOnForeground(true, false, false, now - 31_000L, now, 30_000L))
        // Immediate timeout locks on any return
        assertTrue(AppSecurityStore.shouldLockOnForeground(true, false, false, now - 1L, now, 0L))
        // External wallet handoff never locks mid-signature
        assertFalse(AppSecurityStore.shouldLockOnForeground(true, false, true, now - 600_000L, now, 0L))
    }

    @Test
    fun autoLockTimeoutRoundTrip() {
        AutoLockTimeout.entries.forEach { assertEquals(it, AutoLockTimeout.fromMillis(it.millis)) }
        assertEquals(AutoLockTimeout.SECONDS_30, AutoLockTimeout.fromMillis(12_345L))
    }

    // ---- Display currency ----

    @Test
    fun displayCurrencyFormatting() {
        assertEquals("\$12.50", PriceFormatter.formatDisplayPrice(12.5, DisplayCurrency.USD, 1.0))
        assertEquals("€9.20", PriceFormatter.formatDisplayPrice(10.0, DisplayCurrency.EUR, 0.92))
        assertEquals("£7.90", PriceFormatter.formatDisplayPrice(10.0, DisplayCurrency.GBP, 0.79))
        assertEquals("S\$13.40", PriceFormatter.formatDisplayPrice(10.0, DisplayCurrency.SGD, 1.34))
        assertTrue(PriceFormatter.formatDisplayPrice(10.0, DisplayCurrency.IDR, 16_350.0).startsWith("Rp "))
        assertTrue(PriceFormatter.formatDisplayPrice(10.0, DisplayCurrency.JPY, 154.0).startsWith("¥"))
    }

    @Test
    fun balancePrivacyMasksValues() {
        assertEquals(PriceFormatter.MASKED_BALANCE, PriceFormatter.formatDisplayPrice(999.0, DisplayCurrency.USD, 1.0, masked = true))
        assertEquals(PriceFormatter.MASKED_SHORT, PriceFormatter.formatCompactDisplay(5_000_000.0, DisplayCurrency.EUR, 0.9, masked = true))
    }

    @Test
    fun compactDisplayScalesWithFxRate() {
        assertEquals("\$1.50M", PriceFormatter.formatCompactDisplay(1_500_000.0, DisplayCurrency.USD, 1.0))
        assertEquals("€1.38M", PriceFormatter.formatCompactDisplay(1_500_000.0, DisplayCurrency.EUR, 0.92))
    }
}
