package com.vigilseeker.app

import com.vigilseeker.app.nfc.Type4TagApduEngine
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SolanaInputParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hardware-free, byte-exact NFC Forum Type 4 Tag (ISO 7816-4) reader simulator driving
 * VIGIL's actual Type4TagApduEngine across Android (libnfc-nci), Samsung/Xiaomi/iOS CoreNFC,
 * extended APDU, long-record (>255B), HTTPS RTD-URI, and read-only tamper rejection scenarios.
 */
class SolanaPayNfcProtocolTest {

    private val recipient = "C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB"
    private val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    private val referenceKey = "DN2ukrDjXuypAU3QB8QrQDnvk12J2nqv69esDSAtniNq"

    private fun assertSwOk(resp: ByteArray): ByteArray {
        assertTrue("APDU response too short (${resp.size})", resp.size >= 2)
        val sw1 = resp[resp.size - 2].toInt() and 0xFF
        val sw2 = resp[resp.size - 1].toInt() and 0xFF
        assertEquals("Expected SW 9000, got %02X%02X".format(sw1, sw2), 0x9000, (sw1 shl 8) or sw2)
        return resp.copyOfRange(0, resp.size - 2)
    }

    /**
     * Simulates a real NFC Forum Type 4 Tag Reader performing the full handshake:
     * SELECT AID -> SELECT CC -> READ CC -> parse MLe & NDEF FID -> SELECT NDEF -> READ NLEN -> chunked READ NDEF.
     */
    private fun simulateFullType4ReaderRead(
        engine: Type4TagApduEngine,
        selectP2: Int = 0x0C,
        useZeroLeFor256: Boolean = false,
        includeTrailingLeOnSelect: Boolean = true,
        overrideChunkSize: Int? = null,
    ): String {
        // 1. SELECT NDEF Tag Application AID D2760000850101
        val selAid = if (includeTrailingLeOnSelect) {
            byteArrayOf(
                0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
                0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
                0x00,
            )
        } else {
            byteArrayOf(
                0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
                0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
            )
        }
        assertSwOk(engine.processCommandApdu(selAid))

        // 2. SELECT Capability Container (E103)
        val selCc = byteArrayOf(
            0x00, 0xA4.toByte(), 0x00, selectP2.toByte(), 0x02, 0xE1.toByte(), 0x03,
        )
        assertSwOk(engine.processCommandApdu(selCc))

        // 3. READ BINARY Capability Container
        val ccLe: Byte = if (useZeroLeFor256) 0x00 else 0x0F
        val ccBytes = assertSwOk(engine.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x00, ccLe)))
        assertEquals(15, ccBytes.size)
        val mle = ((ccBytes[3].toInt() and 0xFF) shl 8) or (ccBytes[4].toInt() and 0xFF)
        val ndefFidHi = ccBytes[9]
        val ndefFidLo = ccBytes[10]
        assertEquals(0xE1.toByte(), ndefFidHi)
        assertEquals(0x04.toByte(), ndefFidLo)
        assertTrue("MLe must be >= 15", mle >= 15)

        // 4. SELECT NDEF File (E104)
        val selNdef = byteArrayOf(
            0x00, 0xA4.toByte(), 0x00, selectP2.toByte(), 0x02, ndefFidHi, ndefFidLo,
        )
        assertSwOk(engine.processCommandApdu(selNdef))

        // 5. READ NLEN (2-byte big-endian length prefix)
        val nlenBytes = assertSwOk(engine.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x00, 0x02)))
        assertEquals(2, nlenBytes.size)
        val nlen = ((nlenBytes[0].toInt() and 0xFF) shl 8) or (nlenBytes[1].toInt() and 0xFF)
        assertTrue("NLEN must be positive", nlen > 0)

        // 6. READ NDEF Payload (single or multi-chunk, supporting Le=0x00=256!)
        val ndefPayload = ByteArray(nlen)
        var readSoFar = 0
        val maxChunk = overrideChunkSize ?: mle.coerceAtMost(255)
        while (readSoFar < nlen) {
            val offset = 2 + readSoFar
            val remaining = nlen - readSoFar
            val reqByte: Byte = if (useZeroLeFor256 && remaining <= 256) {
                0x00 // ISO 7816-4 short Le=0x00 -> read up to 256 bytes
            } else {
                minOf(maxChunk, remaining).toByte()
            }
            val chunk = assertSwOk(
                engine.processCommandApdu(
                    byteArrayOf(
                        0x00,
                        0xB0.toByte(),
                        ((offset ushr 8) and 0xFF).toByte(),
                        (offset and 0xFF).toByte(),
                        reqByte,
                    ),
                ),
            )
            assertTrue("Reader received 0 bytes before NLEN reached!", chunk.isNotEmpty())
            System.arraycopy(chunk, 0, ndefPayload, readSoFar, chunk.size)
            readSoFar += chunk.size
        }

        val decoded = Type4TagApduEngine.decodeNdefUriMessage(ndefPayload)
        assertNotNull("Decoded NDEF URI must not be null", decoded)
        return decoded!!
    }

    @Test
    fun nfcType4_androidPixelSeekerProfile_splitBillUsdcRoundTripsBitForBit() {
        val splitUri = QrCodeGenerator.buildSolanaPayUri(
            recipient = recipient,
            amountSol = 1.81,
            splTokenMint = usdcMint,
            referencePubkey = referenceKey,
            label = "Dinner",
            message = "Dinner (Friend 1)",
        )
        var deliveredUri: String? = null
        val engine = Type4TagApduEngine(
            uriProvider = { splitUri },
            onNdefReadComplete = { deliveredUri = it },
        )

        // Simulate chunked 59-byte Android libnfc-nci reader (P2=0x0C, trailing Le on SELECT AID)
        val receivedUri = simulateFullType4ReaderRead(
            engine = engine,
            selectP2 = 0x0C,
            useZeroLeFor256 = false,
            includeTrailingLeOnSelect = true,
            overrideChunkSize = 59,
        )
        assertEquals(splitUri, receivedUri)
        assertEquals(splitUri, deliveredUri)

        // Now pass the EXACT NFC-transmitted URI through Phone B's SolanaInputParser!
        val parsed = SolanaInputParser.parse(receivedUri) as? ParsedSolanaTarget.SolanaPayUri
        assertNotNull(parsed)
        assertEquals(recipient, parsed!!.recipient)
        assertEquals(1.81, parsed.amountSol!!, 0.0001)
        assertEquals(usdcMint, parsed.splToken)
        assertEquals(referenceKey, parsed.reference)
        assertEquals("Dinner", parsed.label)
        assertEquals("Dinner (Friend 1)", parsed.memo)
    }

    @Test
    fun nfcType4_samsungXiaomiIosProfile_p2ZeroAndLeZero256WorksCleanly() {
        val payUri = QrCodeGenerator.buildSolanaPayUri(
            recipient = recipient,
            amountSol = 0.25,
            label = "VIGIL Seeker Pay",
        )
        val engine = Type4TagApduEngine(uriProvider = { payUri })

        // Previously BOTH P2=0x00 and Le=0x00 failed catastrophically on real phones!
        val receivedUri = simulateFullType4ReaderRead(
            engine = engine,
            selectP2 = 0x00,
            useZeroLeFor256 = true,
            includeTrailingLeOnSelect = false,
        )
        assertEquals(payUri, receivedUri)
    }

    @Test
    fun nfcType4_longUriOver260Bytes_andHttpsPrefixCompression_andExtendedReadBinary() {
        val longMemo = "Split bill table 14 with extra long restaurant receipt details " + "X".repeat(160)
        val longUri = "https://vigil.dejanmna.my.id/pay?to=$recipient&a=12.50&t=USDC&ref=$referenceKey&l=Dinner&m=${java.net.URLEncoder.encode(longMemo, "UTF-8")}"
        assertTrue("Test URI must exceed 255 bytes to test NDEF SR=0 Long Record", longUri.length > 260)

        val engine = Type4TagApduEngine(uriProvider = { longUri })
        val receivedUri = simulateFullType4ReaderRead(
            engine = engine,
            selectP2 = 0x0C,
            useZeroLeFor256 = false,
            overrideChunkSize = 128,
        )
        assertEquals(longUri, receivedUri)

        // Also test ISO 7816-4 extended-length READ BINARY (00 B0 00 00 00 02 00 -> read 512 bytes in one shot)
        val extResp = assertSwOk(
            engine.processCommandApdu(
                byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x00, 0x00, 0x02, 0x00),
            ),
        )
        val nlen = ((extResp[0].toInt() and 0xFF) shl 8) or (extResp[1].toInt() and 0xFF)
        assertEquals(longUri, Type4TagApduEngine.decodeNdefUriMessage(extResp.copyOfRange(2, 2 + nlen)))
    }

    @Test
    fun nfcType4_readOnlyProtection_inactiveUri_andResetBehavior() {
        var currentUri: String? = null
        val engine = Type4TagApduEngine(uriProvider = { currentUri })
        val selectAidApdu = byteArrayOf(
            0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
        )

        // When Receive screen is closed (currentUri == null), SELECT AID MUST reject immediately (6A82)
        // so an idle/payer phone never hijacks phone-to-phone HCE negotiation.
        assertArrayEquals(
            Type4TagApduEngine.SW_FILE_NOT_FOUND,
            engine.processCommandApdu(selectAidApdu),
        )

        // Activate URI -> SELECT AID succeeds; if URI is cleared before SELECT E104, E104 also rejects (6A82)
        currentUri = "solana:$recipient?amount=0.1"
        assertSwOk(engine.processCommandApdu(selectAidApdu))
        currentUri = null
        assertArrayEquals(
            Type4TagApduEngine.SW_FILE_NOT_FOUND,
            engine.processCommandApdu(byteArrayOf(0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x04)),
        )

        // Re-activate URI and verify attacker cannot overwrite payment address via UPDATE BINARY (00 D6)
        currentUri = "solana:$recipient?amount=0.1"
        assertSwOk(engine.processCommandApdu(byteArrayOf(0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x04)))
        assertArrayEquals(
            Type4TagApduEngine.SW_SECURITY_STATUS_NOT_SATISFIED,
            engine.processCommandApdu(byteArrayOf(0x00, 0xD6.toByte(), 0x00, 0x00, 0x02, 0x00, 0x00)),
        )

        // Out-of-bounds offset returns 6B00
        assertArrayEquals(
            Type4TagApduEngine.SW_WRONG_OFFSET,
            engine.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x7F, 0xFF.toByte(), 0x02)),
        )

        // Reset clears selected file so READ BINARY fails cleanly until re-selected
        engine.reset()
        assertArrayEquals(
            Type4TagApduEngine.SW_FILE_NOT_FOUND,
            engine.processCommandApdu(byteArrayOf(0x00, 0xB0.toByte(), 0x00, 0x00, 0x02)),
        )
    }

    @Test
    fun nfcType4_phoneToPhoneIsoDepReaderMatchesHceEngineBitForBit() {
        val longSplitUri = QrCodeGenerator.buildSolanaPayUri(
            recipient = recipient,
            amountSol = 4.25,
            splTokenMint = usdcMint,
            referencePubkey = referenceKey,
            label = "VIGIL Table 7",
            message = "Split bill dinner with 4 friends - " + "A".repeat(140),
        )
        assertTrue(longSplitUri.length > 260)
        var receiverNotifiedUri: String? = null
        val receiverHce = Type4TagApduEngine(
            uriProvider = { longSplitUri },
            onNdefReadComplete = { receiverNotifiedUri = it },
        )

        // Drive MainActivity's exact IsoDep reader client directly against SolanaPayNfcService's HCE engine!
        val payerReadUri = Type4TagApduEngine.readNdefUriOverIsoDep { cmd ->
            receiverHce.processCommandApdu(cmd)
        }
        assertEquals(longSplitUri, payerReadUri)
        assertEquals(longSplitUri, receiverNotifiedUri)
    }
}
