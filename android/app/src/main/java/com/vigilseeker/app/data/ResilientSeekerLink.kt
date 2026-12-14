package com.vigilseeker.app.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.funkatronics.encoders.Base58
import com.solana.mobilewalletadapter.clientlib.protocol.JsonRpc20Client
import com.solana.mobilewalletadapter.clientlib.protocol.MobileWalletAdapterClient
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationIntentCreator
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationScenario
import com.solana.mobilewalletadapter.common.protocol.SessionProperties
import com.solana.mobilewalletadapter.common.signin.SignInWithSolana
import com.solana.mobilewalletadapter.common.util.NotifyOnCompleteFuture
import com.solanamobile.seekerconnect.SeekerAccount
import com.solanamobile.seekerconnect.SeekerAuthorization
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerLink
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.SeekerSignInResult
import com.solanamobile.seekerconnect.SeekerWallet
import com.solanamobile.seekerconnect.SeekerWalletCapabilities
import com.solanamobile.seekerconnect.WalletAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Separate-task Mobile Wallet Adapter [SeekerLink] implementation.
 *
 * Solves real-device Android MWA UX bugs in default `StartActivityForResult` wrappers:
 * 1. Launches the wallet with [Intent.FLAG_ACTIVITY_NEW_TASK] via `host.startActivity(...)` instead
 *    of `StartActivityForResult`, so Phantom / Solflare / Seed Vault always opens in its OWN
 *    separate Android task rather than stacking embedded inside VIGIL's window/Recents card.
 * 2. When the user returns to VIGIL (`onResume`), applies a 3.2-second grace window before closing
 *    the local MWA socket so in-flight signature payloads arriving from Phantom over `127.0.0.1`
 *    never race against lifecycle return and falsely abort an approved transaction.
 * 3. Strictly enforces MWA's HTTPS-only `uriPrefix` contract for [LocalAssociationIntentCreator]
 *    while gracefully falling back to clean `solana-wallet:/v1/associate/local` when App Links are
 *    disabled or stale.
 */
class ResilientSeekerLink(context: Context) : SeekerLink<ComponentActivity> {

    private val appContext = context.applicationContext
    private val pm = appContext.packageManager
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun walletAvailability(config: SeekerConnectConfig): WalletAvailability {
        val certified = config.firstConnectWalletBaseUri?.let { resolveHttpsWalletPackage(it) }
        if (certified != null) return WalletAvailability.CERTIFIED
        return if (installedMwaPackages().isNotEmpty()) WalletAvailability.OTHER else WalletAvailability.NONE
    }

    override suspend fun <T> transact(
        host: ComponentActivity,
        config: SeekerConnectConfig,
        walletUriBase: String?,
        block: suspend (SeekerWallet) -> T,
    ): T {
        val (uriPrefix, targetPkg) = resolveAssociationTarget(config, walletUriBase)
        Log.i(TAG, "MWA separate-task transact start rawUri=$walletUriBase uriPrefix=$uriPrefix pkg=$targetPkg")
        return try {
            runSeparateTaskSession(host, config, uriPrefix, targetPkg, block)
        } catch (e: SeekerConnectException) {
            Log.w(TAG, "MWA transact failed code=${e.code} msg=${e.message} cause=${e.cause?.message}", e)
            val canRetryGeneric =
                e.code == SeekerConnectException.Code.ASSOCIATION_FAILED && (uriPrefix != null || targetPkg != null)
            if (canRetryGeneric) {
                Log.i(TAG, "Retrying MWA transact with clean untargeted solana-wallet association")
                runSeparateTaskSession(host, config, null, null, block)
            } else {
                throw e
            }
        }
    }

    private suspend fun <T> runSeparateTaskSession(
        host: ComponentActivity,
        config: SeekerConnectConfig,
        uriPrefix: Uri?,
        targetPkg: String?,
        block: suspend (SeekerWallet) -> T,
    ): T {
        val scenario = LocalAssociationScenario(SESSION_TIMEOUT_MS)
        val intent = LocalAssociationIntentCreator.createAssociationIntent(
            uriPrefix,
            scenario.port,
            scenario.session,
        ).apply {
            if (!targetPkg.isNullOrBlank()) setPackage(targetPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        var leftForeground = false
        var completed = false
        var pendingCloseRunnable: Runnable? = null

        val lifecycleObserver = object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) {
                leftForeground = true
                pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingCloseRunnable = null
            }

            override fun onResume(owner: LifecycleOwner) {
                if (!leftForeground || completed) return
                // User returned to VIGIL. Give Phantom/Solflare a 3.2s grace window to flush any
                // final localhost WebSocket response before closing an abandoned session.
                pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
                val closer = Runnable {
                    if (!completed) {
                        Log.i(TAG, "Host resumed and MWA session remained idle after grace window; closing")
                        runCatching { scenario.close() }
                    }
                }
                pendingCloseRunnable = closer
                mainHandler.postDelayed(closer, RETURN_GRACE_MS)
            }
        }

        return try {
            val establishedFuture = scenario.start()
            // Ensure LocalAssociationScenario's background thread has bound 127.0.0.1:<port>
            // before Phantom/Solflare receives the association intent (prevents cold-start WS bounce).
            delay(180L)
            withContext(Dispatchers.Main.immediate) {
                host.lifecycle.addObserver(lifecycleObserver)
                try {
                    host.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    throw SeekerConnectException(
                        SeekerConnectException.Code.NO_WALLET_FOUND,
                        "No wallet handles the association intent",
                        e,
                    )
                }
            }

            val assocTimeoutMs = maxOf(config.associationTimeoutMs, 30_000L)
            val client = withTimeoutOrNull(assocTimeoutMs) {
                establishedFuture.awaitMwa()
            } ?: throw SeekerConnectException(
                SeekerConnectException.Code.ASSOCIATION_FAILED,
                "Wallet association timed out after ${assocTimeoutMs}ms",
                null,
            )

            val protocolVersion = scenario.session.sessionProperties.protocolVersion
            val wallet = DirectMwaSeekerWallet(
                client = client,
                protocolVersion = protocolVersion,
                config = config,
            )
            val result = block(wallet)
            completed = true
            result
        } finally {
            completed = true
            withContext(NonCancellable) {
                withContext(Dispatchers.Main.immediate) {
                    pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
                    pendingCloseRunnable = null
                    runCatching { host.lifecycle.removeObserver(lifecycleObserver) }
                }
                withTimeoutOrNull(CLOSE_TIMEOUT_MS) {
                    runCatching { scenario.close().awaitMwa() }
                }
            }
        }
    }

    private inner class DirectMwaSeekerWallet(
        private val client: MobileWalletAdapterClient,
        private val protocolVersion: SessionProperties.ProtocolVersion,
        private val config: SeekerConnectConfig,
    ) : SeekerWallet {

        private val identityUri: Uri = Uri.parse(config.identity.uri)
        private val iconUri: Uri? = config.identity.icon?.let { Uri.parse(it) }
        private val identityName: String = config.identity.name

        override suspend fun authorize(
            chain: String?,
            authToken: String?,
            signInPayload: SeekerSignInPayload?,
        ): SeekerAuthorization {
            val resolvedChain = chain ?: config.chain
            val siws = signInPayload?.let { toMwaSignInPayload(it) }
            val result = callMwa {
                if (protocolVersion == SessionProperties.ProtocolVersion.LEGACY) {
                    if (authToken != null) {
                        client.reauthorize(identityUri, iconUri, identityName, authToken)
                    } else {
                        val legacyCluster = LEGACY_CLUSTERS[resolvedChain] ?: resolvedChain
                        client.authorize(identityUri, iconUri, identityName, legacyCluster)
                    }
                } else {
                    client.authorize(
                        identityUri,
                        iconUri,
                        identityName,
                        resolvedChain,
                        authToken,
                        null,
                        null,
                        siws,
                    )
                }
            }
            val mappedAccounts = result.accounts.orEmpty().map { acc ->
                SeekerAccount(
                    address = Base58.encodeToString(acc.publicKey),
                    publicKey = acc.publicKey,
                    label = acc.accountLabel,
                )
            }.ifEmpty {
                result.publicKey?.let { pk ->
                    listOf(
                        SeekerAccount(
                            address = Base58.encodeToString(pk),
                            publicKey = pk,
                            label = result.accountLabel,
                        ),
                    )
                }.orEmpty()
            }

            val directSignIn = result.signInResult?.let { sr ->
                SeekerSignInResult(
                    address = Base58.encodeToString(sr.publicKey),
                    publicKey = sr.publicKey,
                    signedMessage = sr.signedMessage,
                    signature = sr.signature,
                )
            } ?: if (siws != null && mappedAccounts.isNotEmpty()) {
                val addrBytes = siws.addressRaw ?: mappedAccounts.first().publicKey
                val msgBytes = siws.prepareMessage(addrBytes).encodeToByteArray()
                val signedRes = callMwa {
                    client.signMessagesDetached(arrayOf(msgBytes), arrayOf(addrBytes))
                }
                val firstSigned = signedRes.messages.first()
                SeekerSignInResult(
                    address = Base58.encodeToString(addrBytes),
                    publicKey = addrBytes,
                    signedMessage = firstSigned.message,
                    signature = firstSigned.signatures.first(),
                )
            } else {
                null
            }

            return SeekerAuthorization(
                accounts = mappedAccounts,
                authToken = result.authToken,
                walletUriBase = result.walletUriBase?.toString(),
                signInResult = directSignIn,
            )
        }

        override suspend fun deauthorize(authToken: String) {
            callMwa { client.deauthorize(authToken) }
        }

        override suspend fun getCapabilities(): SeekerWalletCapabilities {
            val res = callMwa { client.getCapabilities() }
            return SeekerWalletCapabilities(
                maxMessagesPerRequest = res.maxMessagesPerSigningRequest.takeIf { it > 0 },
                maxTransactionsPerRequest = res.maxTransactionsPerSigningRequest.takeIf { it > 0 },
                supportedTransactionVersions = res.supportedTransactionVersions?.toList().orEmpty(),
                features = res.supportedOptionalFeatures?.toList().orEmpty(),
                supportsSignAndSendTransactions = res.supportsSignAndSendTransactions,
            )
        }

        override suspend fun signMessages(
            addresses: List<String>,
            messages: List<ByteArray>,
        ): List<ByteArray> {
            val res = callMwa {
                client.signMessages(
                    messages.toTypedArray(),
                    addresses.map { Base58.decode(it) }.toTypedArray(),
                )
            }
            return res.signedPayloads.toList()
        }

        override suspend fun signTransactions(transactions: List<ByteArray>): List<ByteArray> {
            val res = callMwa {
                client.signTransactions(transactions.toTypedArray())
            }
            return res.signedPayloads.toList()
        }

        override suspend fun signAndSendTransactions(
            transactions: List<ByteArray>,
            options: SeekerSignAndSendOptions?,
        ): List<ByteArray> {
            val res = callMwa {
                client.signAndSendTransactions(
                    transactions.toTypedArray(),
                    options?.minContextSlot,
                    options?.commitment,
                    options?.skipPreflight,
                    options?.maxRetries,
                    options?.waitForCommitmentToSendNextTransaction,
                )
            }
            return res.signatures.toList()
        }

        private suspend fun <R> callMwa(invoke: () -> NotifyOnCompleteFuture<R>): R {
            val future = try {
                invoke()
            } catch (e: IOException) {
                throw SeekerConnectException(
                    SeekerConnectException.Code.SESSION_CLOSED,
                    "The wallet session ended",
                    e,
                )
            }
            return future.awaitMwa()
        }

        private fun toMwaSignInPayload(payload: SeekerSignInPayload): SignInWithSolana.Payload =
            SignInWithSolana.Payload(
                payload.domain ?: identityUri.host,
                payload.address?.let { Base58.decode(it) },
                payload.statement,
                payload.uri?.let { Uri.parse(it) },
                payload.version,
                payload.chainId,
                payload.nonce,
                payload.issuedAt,
                payload.expirationTime,
                payload.notBefore,
                payload.requestId,
                payload.resources?.map { Uri.parse(it) }?.toTypedArray(),
            )
    }

    private fun resolveAssociationTarget(
        config: SeekerConnectConfig,
        walletUriBase: String?,
    ): Pair<Uri?, String?> {
        val mwaPkgs = installedMwaPackages()
        if (mwaPkgs.isEmpty()) {
            throw SeekerConnectException(
                SeekerConnectException.Code.NO_WALLET_FOUND,
                "No Mobile Wallet Adapter wallet is installed",
                null,
            )
        }

        val cleanRaw = walletUriBase?.trim()?.takeIf { it.isNotBlank() }
        if (cleanRaw != null) {
            val directHttpsPkg = resolveHttpsWalletPackage(cleanRaw, mwaPkgs)
            if (directHttpsPkg != null) {
                return Uri.parse(cleanRaw) to directHttpsPkg
            }
            // Known wallet URI whose HTTPS App Link is disabled by OS: target its package via
            // canonical `solana-wallet:` scheme (uriPrefix = null satisfies MWA's HTTPS-only check).
            val inferredPkg = inferKnownWalletPackage(cleanRaw, mwaPkgs)
            if (inferredPkg != null) {
                return null to inferredPkg
            }
        }

        val certifiedUri = config.firstConnectWalletBaseUri?.trim()?.takeIf { it.isNotBlank() }
        if (certifiedUri != null) {
            val certPkg = resolveHttpsWalletPackage(certifiedUri, mwaPkgs)
            if (certPkg != null) {
                return Uri.parse(certifiedUri) to certPkg
            }
        }

        return null to null
    }

    private fun resolveHttpsWalletPackage(
        uriBase: String,
        mwaPkgs: Set<String> = installedMwaPackages(),
    ): String? {
        val parsed = runCatching { Uri.parse(uriBase) }.getOrNull() ?: return null
        if (!parsed.scheme.equals("https", ignoreCase = true) || !parsed.isHierarchical) return null
        val assocUri = parsed.buildUpon()
            .clearQuery()
            .fragment(null)
            .appendEncodedPath("v1/associate/local")
            .build()
        val intent = Intent(Intent.ACTION_VIEW, assocUri).addCategory(Intent.CATEGORY_BROWSABLE)
        val pkg = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return pkg?.takeIf { it in mwaPkgs }
    }

    private fun inferKnownWalletPackage(rawUri: String, mwaPkgs: Set<String>): String? {
        val lower = rawUri.lowercase()
        return when {
            (lower.contains("phantom.app") || lower.contains("phantom.com") || lower.startsWith("phantom:")) &&
                "app.phantom" in mwaPkgs -> "app.phantom"
            lower.contains("solflare") && "com.solflare.mobile" in mwaPkgs -> "com.solflare.mobile"
            lower.contains("backpack") && "app.backpack.mobile" in mwaPkgs -> "app.backpack.mobile"
            else -> null
        }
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

    private suspend fun <T> NotifyOnCompleteFuture<T>.awaitMwa(): T =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { cancel(true) } }
            notifyOnComplete { future ->
                if (!cont.isActive) return@notifyOnComplete
                try {
                    cont.resume(future.get())
                } catch (e: ExecutionException) {
                    cont.resumeWithException(mapMwaThrowable(e.cause ?: e))
                } catch (e: Throwable) {
                    cont.resumeWithException(mapMwaThrowable(e))
                }
            }
        }

    private fun mapMwaThrowable(t: Throwable): SeekerConnectException {
        if (t is SeekerConnectException) return t
        if (t is JsonRpc20Client.JsonRpc20RemoteException) {
            return when (t.code) {
                -1 -> SeekerConnectException(
                    SeekerConnectException.Code.AUTHORIZATION_DECLINED,
                    t.message ?: "Authorization declined",
                    t,
                )
                -3, -4 -> SeekerConnectException(
                    SeekerConnectException.Code.REQUEST_DECLINED,
                    "The wallet declined the request",
                    t,
                )
                else -> SeekerConnectException(
                    SeekerConnectException.Code.WALLET_ERROR,
                    "Wallet error (${t.code}): ${t.message.orEmpty()}",
                    t,
                )
            }
        }
        if (t is LocalAssociationScenario.ConnectionFailedException) {
            return SeekerConnectException(
                SeekerConnectException.Code.ASSOCIATION_FAILED,
                "No wallet completed association",
                t,
            )
        }
        if (t is IOException || t is TimeoutException || t is CancellationException) {
            return SeekerConnectException(
                SeekerConnectException.Code.SESSION_CLOSED,
                "The wallet session ended",
                t,
            )
        }
        return SeekerConnectException(
            SeekerConnectException.Code.WALLET_ERROR,
            t.message ?: "Wallet error",
            t,
        )
    }

    private companion object {
        const val TAG = "VIGIL_MWA"
        const val SESSION_TIMEOUT_MS = 90_000
        const val CLOSE_TIMEOUT_MS = 4_000L
        const val RETURN_GRACE_MS = 4_500L
        val LEGACY_CLUSTERS = mapOf(
            "solana:mainnet" to "mainnet-beta",
            "solana:testnet" to "testnet",
            "solana:devnet" to "devnet",
        )
    }
}
