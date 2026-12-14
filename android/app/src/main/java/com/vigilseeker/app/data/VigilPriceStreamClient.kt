package com.vigilseeker.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/**
 * Lifecycle-aware live Solana price engine:
 * - Primary: Authenticated CoinGecko Pro G1 WebSocket relayed through VIGIL Cloudflare Worker (/ws/live)
 * - Heartbeat: Application-level JSON {"type":"ping"} every 30s (defeats Cloudflare 100s idle drop)
 * - Fallback: 6-second REST /api/v1/prices (Jupiter Price v3 + CoinGecko Pro) whenever WS is reconnecting
 * - Battery hygiene: Tears down cleanly on ON_STOP and reconnects on ON_START or network restore
 */
class VigilPriceStreamClient(
    private val scope: CoroutineScope,
    private val apiClient: VigilApiClient,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for long-lived WebSocket
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val _livePrices = MutableStateFlow<Map<String, LivePriceTick>>(emptyMap())
    val livePrices: StateFlow<Map<String, LivePriceTick>> = _livePrices.asStateFlow()

    private val _streamState = MutableStateFlow(PriceStreamState.PAUSED)
    val streamState: StateFlow<PriceStreamState> = _streamState.asStateFlow()

    @Volatile
    private var proxyBaseUrl: String = VigilApiClient.DEFAULT_PROXY_URL

    @Volatile
    private var subscribedMints: List<String> = emptyList()

    @Volatile
    private var subscribedMintSet: Set<String> = emptySet()

    @Volatile
    private var initialUrlMintSet: Set<String> = emptySet()

    @Volatile
    private var isForeground: Boolean = false

    @Volatile
    private var isOnline: Boolean = true

    private val socketLock = Any()

    @Volatile
    private var activeSocket: WebSocket? = null

    @Volatile
    private var wsReady: Boolean = false

    @Volatile
    private var destroyed: Boolean = false

    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var pollingJob: Job? = null
    private var mintBootstrapJob: Job? = null
    private var reconnectAttempt: Int = 0

    fun setProxyUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (clean.isNotEmpty() && clean != proxyBaseUrl) {
            proxyBaseUrl = clean
            if (isForeground && isOnline && !destroyed) {
                reconnectNow()
            }
        }
    }

    fun setOnline(online: Boolean) {
        val changed = isOnline != online
        isOnline = online
        if (!online) {
            reconnectJob?.cancel()
            heartbeatJob?.cancel()
            pollingJob?.cancel()
            mintBootstrapJob?.cancel()
            closeSocketOnly()
            _streamState.value = PriceStreamState.OFFLINE
        } else if (changed && isForeground && !destroyed) {
            reconnectAttempt = 0
            connectIfEligible()
            ensurePollingLoop()
        }
    }

    fun onStart() {
        if (destroyed) return
        isForeground = true
        if (!isOnline) {
            _streamState.value = PriceStreamState.OFFLINE
            return
        }
        reconnectAttempt = 0
        connectIfEligible()
        ensurePollingLoop()
    }

    fun onStop() {
        isForeground = false
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        pollingJob?.cancel()
        mintBootstrapJob?.cancel()
        closeSocketOnly()
        _streamState.value = PriceStreamState.PAUSED
    }

    fun destroy() {
        destroyed = true
        onStop()
        runCatching { client.dispatcher.executorService.shutdown() }
        runCatching { client.connectionPool.evictAll() }
    }

    fun updateSubscribedMints(mints: List<String>) {
        if (destroyed) return
        val clean = mints.map { it.trim() }
            .filter { it.length in 32..44 }
            .distinct()
            .take(60)
        val cleanSet = clean.toSet()
        if (cleanSet == subscribedMintSet) return
        subscribedMints = clean
        subscribedMintSet = cleanSet
        if (clean.isEmpty()) return

        val sock = synchronized(socketLock) { activeSocket }
        if (wsReady && sock != null) {
            sendSubscribePayload(sock, clean)
        } else if (isForeground && isOnline && sock == null) {
            connectIfEligible()
        }
        // Only perform an immediate REST fetch when WebSocket isn't already live
        if (isForeground && isOnline && !wsReady) {
            mintBootstrapJob?.cancel()
            mintBootstrapJob = scope.launch(Dispatchers.IO) {
                runCatching {
                    val batch = apiClient.fetchBatchPrices(proxyBaseUrl, clean)
                    mergeTicks(batch, source = "rest")
                }
            }
        }
    }

    fun reconnectNow() {
        if (destroyed) return
        reconnectAttempt = 0
        closeSocketOnly()
        connectIfEligible()
    }

    private fun connectIfEligible() {
        if (destroyed || !isForeground || !isOnline) return
        val urlMints = subscribedMints.take(30)
        val wsBase = when {
            proxyBaseUrl.startsWith("https://") -> "wss://" + proxyBaseUrl.removePrefix("https://")
            proxyBaseUrl.startsWith("http://") -> "ws://" + proxyBaseUrl.removePrefix("http://")
            else -> "wss://vigil.dejanmna.my.id"
        }
        val mintsParam = urlMints.joinToString(",")
        val fullUrl = if (mintsParam.isNotEmpty()) "$wsBase/ws/live?mints=$mintsParam" else "$wsBase/ws/live"

        synchronized(socketLock) {
            if (activeSocket != null || destroyed || !isForeground || !isOnline) return
            _streamState.value = PriceStreamState.CONNECTING
            wsReady = false
            initialUrlMintSet = urlMints.toSet()
            val req = Request.Builder().url(fullUrl).build()
            val socket = client.newWebSocket(
                req,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        val isCurrent = synchronized(socketLock) { activeSocket === webSocket }
                        if (!isCurrent) {
                            runCatching { webSocket.close(1000, "superseded") }
                            return
                        }
                        startHeartbeatLoop(webSocket)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val isCurrent = synchronized(socketLock) { activeSocket === webSocket }
                        if (!isCurrent) return
                        runCatching {
                            val json = JSONObject(text)
                            when (json.optString("type")) {
                                "ready" -> {
                                    wsReady = true
                                    reconnectAttempt = 0
                                    _streamState.value = PriceStreamState.LIVE_WS
                                    val desired = subscribedMints
                                    // Only send follow-up subscribe frame if desired set differs from ?mints=
                                    if (desired.isNotEmpty() && desired.toSet() != initialUrlMintSet) {
                                        sendSubscribePayload(webSocket, desired)
                                    }
                                }
                                "tick" -> {
                                    val mint = json.optString("mint")
                                    val price = json.optDouble("priceUsd", 0.0)
                                    val ch = if (json.isNull("change24h")) null else json.optDouble("change24h")
                                    if (mint.isNotBlank() && price.isFinite() && price > 0.0) {
                                        mergeSingleTick(mint, price, ch, "ws")
                                    }
                                }
                            }
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        val shouldReconnect = synchronized(socketLock) {
                            if (activeSocket === webSocket) {
                                activeSocket = null
                                wsReady = false
                                true
                            } else {
                                false
                            }
                        }
                        if (shouldReconnect) {
                            heartbeatJob?.cancel()
                            scheduleReconnect()
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        val shouldReconnect = synchronized(socketLock) {
                            if (activeSocket === webSocket) {
                                activeSocket = null
                                wsReady = false
                                true
                            } else {
                                false
                            }
                        }
                        if (shouldReconnect) {
                            heartbeatJob?.cancel()
                            scheduleReconnect()
                        }
                    }
                },
            )
            activeSocket = socket
        }
    }

    private fun sendSubscribePayload(socket: WebSocket?, mints: List<String>) {
        if (socket == null || mints.isEmpty()) return
        val arr = JSONArray()
        mints.forEach { arr.put(it) }
        val payload = JSONObject()
            .put("type", "subscribe")
            .put("mints", arr)
            .toString()
        socket.send(payload)
    }

    private fun startHeartbeatLoop(socket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && activeSocket === socket && isForeground && isOnline) {
                delay(30_000L) // Defeats Cloudflare 100s WebSocket idle timeout
                runCatching {
                    socket.send("""{"type":"ping"}""")
                }
            }
        }
    }

    private fun scheduleReconnect() {
        if (destroyed || !isForeground) {
            _streamState.value = PriceStreamState.PAUSED
            return
        }
        if (!isOnline) {
            _streamState.value = PriceStreamState.OFFLINE
            return
        }
        _streamState.value = PriceStreamState.POLLING_FALLBACK
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            val baseDelay = min(60_000L, 1_500L shl min(reconnectAttempt, 6))
            val jitter = Random.nextLong(200L, 900L)
            reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(8)
            delay(baseDelay + jitter)
            if (!destroyed && isForeground && isOnline && activeSocket == null) {
                connectIfEligible()
            }
        }
    }

    private fun ensurePollingLoop() {
        if (destroyed || pollingJob?.isActive == true) return
        pollingJob = scope.launch(Dispatchers.IO) {
            while (isActive && isForeground && !destroyed) {
                // Only hit REST /api/v1/prices while WebSocket is down (zero redundant API burn when WS is live)
                val intervalMs = if (wsReady) 25_000L else 8_000L
                delay(intervalMs)
                if (destroyed || !isForeground || !isOnline || wsReady) continue
                val targets = subscribedMints
                if (targets.isEmpty()) continue
                runCatching {
                    val batch = apiClient.fetchBatchPrices(proxyBaseUrl, targets)
                    mergeTicks(batch, source = "rest")
                }
            }
        }
    }

    private fun mergeSingleTick(mint: String, priceUsd: Double, change24h: Double?, source: String) {
        val now = System.currentTimeMillis()
        _livePrices.update { current ->
            val prev = current[mint]
            val prevPrice = if (prev != null && prev.priceUsd != priceUsd) prev.priceUsd else prev?.previousPriceUsd
            current + (mint to LivePriceTick(
                mint = mint,
                priceUsd = priceUsd,
                previousPriceUsd = prevPrice,
                change24h = change24h ?: prev?.change24h,
                updatedAtMs = now,
                source = source,
            ))
        }
    }

    private fun mergeTicks(batch: Map<String, Pair<Double, Double?>>, source: String) {
        if (batch.isEmpty()) return
        val now = System.currentTimeMillis()
        _livePrices.update { current ->
            val next = current.toMutableMap()
            for ((mint, pair) in batch) {
                val (priceUsd, change24h) = pair
                if (!priceUsd.isFinite() || priceUsd <= 0.0) continue
                val prev = next[mint]
                val prevPrice = if (prev != null && prev.priceUsd != priceUsd) prev.priceUsd else prev?.previousPriceUsd
                next[mint] = LivePriceTick(
                    mint = mint,
                    priceUsd = priceUsd,
                    previousPriceUsd = prevPrice,
                    change24h = change24h ?: prev?.change24h,
                    updatedAtMs = now,
                    source = source,
                )
            }
            next
        }
    }

    private fun closeSocketOnly() {
        val toClose = synchronized(socketLock) {
            wsReady = false
            val s = activeSocket
            activeSocket = null
            s
        }
        runCatching { toClose?.close(1000, "lifecycle") }
    }
}
