package com.vigilseeker.app.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import java.util.concurrent.atomic.AtomicReference

/**
 * Genuine Android NFC Host Card Emulation (HCE) Type-4 Tag service.
 * Emulates an NFC Forum Type 4 NDEF Tag (AID D2760000850101) carrying the live
 * `solana:<recipient>?amount=<sol>&label=...` payment URI whenever Receive QR is open.
 * Any Android/Seeker phone tapping the back of the device receives the standard NDEF URI
 * and wakes VIGIL (or any Solana Pay compatible wallet) via NDEF_DISCOVERED.
 */
class SolanaPayNfcService : HostApduService() {

    private var selectedFile: ByteArray? = null

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        if (commandApdu == null || commandApdu.size < 4) return SW_UNKNOWN

        // 1. SELECT NDEF Tag Application (AID D2760000850101)
        if (matchesPrefix(commandApdu, CMD_SELECT_AID)) {
            selectedFile = null
            return SW_OK
        }

        // 2. SELECT Capability Container (E103)
        if (matchesPrefix(commandApdu, CMD_SELECT_CC)) {
            selectedFile = CC_FILE
            return SW_OK
        }

        // 3. SELECT NDEF File (E104)
        if (matchesPrefix(commandApdu, CMD_SELECT_NDEF)) {
            val uri = activePayUri.get()
            if (uri.isNullOrBlank()) {
                selectedFile = null
                return SW_FILE_NOT_FOUND
            }
            val ndefBytes = NdefMessage(arrayOf(NdefRecord.createUri(uri))).toByteArray()
            val file = ByteArray(2 + ndefBytes.size)
            file[0] = ((ndefBytes.size shr 8) and 0xFF).toByte()
            file[1] = (ndefBytes.size and 0xFF).toByte()
            System.arraycopy(ndefBytes, 0, file, 2, ndefBytes.size)
            selectedFile = file
            return SW_OK
        }

        // 4. READ BINARY (00 B0 P1 P2 Le)
        if (commandApdu[0] == 0x00.toByte() && commandApdu[1] == 0xB0.toByte() && commandApdu.size >= 5) {
            val file = selectedFile ?: return SW_FILE_NOT_FOUND
            val offset = ((commandApdu[2].toInt() and 0xFF) shl 8) or (commandApdu[3].toInt() and 0xFF)
            val le = commandApdu[4].toInt() and 0xFF
            if (offset > file.size) return SW_WRONG_OFFSET
            val count = minOf(le, file.size - offset)
            val out = ByteArray(count + 2)
            System.arraycopy(file, offset, out, 0, count)
            out[count] = 0x90.toByte()
            out[count + 1] = 0x00.toByte()
            return out
        }

        return SW_UNKNOWN
    }

    override fun onDeactivated(reason: Int) {
        selectedFile = null
    }

    private fun matchesPrefix(apdu: ByteArray, prefix: ByteArray): Boolean {
        if (apdu.size < prefix.size) return false
        for (i in prefix.indices) {
            if (apdu[i] != prefix[i]) return false
        }
        return true
    }

    companion object {
        private val activePayUri = AtomicReference<String?>(null)

        fun setActiveSolanaPayUri(uri: String?) {
            activePayUri.set(uri)
        }

        private val SW_OK = byteArrayOf(0x90.toByte(), 0x00.toByte())
        private val SW_FILE_NOT_FOUND = byteArrayOf(0x6A.toByte(), 0x82.toByte())
        private val SW_WRONG_OFFSET = byteArrayOf(0x6B.toByte(), 0x00.toByte())
        private val SW_UNKNOWN = byteArrayOf(0x6F.toByte(), 0x00.toByte())

        private val CMD_SELECT_AID = byteArrayOf(
            0x00, 0xA4.toByte(), 0x04, 0x00, 0x07,
            0xD2.toByte(), 0x76, 0x00, 0x00, 0x85.toByte(), 0x01, 0x01,
        )
        private val CMD_SELECT_CC = byteArrayOf(
            0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x03,
        )
        private val CMD_SELECT_NDEF = byteArrayOf(
            0x00, 0xA4.toByte(), 0x00, 0x0C, 0x02, 0xE1.toByte(), 0x04,
        )

        // NFC Forum Type 4 Tag v2.0 Capability Container (read-only 1024-byte NDEF file E104)
        private val CC_FILE = byteArrayOf(
            0x00, 0x0F, // CCLEN = 15 bytes
            0x20,       // Mapping version 2.0
            0x00, 0x3B, // MLe = 59 bytes max read
            0x00, 0x34, // MLc = 52 bytes max write
            0x04, 0x06, // NDEF File Control TLV (T=04, L=06)
            0xE1.toByte(), 0x04, // File ID E104
            0x04, 0x00, // Max NDEF size = 1024 bytes
            0x00,       // Read access: granted without security
            0xFF.toByte(), // Write access: read-only
        )
    }
}
