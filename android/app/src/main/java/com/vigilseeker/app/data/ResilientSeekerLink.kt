package com.vigilseeker.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerLink
import com.solanamobile.seekerconnect.SeekerWallet
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.android.MwaSeekerLink

/**
 * Resilient Mobile Wallet Adapter bridge around [MwaSeekerLink].
 *
 * Fixes two real-world Android MWA failure modes seen with Phantom / HyperOS:
 * 1. When Android App Links for a wallet's HTTPS `walletUriBase` (e.g. `https://phantom.app/...`)
 *    are disabled by OS settings, `PackageManager.resolveActivity` points to a browser instead of
 *    the wallet app and MWA association drops. We normalize unreachable HTTPS URIs to the
 *    installed wallet's direct scheme (`phantom://`) or clean `solana-wallet:` (`null`).
 * 2. When a cached `walletUriBase` fails with `ASSOCIATION_FAILED`, we retry once cleanly
 *    with `walletUriBase = null` so MWA associates via `solana-wallet:/v1/associate/local`.
 */
class ResilientSeekerLink(context: Context) : SeekerLink<ComponentActivity> {

    private val appContext = context.applicationContext
    private val delegate = MwaSeekerLink(appContext)
    private val pm = appContext.packageManager

    override fun walletAvailability(config: SeekerConnectConfig): WalletAvailability =
        delegate.walletAvailability(config)

    override suspend fun <T> transact(
        host: ComponentActivity,
        config: SeekerConnectConfig,
        walletUriBase: String?,
        block: suspend (SeekerWallet) -> T,
    ): T {
        val normalizedUri = normalizeWalletUriBase(walletUriBase)
        Log.i(TAG, "MWA transact start rawUri=$walletUriBase normalizedUri=$normalizedUri hostPaused=${host.isFinishing}")
        return try {
            delegate.transact(host, config, normalizedUri, block)
        } catch (e: SeekerConnectException) {
            Log.w(TAG, "MWA transact failed code=${e.code} msg=${e.message} cause=${e.cause?.message}", e)
            val canFallbackToGenericAssociation =
                e.code == SeekerConnectException.Code.ASSOCIATION_FAILED && normalizedUri != null
            if (canFallbackToGenericAssociation) {
                Log.i(TAG, "Retrying MWA transact with clean solana-wallet association")
                delegate.transact(host, config, null, block)
            } else {
                throw e
            }
        }
    }

    private fun normalizeWalletUriBase(rawUriBase: String?): String? {
        val clean = rawUriBase?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val mwaPkgs = installedMwaPackages()
        if (mwaPkgs.isEmpty()) return clean

        val directPkg = resolvePackageForAssociation(clean)
        if (directPkg != null && directPkg in mwaPkgs) {
            return clean
        }

        // Fallback for disabled HTTPS App Links (e.g. phantom.app -> scheme phantom://)
        val lower = clean.lowercase()
        if (lower.contains("phantom.app") || lower.contains("phantom.com")) {
            val phantomPkg = resolvePackageForAssociation("phantom://")
            if (phantomPkg != null && phantomPkg in mwaPkgs) {
                return "phantom://"
            }
        }
        return null
    }

    private fun resolvePackageForAssociation(uriBase: String): String? {
        val parsed = runCatching { Uri.parse(uriBase) }.getOrNull() ?: return null
        val assocUri = parsed.buildUpon()
            .clearQuery()
            .fragment(null)
            .appendEncodedPath("v1/associate/local")
            .build()
        val intent = Intent(Intent.ACTION_VIEW, assocUri).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) ?: return null
        return resolved.activityInfo?.packageName
    }

    private fun installedMwaPackages(): Set<String> {
        val probe = Uri.Builder()
            .scheme("solana-wallet")
            .appendEncodedPath("v1/associate/local")
            .build()
        val intent = Intent(Intent.ACTION_VIEW, probe).addCategory(Intent.CATEGORY_BROWSABLE)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }

    private companion object {
        const val TAG = "VIGIL_MWA"
    }
}
