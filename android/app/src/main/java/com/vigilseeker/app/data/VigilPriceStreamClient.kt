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
    private var isForeground: Boolean = false

    @Volatile
    private var isOnline: Boolean = true

    @Volatile
    private var activeSocket: WebSocket? = null

    @Volatile
    private var wsReady: Boolean = false

    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var pollingJob: Job? = null
    private var reconnectAttempt: Int = 0

    fun setProxyUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (clean.isNotEmpty() && clean != proxyBaseUrl) {
            proxyBaseUrl = clean
            if (isForeground && isOnline) {
                reconnectNow()
            }
        }
    }

    fun setOnline(online: Boolean) {
        val changed = isOnline != online
        isOnline = online
        if (!online) {
            closeSocketOnly()
            _streamState.value = PriceStreamState.OFFLINE
        } else if (changed && isForeground) {
            reconnectAttempt = 0
            connectIfEligible()
            ensurePollingLoop()
        }
    }

    fun onStart() {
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
        closeSocketOnly()
        _streamState.value = PriceStreamState.PAUSED
    }

    fun updateSubscribedMints(mints: List<String>) {
        val clean = mints.map { it.trim() }
            .filter { it.length in 32..44 }
            .distinct()
            .take(60)
        if (clean == subscribedMints) return
        subscribedMints = clean
        if (clean.isEmpty()) return

        if (wsReady && activeSocket != null) {
            sendSubscribePayload(activeSocket, clean)
        } else if (isForeground && isOnline && activeSocket == null) {
            connectIfEligible()
        }
        // Trigger one immediate fast batch price fetch so fresh rows get instant Jupiter Price v3 ticks
        if (isForeground && isOnline) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val batch = apiClient.fetchBatchPrices(proxyBaseUrl, clean)
                    mergeTicks(batch, source = "rest")
                }
            }
        }
    }

    fun reconnectNow() {
        reconnectAttempt = 0
        closeSocketOnly()
        connectIfEligible()
    }

    private fun connectIfEligible() {
        if (!isForeground || !isOnline) return
        if (activeSocket != null) return

        val wsBase = when {
            proxyBaseUrl.startsWith("https://") -> "wss://" + proxyBaseUrl.removePrefix("https://")
            proxyBaseUrl.startsWith("http://") -> "ws://" + proxyBaseUrl.removePrefix("http://")
            else -> "wss://vigil-coingecko-proxy.mnajwananhardej.workers.dev"
        }
        val mintsParam = subscribedMints.take(30).joinToString(",")
        val fullUrl = if (mintsParam.isNotEmpty()) "$wsBase/ws/live?mints=$mintsParam" else "$wsBase/ws/live"

        _streamState.value = PriceStreamState.CONNECTING
        wsReady = false
        val req = Request.Builder().url(fullUrl).build()
        val socket = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    reconnectAttempt = 0
                    startHeartbeatLoop(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val json = JSONObject(text)
                        when (json.optString("type")) {
                            "ready" -> {
                                wsReady = true
                                _streamState.value = PriceStreamState.LIVE_WS
                                if (subscribedMints.isNotEmpty()) {
                                    sendSubscribePayload(webSocket, subscribedMints)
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
                    if (activeSocket === webSocket) {
                        activeSocket = null
                        wsReady = false
                        heartbeatJob?.cancel()
                        scheduleReconnect()
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (activeSocket === webSocket) {
                        activeSocket = null
                        wsReady = false
                        heartbeatJob?.cancel()
                        scheduleReconnect()
                    }
                }
            },
        )
        activeSocket = socket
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
        if (!isForeground) {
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
            val baseDelay = min(30_000L, 1_500L shl min(reconnectAttempt, 4))
            val jitter = Random.nextLong(200L, 900L)
            reconnectAttempt++
            delay(baseDelay + jitter)
            if (isForeground && isOnline && activeSocket == null) {
                connectIfEligible()
            }
        }
    }

    private fun ensurePollingLoop() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch(Dispatchers.IO) {
            while (isActive && isForeground) {
                // Poll fast (6s) when on fallback, slower (15s) as belt-and-suspenders alongside WS
                val intervalMs = if (wsReady) 15_000L else 6_000L
                delay(intervalMs)
                if (!isForeground || !isOnline) continue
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
        wsReady = false
        runCatching { activeSocket?.close(1000, "lifecycle") }
        activeSocket = null
    }
}
