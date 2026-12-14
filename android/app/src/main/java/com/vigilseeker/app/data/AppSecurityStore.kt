package com.vigilseeker.app.data

import android.content.Context
import android.os.SystemClock
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Production consumer security & app-wide personalization store for VIGIL:
 * - Salted PBKDF2-HMAC-SHA256 6-digit PIN authentication (zero plaintext PIN storage)
 * - 5-attempt 30-second brute-force lockout persisted across process restarts
 * - Biometric unlock preference, Auto-Lock timeout, Transaction Auth Gate, FLAG_SECURE recents shield
 * - Balance privacy mask (`••••••`), global Display Currency (`USD / IDR / EUR / SGD / JPY / GBP`),
 *   Haptic feedback toggle, and First-Run Onboarding state.
 */
class AppSecurityStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    sealed interface PinVerifyResult {
        data object Success : PinVerifyResult
        data class InvalidPin(val attemptsRemaining: Int) : PinVerifyResult
        data class LockedOut(val remainingMs: Long) : PinVerifyResult
    }

    fun isPinEnabled(): Boolean =
        !prefs.getString(KEY_PIN_HASH_HEX, null).isNullOrBlank() &&
            !prefs.getString(KEY_PIN_SALT_HEX, null).isNullOrBlank()

    fun setPin(newPin: String) {
        require(isValidSixDigitPin(newPin)) { "PIN must be exactly 6 digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derivePinHash(newPin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT_HEX, bytesToHex(salt))
            .putString(KEY_PIN_HASH_HEX, bytesToHex(hash))
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putInt(KEY_LOCKOUT_STRIKES, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED_MS, 0L)
            .commit()
    }

    fun clearPinAndLock() {
        prefs.edit()
            .remove(KEY_PIN_SALT_HEX)
            .remove(KEY_PIN_HASH_HEX)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putInt(KEY_LOCKOUT_STRIKES, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED_MS, 0L)
            .commit()
    }

    fun getLockoutRemainingMs(
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = safeElapsedRealtime(),
    ): Long {
        val untilEpoch = prefs.getLong(KEY_LOCKOUT_UNTIL_MS, 0L)
        val untilElapsed = prefs.getLong(KEY_LOCKOUT_UNTIL_ELAPSED_MS, 0L)
        val maxTier = lockoutDurationForStrike(prefs.getInt(KEY_LOCKOUT_STRIKES, 0).coerceAtLeast(1))
        val epochRem = if (untilEpoch > 0L) (untilEpoch - nowMs).coerceIn(0L, maxTier) else 0L
        // Monotonic check survives system clock tampering (moving clock forward in Android Settings).
        // After a real reboot (elapsedRealtime resets smaller than saved target), untilElapsed - elapsed could
        // exceed maxTier, so only trust monotonic when it is within the valid cooldown window.
        val monotonicRem = if (untilElapsed > 0L && untilElapsed > elapsedRealtimeMs) {
            val diff = untilElapsed - elapsedRealtimeMs
            if (diff <= maxTier + 1_000L) diff else 0L
        } else {
            0L
        }
        return maxOf(epochRem, monotonicRem)
    }

    fun resetLockoutOnBiometricSuccess() {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putInt(KEY_LOCKOUT_STRIKES, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .putLong(KEY_LOCKOUT_UNTIL_ELAPSED_MS, 0L)
            .commit()
    }

    fun verifyPin(
        candidatePin: String,
        nowMs: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = safeElapsedRealtime(),
    ): PinVerifyResult {
        val remainingLock = getLockoutRemainingMs(nowMs, elapsedRealtimeMs)
        if (remainingLock > 0L) {
            return PinVerifyResult.LockedOut(remainingLock)
        }
        val saltHex = prefs.getString(KEY_PIN_SALT_HEX, null)
        val hashHex = prefs.getString(KEY_PIN_HASH_HEX, null)
        if (saltHex.isNullOrBlank() || hashHex.isNullOrBlank()) {
            return PinVerifyResult.Success
        }
        val match = verifyPinAgainstStored(
            candidatePin = candidatePin,
            saltHex = saltHex,
            expectedHashHex = hashHex,
        )
        if (match) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putInt(KEY_LOCKOUT_STRIKES, 0)
                .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
                .putLong(KEY_LOCKOUT_UNTIL_ELAPSED_MS, 0L)
                .commit()
            return PinVerifyResult.Success
        }

        val nextFailed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        return if (nextFailed >= MAX_FAILED_ATTEMPTS) {
            val nextStrike = (prefs.getInt(KEY_LOCKOUT_STRIKES, 0) + 1).coerceAtMost(10)
            val durationMs = lockoutDurationForStrike(nextStrike)
            val lockoutUntilEpoch = nowMs + durationMs
            val lockoutUntilElapsed = if (elapsedRealtimeMs > 0L) elapsedRealtimeMs + durationMs else 0L
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putInt(KEY_LOCKOUT_STRIKES, nextStrike)
                .putLong(KEY_LOCKOUT_UNTIL_MS, lockoutUntilEpoch)
                .putLong(KEY_LOCKOUT_UNTIL_ELAPSED_MS, lockoutUntilElapsed)
                .commit()
            PinVerifyResult.LockedOut(durationMs)
        } else {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, nextFailed)
                .commit()
            PinVerifyResult.InvalidPin(MAX_FAILED_ATTEMPTS - nextFailed)
        }
    }

    fun isBiometricEnabled(): Boolean =
        isPinEnabled() && prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled && isPinEnabled()).apply()
    }

    fun loadAutoLockTimeout(): AutoLockTimeout =
        AutoLockTimeout.fromMillis(prefs.getLong(KEY_AUTO_LOCK_TIMEOUT_MS, AutoLockTimeout.SECONDS_30.millis))

    fun saveAutoLockTimeout(timeout: AutoLockTimeout) {
        prefs.edit().putLong(KEY_AUTO_LOCK_TIMEOUT_MS, timeout.millis).apply()
    }

    fun isRequireAuthForTransactions(): Boolean =
        isPinEnabled() && prefs.getBoolean(KEY_REQUIRE_TX_AUTH, true)

    fun setRequireAuthForTransactions(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REQUIRE_TX_AUTH, enabled).apply()
    }

    fun isHideScreenInRecents(): Boolean =
        prefs.getBoolean(KEY_HIDE_IN_RECENTS, false)

    fun setHideScreenInRecents(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_IN_RECENTS, enabled).apply()
    }

    fun isHideBalances(): Boolean =
        prefs.getBoolean(KEY_HIDE_BALANCES, false)

    fun setHideBalances(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_BALANCES, enabled).apply()
    }

    fun isHapticsEnabled(): Boolean =
        prefs.getBoolean(KEY_HAPTICS_ENABLED, true)

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply()
    }

    fun loadDisplayCurrency(): DisplayCurrency =
        DisplayCurrency.fromCode(prefs.getString(KEY_DISPLAY_CURRENCY, DisplayCurrency.USD.code))

    fun saveDisplayCurrency(currency: DisplayCurrency) {
        prefs.edit().putString(KEY_DISPLAY_CURRENCY, currency.code).apply()
    }

    fun loadDefaultSlippageBps(): Int =
        prefs.getInt(KEY_DEFAULT_SLIPPAGE_BPS, 100).coerceIn(10, 1000)

    fun saveDefaultSlippageBps(bps: Int) {
        prefs.edit().putInt(KEY_DEFAULT_SLIPPAGE_BPS, bps.coerceIn(10, 1000)).apply()
    }

    fun hasCompletedOnboarding(): Boolean =
        prefs.getBoolean(KEY_COMPLETED_ONBOARDING, false)

    fun setCompletedOnboarding(completed: Boolean) {
        prefs.edit().putBoolean(KEY_COMPLETED_ONBOARDING, completed).apply()
    }

    companion object {
        private const val PREFS_NAME = "vigil_security_prefs_v1"
        private const val KEY_PIN_SALT_HEX = "pin_salt_hex"
        private const val KEY_PIN_HASH_HEX = "pin_hash_hex"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCKOUT_STRIKES = "pin_lockout_strikes"
        private const val KEY_LOCKOUT_UNTIL_MS = "pin_lockout_until_ms"
        private const val KEY_LOCKOUT_UNTIL_ELAPSED_MS = "pin_lockout_until_elapsed_ms"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_AUTO_LOCK_TIMEOUT_MS = "auto_lock_timeout_ms"
        private const val KEY_REQUIRE_TX_AUTH = "require_tx_auth"
        private const val KEY_HIDE_IN_RECENTS = "hide_screen_in_recents"
        private const val KEY_HIDE_BALANCES = "hide_balances"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        private const val KEY_DISPLAY_CURRENCY = "display_currency_code"
        private const val KEY_DEFAULT_SLIPPAGE_BPS = "default_slippage_bps"
        private const val KEY_COMPLETED_ONBOARDING = "completed_onboarding_v1"

        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 30_000L
        private const val PBKDF2_ITERATIONS = 12_000
        private const val PBKDF2_KEY_BITS = 256

        fun lockoutDurationForStrike(strikeCount: Int): Long = when {
            strikeCount <= 1 -> 30_000L
            strikeCount == 2 -> 120_000L
            strikeCount == 3 -> 300_000L
            else -> 900_000L
        }

        private fun safeElapsedRealtime(): Long =
            runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)

        fun isValidSixDigitPin(pin: String): Boolean =
            pin.length == 6 && pin.all { it in '0'..'9' }

        internal fun derivePinHash(pin: String, salt: ByteArray): ByteArray {
            return runCatching {
                val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
                try {
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec)
                        .encoded
                } finally {
                    spec.clearPassword()
                }
            }.getOrElse {
                val md = MessageDigest.getInstance("SHA-256")
                var digest = salt + pin.encodeToByteArray()
                repeat(PBKDF2_ITERATIONS) {
                    md.reset()
                    md.update(salt)
                    digest = md.digest(digest)
                }
                digest
            }
        }

        internal fun verifyPinAgainstStored(
            candidatePin: String,
            saltHex: String,
            expectedHashHex: String,
        ): Boolean {
            if (!isValidSixDigitPin(candidatePin)) return false
            val salt = hexToBytes(saltHex)
            val expected = hexToBytes(expectedHashHex)
            if (salt.isEmpty() || expected.isEmpty()) return false
            val actual = derivePinHash(candidatePin, salt)
            return MessageDigest.isEqual(expected, actual)
        }

        /**
         * Pure real-case auto-lock evaluator:
         * - Cold launch (`lastBackgroundedAtMs <= 0L`) when PIN is enabled starts locked.
         * - Suppresses false lock when an MWA wallet session (`isExternalWalletHandoffActive`) is active
         *   so approving a transaction in Seed Vault / Phantom never locks the user mid-signature.
         */
        fun shouldLockOnForeground(
            isPinEnabled: Boolean,
            currentlyLocked: Boolean,
            isExternalWalletHandoffActive: Boolean,
            lastBackgroundedAtMs: Long,
            nowMs: Long,
            timeoutMs: Long,
        ): Boolean {
            if (!isPinEnabled) return false
            if (currentlyLocked) return true
            if (isExternalWalletHandoffActive) return false
            if (lastBackgroundedAtMs <= 0L) return true
            val elapsed = (nowMs - lastBackgroundedAtMs).coerceAtLeast(0L)
            return elapsed >= timeoutMs.coerceAtLeast(0L)
        }

        internal fun bytesToHex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        internal fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim()
            if (clean.length % 2 != 0) return ByteArray(0)
            return runCatching {
                ByteArray(clean.length / 2) { idx ->
                    clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                }
            }.getOrElse { ByteArray(0) }
        }

        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
