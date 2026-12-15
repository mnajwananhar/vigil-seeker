package com.vigilseeker.app.nfc

import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference

/**
 * Spec-compliant Android NFC Host Card Emulation (HCE) Type-4 Tag service (NFC Forum T4T v2.0 / ISO 7816-4).
 *
 * Emulates an NFC Forum Type 4 NDEF Tag (AID D2760000850101) carrying the live Solana Pay URI
 * (`solana:<recipient>?amount=...&spl-token=...&reference=...`) whenever Receive QR or Split Bill is open.
 *
 * Core pure-Kotlin state machine (`Type4TagApduEngine`) handles:
 * - SELECT AID `D2760000850101` (with or without trailing Le byte, P2=0x00 or 0x0C)
 * - SELECT CC (`E103`) and SELECT NDEF (`E104`) accepting BOTH P2=0x0C (no FCI) and P2=0x00 (Pixel/Samsung/iOS CoreNFC)
 * - Short-length READ BINARY where Le=0x00 correctly maps to 256 bytes per ISO 7816-4
 * - Extended-length READ BINARY (`00 B0 P1 P2 00 LeHi LeLo`) for large readers
 * - Spec-compliant NDEF Well-Known URI Record (both Short Record SR < 255B and Long Record >= 255B)
 * - Delivery callback when the reader reads the final byte of the NDEF file
 */
class SolanaPayNfcService : HostApduService() {

    private val engine = Type4TagApduEngine(
        uriProvider = { activePayUri.get() },
        onNdefReadComplete = { deliveredUri ->
            onNdefDeliveredListener.get()?.invoke(deliveredUri)
        },
    )

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray =
        engine.processCommandApdu(commandApdu)

    override fun onDeactivated(reason: Int) {
        engine.reset()
    }

    companion object {
        private val activePayUri = AtomicReference<String?>(null)
        private val onNdefDeliveredListener = AtomicReference<((String) -> Unit)?>(null)

        fun setActiveSolanaPayUri(uri: String?) {
            activePayUri.set(uri?.trim()?.takeIf { it.isNotEmpty() })
        }

        fun getActiveSolanaPayUri(): String? = activePayUri.get()

        fun setOnNdefDeliveredListener(listener: ((String) -> Unit)?) {
            onNdefDeliveredListener.set(listener)
        }
    }
}

/**
 * Pure, framework-independent ISO 7816-4 / NFC Forum Type 4 Tag v2.0 APDU state machine.
 * Runs identically in JVM unit tests and on Android HCE hardware with zero mocking.
 */
class Type4TagApduEngine(
    private val uriProvider: () -> String?,
    private val onNdefReadComplete: ((String) -> Unit)? = null,
) {
    private var appSelected: Boolean = false
    private var selectedFile: ByteArray? = null
    private var selectedFileIsNdef: Boolean = false
    private var activeNdefUriSnapshot: String? = null
    private var deliveredCallbackFired: Boolean = false

    fun reset() {
        appSelected = false
        selectedFile = null
        selectedFileIsNdef = false
        activeNdefUriSnapshot = null
        deliveredCallbackFired = false
    }

    fun processCommandApdu(commandApdu: ByteArray?): ByteArray {
        if (commandApdu == null || commandApdu.size < 4) return SW_WRONG_LENGTH

        val cla = commandApdu[0].toInt() and 0xFF
        val ins = commandApdu[1].toInt() and 0xFF
        val p1 = commandApdu[2].toInt() and 0xFF
        val p2 = commandApdu[3].toInt() and 0xFF

        if (cla != 0x00) return SW_CLA_NOT_SUPPORTED

        // 1. SELECT (INS = 0xA4)
        if (ins == 0xA4) {
            if (commandApdu.size < 5) return SW_WRONG_LENGTH
            val lc = commandApdu[4].toInt() and 0xFF
            if (commandApdu.size < 5 + lc) return SW_WRONG_LENGTH
            val data = commandApdu.copyOfRange(5, 5 + lc)

            // 1a. SELECT by DF Name (P1 = 0x04): NDEF Tag Application AID D2760000850101
            if (p1 == 0x04 && (p2 == 0x00 || p2 == 0x0C)) {
                // Critical phone-to-phone HCE fix: if VIGIL is NOT actively presenting a Receive QR / Split Bill
                // payment request, immediately reject AID selection (6A82) so an idle/payer phone never hijacks
                // the RF link as a dummy Type-4 Tag when tapping another VIGIL phone back-to-back.
                if (uriProvider().isNullOrBlank()) {
                    reset()
                    return SW_FILE_NOT_FOUND
                }
                return if (data.contentEquals(NDEF_APP_AID)) {
                    appSelected = true
                    selectedFile = null
                    selectedFileIsNdef = false
                    activeNdefUriSnapshot = null
                    deliveredCallbackFired = false
                    SW_OK
                } else {
                    SW_FILE_NOT_FOUND
                }
            }

            // 1b. SELECT Elementary File by ID (P1 = 0x00, P2 = 0x0C or 0x00)
            if (p1 == 0x00 && (p2 == 0x0C || p2 == 0x00) && lc == 2) {
                if (!appSelected) return SW_CONDITIONS_NOT_SATISFIED
                val fid = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                return when (fid) {
                    FID_CC -> {
                        selectedFile = CC_FILE
                        selectedFileIsNdef = false
                        activeNdefUriSnapshot = null
                        SW_OK
                    }
                    FID_NDEF -> {
                        val uri = uriProvider()?.trim()
                        if (uri.isNullOrEmpty()) {
                            selectedFile = null
                            selectedFileIsNdef = false
                            activeNdefUriSnapshot = null
                            SW_FILE_NOT_FOUND
                        } else {
                            val ndefMsg = encodeNdefUriMessage(uri)
                            if (ndefMsg.size + 2 > MAX_NDEF_FILE_BYTES) {
                                selectedFile = null
                                selectedFileIsNdef = false
                                return SW_FILE_NOT_FOUND
                            }
                            val file = ByteArray(2 + ndefMsg.size)
                            file[0] = ((ndefMsg.size ushr 8) and 0xFF).toByte()
                            file[1] = (ndefMsg.size and 0xFF).toByte()
                            System.arraycopy(ndefMsg, 0, file, 2, ndefMsg.size)
                            selectedFile = file
                            selectedFileIsNdef = true
                            activeNdefUriSnapshot = uri
                            deliveredCallbackFired = false
                            SW_OK
                        }
                    }
                    else -> SW_FILE_NOT_FOUND
                }
            }

            return SW_INCORRECT_P1_P2
        }

        // 2. READ BINARY (INS = 0xB0)
        if (ins == 0xB0) {
            val file = selectedFile ?: return SW_FILE_NOT_FOUND
            val offset = (p1 shl 8) or p2
            if (offset < 0 || offset > file.size) return SW_WRONG_OFFSET

            // Parse ISO 7816-4 short or extended Le
            val le: Int = when {
                commandApdu.size == 5 -> {
                    val b = commandApdu[4].toInt() and 0xFF
                    if (b == 0) 256 else b // ISO 7816-4: short Le = 0x00 means 256 bytes!
                }
                commandApdu.size == 7 && commandApdu[4] == 0x00.toByte() -> {
                    val ext = ((commandApdu[5].toInt() and 0xFF) shl 8) or (commandApdu[6].toInt() and 0xFF)
                    if (ext == 0) 65_536 else ext
                }
                commandApdu.size == 4 -> {
                    (file.size - offset).coerceAtMost(255)
                }
                else -> return SW_WRONG_LENGTH
            }

            val remaining = file.size - offset
            val count = minOf(le, remaining)
            val out = ByteArray(count + 2)
            if (count > 0) {
                System.arraycopy(file, offset, out, 0, count)
            }
            out[count] = 0x90.toByte()
            out[count + 1] = 0x00.toByte()

            // Fire delivery callback once the reader has fetched up to the end of the NDEF payload
            if (selectedFileIsNdef && !deliveredCallbackFired && file.size > 2 && offset + count >= file.size) {
                deliveredCallbackFired = true
                activeNdefUriSnapshot?.let { delivered -> onNdefReadComplete?.invoke(delivered) }
            }
            return out
        }

        // 3. UPDATE BINARY (INS = 0xD6) -> Explicitly reject writes (read-only payment tag!)
        if (ins == 0xD6) return SW_SECURITY_STATUS_NOT_SATISFIED

        return SW_INS_NOT_SUPPORTED
    }

    companion object {
        const val FID_CC = 0xE103
        const val FID_NDEF = 0xE104
        const val MAX_NDEF_FILE_BYTES = 2048

        val NDEF_APP_AID = byteArrayOf(
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
        )

        val SW_OK = byteArrayOf(0x90.toByte(), 0x00.toByte())
        val SW_WRONG_LENGTH = byteArrayOf(0x67.toByte(), 0x00.toByte())
        val SW_SECURITY_STATUS_NOT_SATISFIED = byteArrayOf(0x69.toByte(), 0x82.toByte())
        val SW_CONDITIONS_NOT_SATISFIED = byteArrayOf(0x69.toByte(), 0x85.toByte())
        val SW_FILE_NOT_FOUND = byteArrayOf(0x6A.toByte(), 0x82.toByte())
        val SW_INCORRECT_P1_P2 = byteArrayOf(0x6A.toByte(), 0x86.toByte())
        val SW_WRONG_OFFSET = byteArrayOf(0x6B.toByte(), 0x00.toByte())
        val SW_INS_NOT_SUPPORTED = byteArrayOf(0x6D.toByte(), 0x00.toByte())
        val SW_CLA_NOT_SUPPORTED = byteArrayOf(0x6E.toByte(), 0x00.toByte())

        // NFC Forum Type 4 Tag v2.0 Capability Container (read-only 2048-byte NDEF file E104, MLe = 255B)
        val CC_FILE = byteArrayOf(
            0x00, 0x0F,          // CCLEN = 15 bytes
            0x20,                // Mapping Version 2.0
            0x00, 0xFF.toByte(), // MLe = 255 bytes max read per APDU
            0x00, 0x34,          // MLc = 52 bytes max write
            0x04, 0x06,          // NDEF File Control TLV (T=04, L=06)
            0xE1.toByte(), 0x04, // File ID E104
            0x08, 0x00,          // Max NDEF size = 2048 bytes
            0x00,                // Read access: granted without security
            0xFF.toByte(),       // Write access: permanently read-only
        )

        // NFC Forum URI Record Type Definition (RTD-URI) standard abbreviation table
        private val URI_PREFIX_TABLE: List<Pair<Byte, String>> = listOf(
            0x01.toByte() to "http://www.",
            0x02.toByte() to "https://www.",
            0x03.toByte() to "http://",
            0x04.toByte() to "https://",
        )

        /**
         * Encodes a URI into a standard NFC Forum NDEF Message containing one Well-Known URI Record ('U').
         * Supports both Short Record (SR=1, payload <= 255B) and Normal Record (SR=0, payload > 255B).
         */
        fun encodeNdefUriMessage(uri: String): ByteArray {
            var prefixCode: Byte = 0x00
            var remainder = uri
            for ((code, prefix) in URI_PREFIX_TABLE) {
                if (uri.startsWith(prefix)) {
                    prefixCode = code
                    remainder = uri.substring(prefix.length)
                    break
                }
            }
            val utf8 = remainder.toByteArray(StandardCharsets.UTF_8)
            val payloadLen = 1 + utf8.size
            val isShort = payloadLen <= 0xFF
            // Header: MB=1 (0x80) | ME=1 (0x40) | CF=0 | SR (0x10 if short) | IL=0 | TNF=0x01 (Well-Known)
            val header: Byte = (if (isShort) 0xD1 else 0xC1).toByte()

            return if (isShort) {
                val out = ByteArray(4 + payloadLen)
                out[0] = header
                out[1] = 0x01 // TYPE_LENGTH = 1 ("U")
                out[2] = payloadLen.toByte()
                out[3] = 0x55 // 'U'
                out[4] = prefixCode
                System.arraycopy(utf8, 0, out, 5, utf8.size)
                out
            } else {
                val out = ByteArray(7 + payloadLen)
                out[0] = header
                out[1] = 0x01 // TYPE_LENGTH = 1 ("U")
                out[2] = ((payloadLen ushr 24) and 0xFF).toByte()
                out[3] = ((payloadLen ushr 16) and 0xFF).toByte()
                out[4] = ((payloadLen ushr 8) and 0xFF).toByte()
                out[5] = (payloadLen and 0xFF).toByte()
                out[6] = 0x55 // 'U'
                out[7] = prefixCode
                System.arraycopy(utf8, 0, out, 8, utf8.size)
                out
            }
        }

        /**
         * Decodes a standard NFC Forum Well-Known URI NDEF message back to the exact URI string.
         */
        fun decodeNdefUriMessage(ndefBytes: ByteArray): String? {
            if (ndefBytes.size < 5) return null
            val header = ndefBytes[0].toInt() and 0xFF
            val tnf = header and 0x07
            if (tnf != 0x01) return null
            val isShort = (header and 0x10) != 0
            val hasId = (header and 0x08) != 0
            val typeLen = ndefBytes[1].toInt() and 0xFF
            var cursor = 2
            val payloadLen: Int = if (isShort) {
                if (ndefBytes.size <= cursor) return null
                ndefBytes[cursor++].toInt() and 0xFF
            } else {
                if (ndefBytes.size < cursor + 4) return null
                val len = ((ndefBytes[cursor].toInt() and 0xFF) shl 24) or
                    ((ndefBytes[cursor + 1].toInt() and 0xFF) shl 16) or
                    ((ndefBytes[cursor + 2].toInt() and 0xFF) shl 8) or
                    (ndefBytes[cursor + 3].toInt() and 0xFF)
                cursor += 4
                len
            }
            val idLen = if (hasId) {
                if (ndefBytes.size <= cursor) return null
                ndefBytes[cursor++].toInt() and 0xFF
            } else {
                0
            }
            if (typeLen != 1 || ndefBytes.size < cursor + typeLen + idLen + payloadLen || payloadLen < 1) {
                return null
            }
            val typeByte = ndefBytes[cursor]
            if (typeByte != 0x55.toByte()) return null // Must be 'U'
            cursor += typeLen + idLen
            val prefixCode = ndefBytes[cursor++]
            val prefix = URI_PREFIX_TABLE.firstOrNull { it.first == prefixCode }?.second.orEmpty()
            val body = String(ndefBytes, cursor, payloadLen - 1, StandardCharsets.UTF_8)
            return prefix + body
        }

        private val APDU_SELECT_NDEF_APP = byteArrayOf(
            0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
            0x00,
        )
        private val APDU_SELECT_CC = byteArrayOf(
            0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x03,
        )
        private val APDU_READ_CC = byteArrayOf(
            0x00, 0xB0.toByte(), 0x00, 0x00, 0x0F,
        )
        private val APDU_READ_NLEN = byteArrayOf(
            0x00, 0xB0.toByte(), 0x00, 0x00, 0x02,
        )

        private fun isSwOk(resp: ByteArray): Boolean =
            resp.size >= 2 &&
                (resp[resp.size - 2].toInt() and 0xFF) == 0x90 &&
                (resp[resp.size - 1].toInt() and 0xFF) == 0x00

        /**
         * Pure ISO 7816-4 / NFC Forum Type 4 Tag reader client used over Android `IsoDep.transceive`
         * whenever `NfcAdapter.enableReaderMode` discovers another phone emulating an HCE Type-4 Tag
         * (where Android's built-in `Ndef.get(tag)` often returns null across OEMs).
         */
        fun readNdefUriOverIsoDep(transceive: (ByteArray) -> ByteArray): String? {
            if (!isSwOk(transceive(APDU_SELECT_NDEF_APP))) return null

            // Default to standard NDEF file E104 & safe 200B read chunk, refined by CC if readable
            var ndefFidHi: Byte = 0xE1.toByte()
            var ndefFidLo: Byte = 0x04
            var maxReadChunk = 200

            if (isSwOk(transceive(APDU_SELECT_CC))) {
                val ccResp = transceive(APDU_READ_CC)
                if (isSwOk(ccResp) && ccResp.size >= 17) {
                    val mle = ((ccResp[3].toInt() and 0xFF) shl 8) or (ccResp[4].toInt() and 0xFF)
                    if (mle in 15..255) maxReadChunk = mle
                    if (ccResp[7] == 0x04.toByte() && ccResp[8] == 0x06.toByte()) {
                        ndefFidHi = ccResp[9]
                        ndefFidLo = ccResp[10]
                    }
                }
            }

            val selectNdef = byteArrayOf(
                0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, ndefFidHi, ndefFidLo,
            )
            if (!isSwOk(transceive(selectNdef))) return null

            val nlenResp = transceive(APDU_READ_NLEN)
            if (!isSwOk(nlenResp) || nlenResp.size < 4) return null
            val nlen = ((nlenResp[0].toInt() and 0xFF) shl 8) or (nlenResp[1].toInt() and 0xFF)
            if (nlen <= 0 || nlen > MAX_NDEF_FILE_BYTES) return null

            val ndefBytes = ByteArray(nlen)
            var readSoFar = 0
            while (readSoFar < nlen) {
                val offset = 2 + readSoFar
                val chunkReq = minOf(maxReadChunk, nlen - readSoFar).coerceIn(1, 255)
                val readCmd = byteArrayOf(
                    0x00,
                    0xB0.toByte(),
                    ((offset ushr 8) and 0xFF).toByte(),
                    (offset and 0xFF).toByte(),
                    chunkReq.toByte(),
                )
                val chunkResp = transceive(readCmd)
                if (!isSwOk(chunkResp) || chunkResp.size <= 2) return null
                val dataLen = chunkResp.size - 2
                val copyLen = minOf(dataLen, nlen - readSoFar)
                System.arraycopy(chunkResp, 0, ndefBytes, readSoFar, copyLen)
                readSoFar += copyLen
            }
            return decodeNdefUriMessage(ndefBytes)
        }
    }
}
