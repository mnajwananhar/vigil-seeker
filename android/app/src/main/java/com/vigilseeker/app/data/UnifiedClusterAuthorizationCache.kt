package com.vigilseeker.app.data

import android.content.Context
import android.util.Log
import com.solanamobile.seekerconnect.AuthorizationCache
import com.solanamobile.seekerconnect.StoredAuthorization
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache

/**
 * Enforces ONE canonical Solana Ed25519 wallet identity across both Mainnet and Devnet while
 * keeping MWA per-chain `auth_token` credentials cleanly isolated per cluster.
 *
 * Real-case guarantees:
 * 1. Switching Mainnet <-> Devnet NEVER switches to a different cached wallet address.
 * 2. Explicit `connectWallet` updates the single canonical wallet address across both clusters
 *    and immediately purges any stale auth token belonging to a different address on the other cluster.
 * 3. Background/signing MWA re-authorization on a switched cluster refuses to overwrite the user's
 *    connected wallet if the external wallet app currently has a different account active, recording
 *    [consumeRejectedAccountMismatch] so VIGIL can explain which account to select in Phantom/Solflare.
 */
class UnifiedClusterAuthorizationCache(
    context: Context,
    cluster: String,
    private val store: GuardAlertStore,
) : AuthorizationCache {

    private val appContext = context.applicationContext
    private val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
    private val otherCluster = if (cleanCluster == "mainnet") "devnet" else "mainnet"
    private val delegate = SharedPreferencesAuthorizationCache(appContext, "vigil_auth_v4_$cleanCluster")

    override suspend fun get(): StoredAuthorization? {
        val stored = delegate.get() ?: return null
        val storedAddr = stored.accounts.firstOrNull()?.address?.trim()
        if (storedAddr.isNullOrBlank()) {
            delegate.clear()
            return null
        }

        if (store.hasExplicitlyDisconnectedWallet()) {
            delegate.clear()
            return null
        }

        val canonical = store.loadConnectedWalletAddress()
        return when {
            canonical == null -> {
                // Smooth migration from pre-v20 installs: promote active cluster's wallet as canonical
                // and purge the opposite cluster's cache if it held a different wallet.
                store.saveConnectedWalletAddress(storedAddr)
                purgeOtherClusterIfMismatched(storedAddr)
                stored
            }
            !storedAddr.equals(canonical, ignoreCase = false) -> {
                Log.w(
                    "VIGIL_MWA",
                    "Purging mismatched $cleanCluster auth cache ($storedAddr != canonical $canonical)",
                )
                delegate.clear()
                null
            }
            else -> stored
        }
    }

    override suspend fun set(authorization: StoredAuthorization) {
        val incomingAddr = authorization.accounts.firstOrNull()?.address?.trim()
        if (incomingAddr.isNullOrBlank()) return

        val canonical = store.loadConnectedWalletAddress()
        if (explicitConnectInProgress || canonical == null) {
            store.saveConnectedWalletAddress(incomingAddr)
            delegate.set(authorization)
            purgeOtherClusterIfMismatched(incomingAddr)
            rejectedMismatchAddress = null
            return
        }

        if (!incomingAddr.equals(canonical, ignoreCase = false)) {
            Log.w(
                "VIGIL_MWA",
                "Rejected cross-account MWA authorization during signing ($incomingAddr != canonical $canonical)",
            )
            rejectedMismatchAddress = incomingAddr
            delegate.clear()
            return
        }

        rejectedMismatchAddress = null
        delegate.set(authorization)
    }

    override suspend fun clear() {
        delegate.clear()
    }

    private suspend fun purgeOtherClusterIfMismatched(expectedAddress: String) {
        val otherCache = SharedPreferencesAuthorizationCache(appContext, "vigil_auth_v4_$otherCluster")
        val otherStored = runCatching { otherCache.get() }.getOrNull() ?: return
        val otherAddr = otherStored.accounts.firstOrNull()?.address?.trim()
        if (otherAddr == null || !otherAddr.equals(expectedAddress, ignoreCase = false)) {
            Log.i("VIGIL_MWA", "Clearing stale $otherCluster auth cache for previous wallet $otherAddr")
            runCatching { otherCache.clear() }
            store.clearClusterAuthCache(appContext, otherCluster)
        }
    }

    companion object {
        @Volatile
        var explicitConnectInProgress: Boolean = false

        @Volatile
        private var rejectedMismatchAddress: String? = null

        fun clearRejectedAccountMismatch() {
            rejectedMismatchAddress = null
        }

        fun consumeRejectedAccountMismatch(): String? {
            val v = rejectedMismatchAddress
            rejectedMismatchAddress = null
            return v
        }
    }
}
