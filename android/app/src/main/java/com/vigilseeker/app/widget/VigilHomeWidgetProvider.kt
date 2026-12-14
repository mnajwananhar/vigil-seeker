package com.vigilseeker.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import com.vigilseeker.app.MainActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.CachedWalletWidgetSnapshot
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.data.WidgetDisplayMode
import com.vigilseeker.app.data.WidgetTokenEntry
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class VigilHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        widgetScope.launch {
            try {
                withTimeoutOrNull(8_500L) {
                    syncAndRenderAll(context.applicationContext, forceNetwork = true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pending = goAsync()
        widgetScope.launch {
            try {
                withTimeoutOrNull(8_500L) {
                    syncAndRenderAll(context.applicationContext, forceNetwork = false)
                }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        // Custom widget actions (ACTION_REFRESH / ACTION_WIDGET_PINNED) are exclusively handled
        // by non-exported VigilWidgetActionReceiver so external apps cannot spoof refresh broadcasts.
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_REFRESH = "com.vigilseeker.app.widget.ACTION_REFRESH"
        const val ACTION_WIDGET_PINNED = "com.vigilseeker.app.widget.ACTION_WIDGET_PINNED"
        private const val NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112"
        private const val ICON_PX = 84
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val syncMutex = Mutex()

        private val ROW_CONTAINER_IDS = intArrayOf(
            R.id.widget_row_1,
            R.id.widget_row_2,
            R.id.widget_row_3,
            R.id.widget_row_4,
        )
        private val ROW_DIVIDER_IDS = intArrayOf(
            R.id.widget_div_1,
            R.id.widget_div_2,
            R.id.widget_div_3,
        )
        private val ROW_ICON_IDS = intArrayOf(
            R.id.widget_row_1_icon,
            R.id.widget_row_2_icon,
            R.id.widget_row_3_icon,
            R.id.widget_row_4_icon,
        )
        private val ROW_TITLE_IDS = intArrayOf(
            R.id.widget_row_1_title,
            R.id.widget_row_2_title,
            R.id.widget_row_3_title,
            R.id.widget_row_4_title,
        )
        private val ROW_SUB_IDS = intArrayOf(
            R.id.widget_row_1_sub,
            R.id.widget_row_2_sub,
            R.id.widget_row_3_sub,
            R.id.widget_row_4_sub,
        )
        private val ROW_PRIMARY_IDS = intArrayOf(
            R.id.widget_row_1_primary,
            R.id.widget_row_2_primary,
            R.id.widget_row_3_primary,
            R.id.widget_row_4_primary,
        )
        private val ROW_DELTA_IDS = intArrayOf(
            R.id.widget_row_1_delta,
            R.id.widget_row_2_delta,
            R.id.widget_row_3_delta,
            R.id.widget_row_4_delta,
        )

        fun updateFromApp(
            context: Context,
            market: MarketOverview? = null,
            pools: List<PoolRadarItem> = emptyList(),
        ) {
            val appCtx = context.applicationContext
            val store = GuardAlertStore(appCtx)
            val catalogEntries = buildList {
                if (market != null && market.solPriceUsd > 0.0) {
                    add(
                        WidgetTokenEntry(
                            mint = NATIVE_SOL_MINT,
                            symbol = "SOL",
                            name = "Solana",
                            imageUrl = market.solImageUrl,
                            priceUsd = market.solPriceUsd,
                            change24hPct = market.solChange24h,
                        ),
                    )
                }
                pools.forEach { p ->
                    if (p.tokenAddress.length in 32..44 && p.priceUsd > 0.0) {
                        add(
                            WidgetTokenEntry(
                                mint = p.tokenAddress,
                                symbol = p.symbol,
                                name = p.name,
                                imageUrl = p.imageUrl,
                                priceUsd = p.priceUsd,
                                change24hPct = p.priceChange24h,
                            ),
                        )
                    }
                }
            }
            if (catalogEntries.isNotEmpty()) {
                store.saveWidgetTokenCatalog(catalogEntries)
            }
            widgetScope.launch {
                syncAndRenderAll(appCtx, forceNetwork = false)
            }
        }

        fun syncOwnWalletToWidget(
            context: Context,
            address: String,
            cluster: String,
            skrDomain: String?,
            xray: WalletXrayResult,
        ) {
            val appCtx = context.applicationContext
            val store = GuardAlertStore(appCtx)
            val cleanHoldings = xray.holdings
                .filter { !it.isSpamOrDust && it.balance > 0.0 }
                .sortedByDescending { it.valueUsd }
                .map { h ->
                    WidgetTokenEntry(
                        mint = h.mint,
                        symbol = h.symbol,
                        name = h.name,
                        imageUrl = h.imageUrl,
                        priceUsd = h.priceUsd,
                        change24hPct = h.priceChange24h,
                        balance = h.balance,
                        valueUsd = h.valueUsd,
                    )
                }
            val snap = CachedWalletWidgetSnapshot(
                address = address,
                cluster = cluster,
                skrDomain = skrDomain,
                totalValueUsd = xray.totalValueUsd,
                change24hUsd = xray.change24hUsd,
                change24hPct = xray.change24hPct,
                totalHoldingCount = cleanHoldings.size,
                holdings = cleanHoldings.take(6),
                updatedAtMs = System.currentTimeMillis(),
            )
            store.saveCachedWalletWidgetSnapshot(snap)
            widgetScope.launch {
                syncAndRenderAll(appCtx, forceNetwork = false)
            }
        }

        fun triggerImmediateSync(context: Context, forceNetwork: Boolean = true) {
            val appCtx = context.applicationContext
            widgetScope.launch {
                syncAndRenderAll(appCtx, forceNetwork = forceNetwork)
            }
        }

        suspend fun syncAndRenderAll(context: Context, forceNetwork: Boolean) = syncMutex.withLock {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, VigilHomeWidgetProvider::class.java))
            if (ids.isEmpty()) return@withLock

            val store = GuardAlertStore(context)
            val secStore = AppSecurityStore(context)
            val currency = secStore.loadDisplayCurrency()
            val hideBalances = secStore.isHideBalances()
            val fxRate = store.loadUsdToFiatRates()[currency.code]
                ?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val api = VigilApiClient()
            val proxyUrl = store.loadProxyUrl()
            val connectedAddr = store.loadConnectedWalletAddress()
            val cluster = store.loadSolanaCluster()
            val mode = store.loadWidgetMode()

            val isPortfolioMode = when (mode) {
                WidgetDisplayMode.PORTFOLIO -> true
                WidgetDisplayMode.WATCHLIST -> false
                WidgetDisplayMode.AUTO -> connectedAddr != null
            }

            if (isPortfolioMode && connectedAddr != null) {
                var snapshot = store.loadCachedWalletWidgetSnapshot(connectedAddr, cluster)
                if (forceNetwork || snapshot == null) {
                    runCatching {
                        val liveXray = api.scanWalletXray(proxyUrl, connectedAddr, cluster)
                        val cleanHoldings = liveXray.holdings
                            .filter { !it.isSpamOrDust && it.balance > 0.0 }
                            .sortedByDescending { it.valueUsd }
                            .map { h ->
                                WidgetTokenEntry(
                                    mint = h.mint,
                                    symbol = h.symbol,
                                    name = h.name,
                                    imageUrl = h.imageUrl,
                                    priceUsd = h.priceUsd,
                                    change24hPct = h.priceChange24h,
                                    balance = h.balance,
                                    valueUsd = h.valueUsd,
                                )
                            }
                        val updated = CachedWalletWidgetSnapshot(
                            address = connectedAddr,
                            cluster = cluster,
                            skrDomain = snapshot?.skrDomain,
                            totalValueUsd = liveXray.totalValueUsd,
                            change24hUsd = liveXray.change24hUsd,
                            change24hPct = liveXray.change24hPct,
                            totalHoldingCount = cleanHoldings.size,
                            holdings = cleanHoldings.take(6),
                            updatedAtMs = System.currentTimeMillis(),
                        )
                        store.saveCachedWalletWidgetSnapshot(updated)
                        snapshot = updated
                    }
                }

                // If wallet has $0 and 0 tokens in AUTO mode, enrich watched fallback tokens so widget stays useful
                val fallbackWatched = if (snapshot?.holdings.isNullOrEmpty() && mode == WidgetDisplayMode.AUTO) {
                    loadLiveWatchedEntries(store, api, proxyUrl, forceNetwork)
                } else {
                    emptyList()
                }

                val preloadedRows = (snapshot?.holdings.orEmpty().take(3) + fallbackWatched.take(2)).distinctBy { it.mint }
                val iconCache = preloadedRows.associate { row ->
                    row.mint to resolveCircularTokenBitmap(context, row.mint, row.symbol, row.imageUrl)
                }

                ids.forEach { widgetId ->
                    val maxH = mgr.getAppWidgetOptions(widgetId)
                        ?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 220) ?: 220
                    val maxRows = if (maxH in 1..175) 2 else 3
                    val views = buildPortfolioViews(
                        context = context,
                        address = connectedAddr,
                        cluster = cluster,
                        snapshot = snapshot,
                        fallbackWatched = fallbackWatched,
                        maxRows = maxRows,
                        currency = currency,
                        fxRate = fxRate,
                        hideBalances = hideBalances,
                        iconCache = iconCache,
                    )
                    mgr.updateAppWidget(widgetId, views)
                }
                return@withLock
            }

            // Watchlist mode (or PORTFOLIO mode when wallet is currently disconnected)
            val watchedEntries = loadLiveWatchedEntries(store, api, proxyUrl, forceNetwork)
            val disconnectedPortfolioPrompt = mode == WidgetDisplayMode.PORTFOLIO && connectedAddr == null
            val iconCache = watchedEntries.take(4).associate { row ->
                row.mint to resolveCircularTokenBitmap(context, row.mint, row.symbol, row.imageUrl)
            }

            ids.forEach { widgetId ->
                val maxH = mgr.getAppWidgetOptions(widgetId)
                    ?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 220) ?: 220
                val maxRows = if (maxH in 1..175) 3 else 4
                val views = buildWatchlistViews(
                    context = context,
                    entries = watchedEntries,
                    disconnectedPortfolioPrompt = disconnectedPortfolioPrompt,
                    maxRows = maxRows,
                    currency = currency,
                    fxRate = fxRate,
                    iconCache = iconCache,
                )
                mgr.updateAppWidget(widgetId, views)
            }
        }

        private suspend fun loadLiveWatchedEntries(
            store: GuardAlertStore,
            api: VigilApiClient,
            proxyUrl: String,
            forceNetwork: Boolean,
        ): List<WidgetTokenEntry> {
            val watchMints = store.resolveEffectiveWidgetWatchMints()
            var catalog = store.loadWidgetTokenCatalog()
            val missingAny = watchMints.any { catalog[it]?.priceUsd?.let { p -> p > 0.0 } != true }

            if ((forceNetwork || missingAny) && watchMints.isNotEmpty()) {
                runCatching {
                    val snaps = api.fetchMultiTokenSnapshots(proxyUrl, watchMints, "mainnet")
                    if (snaps.isNotEmpty()) {
                        val fresh = snaps.values.map { s ->
                            val prev = catalog[s.mint]
                            WidgetTokenEntry(
                                mint = s.mint,
                                symbol = s.symbol ?: prev?.symbol ?: s.mint.take(4).uppercase(),
                                name = s.name ?: prev?.name ?: s.symbol ?: "Solana Token",
                                imageUrl = s.imageUrl ?: prev?.imageUrl,
                                priceUsd = s.priceUsd,
                                change24hPct = s.priceChange24h,
                            )
                        }
                        store.saveWidgetTokenCatalog(fresh)
                        catalog = store.loadWidgetTokenCatalog()
                    }
                }
            }

            return watchMints.mapNotNull { mint ->
                catalog[mint] ?: if (mint == NATIVE_SOL_MINT) {
                    WidgetTokenEntry(
                        mint = NATIVE_SOL_MINT,
                        symbol = "SOL",
                        name = "Solana",
                        imageUrl = null,
                        priceUsd = 0.0,
                        change24hPct = 0.0,
                    )
                } else {
                    null
                }
            }
        }

        private fun buildPortfolioViews(
            context: Context,
            address: String,
            cluster: String,
            snapshot: CachedWalletWidgetSnapshot?,
            fallbackWatched: List<WidgetTokenEntry>,
            maxRows: Int,
            currency: DisplayCurrency,
            fxRate: Double,
            hideBalances: Boolean,
            iconCache: Map<String, Bitmap>,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_vigil_home)
            val identityLabel = snapshot?.skrDomain?.takeIf { it.isNotBlank() }
                ?: PriceFormatter.shortAddress(address, 4, 4)

            views.setTextViewText(R.id.widget_title, identityLabel)
            views.setViewVisibility(
                R.id.widget_devnet_badge,
                if (cluster == "devnet") View.VISIBLE else View.GONE,
            )
            views.setViewVisibility(R.id.widget_portfolio_hero, View.VISIBLE)

            val totalVal = snapshot?.totalValueUsd ?: 0.0
            val deltaPct = snapshot?.change24hPct ?: 0.0
            val deltaUsd = snapshot?.change24hUsd ?: 0.0
            val isUp = deltaPct >= 0.0
            val signedDollar = if (!hideBalances && abs(deltaUsd) >= 0.01) {
                val prefix = if (deltaUsd >= 0.0) "+" else "-"
                " ($prefix${PriceFormatter.formatCompactDisplay(abs(deltaUsd), currency, fxRate)})"
            } else {
                ""
            }
            views.setTextViewText(
                R.id.widget_total_value,
                PriceFormatter.formatDisplayPrice(totalVal, currency, fxRate, masked = hideBalances),
            )
            views.setTextViewText(
                R.id.widget_total_delta,
                "${PriceFormatter.formatSignedPct(deltaPct)}$signedDollar",
            )
            views.setTextColor(
                R.id.widget_total_delta,
                Color.parseColor(if (isUp) "#2DD48F" else "#F25C69"),
            )
            views.setInt(
                R.id.widget_total_delta,
                "setBackgroundResource",
                if (isUp) R.drawable.widget_delta_up_bg else R.drawable.widget_delta_down_bg,
            )

            val holdings = snapshot?.holdings.orEmpty()
            val showingFallbackWatched = holdings.isEmpty() && fallbackWatched.isNotEmpty()
            val displayRows = if (holdings.isNotEmpty()) {
                holdings.take(maxRows)
            } else {
                fallbackWatched.take(maxRows.coerceAtMost(2))
            }

            if (displayRows.isEmpty()) {
                views.setViewVisibility(R.id.widget_empty_state, View.VISIBLE)
                views.setViewVisibility(R.id.widget_rows_container, View.GONE)
                views.setTextViewText(
                    R.id.widget_empty_state,
                    "No tokens held on ${if (cluster == "devnet") "Devnet" else "Mainnet"} yet.",
                )
            } else {
                views.setViewVisibility(R.id.widget_empty_state, View.GONE)
                views.setViewVisibility(R.id.widget_rows_container, View.VISIBLE)
            }

            bindTokenRows(
                context = context,
                views = views,
                rows = displayRows,
                isPortfolioHoldings = !showingFallbackWatched,
                currency = currency,
                fxRate = fxRate,
                hideBalances = hideBalances,
                iconCache = iconCache,
            )

            val extraHoldings = ((snapshot?.totalHoldingCount ?: holdings.size) - displayRows.size).coerceAtLeast(0)
            val footerLeft = when {
                showingFallbackWatched -> "Empty wallet, showing watched tokens"
                extraHoldings > 0 -> "+$extraHoldings more in wallet"
                else -> "Data by CoinGecko"
            }
            views.setTextViewText(R.id.widget_footer_left, footerLeft)
            views.setTextViewText(
                R.id.widget_footer_time,
                formatUpdatedTime(snapshot?.updatedAtMs ?: System.currentTimeMillis()),
            )

            wireHeaderAndRootIntents(context, views, primaryTab = "VAULT")
            return views
        }

        private fun buildWatchlistViews(
            context: Context,
            entries: List<WidgetTokenEntry>,
            disconnectedPortfolioPrompt: Boolean,
            maxRows: Int,
            currency: DisplayCurrency,
            fxRate: Double,
            iconCache: Map<String, Bitmap>,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_vigil_home)
            views.setTextViewText(
                R.id.widget_title,
                if (disconnectedPortfolioPrompt) "Connect wallet" else "Watched tokens",
            )
            views.setViewVisibility(R.id.widget_devnet_badge, View.GONE)
            views.setViewVisibility(R.id.widget_portfolio_hero, View.GONE)

            val visible = entries.take(maxRows)
            if (visible.isEmpty()) {
                views.setViewVisibility(R.id.widget_empty_state, View.VISIBLE)
                views.setViewVisibility(R.id.widget_rows_container, View.GONE)
                views.setTextViewText(
                    R.id.widget_empty_state,
                    "Tap Edit to pick Solana tokens to monitor on your home screen.",
                )
            } else {
                views.setViewVisibility(R.id.widget_empty_state, View.GONE)
                views.setViewVisibility(R.id.widget_rows_container, View.VISIBLE)
            }

            bindTokenRows(
                context = context,
                views = views,
                rows = visible,
                isPortfolioHoldings = false,
                currency = currency,
                fxRate = fxRate,
                hideBalances = false,
                iconCache = iconCache,
            )

            views.setTextViewText(
                R.id.widget_footer_left,
                if (disconnectedPortfolioPrompt) "Tap header to connect wallet" else "Data by CoinGecko",
            )
            views.setTextViewText(
                R.id.widget_footer_time,
                formatUpdatedTime(System.currentTimeMillis()),
            )

            wireHeaderAndRootIntents(
                context = context,
                views = views,
                primaryTab = if (disconnectedPortfolioPrompt) "VAULT" else "MARKETS",
            )
            return views
        }

        private fun bindTokenRows(
            context: Context,
            views: RemoteViews,
            rows: List<WidgetTokenEntry>,
            isPortfolioHoldings: Boolean,
            currency: DisplayCurrency,
            fxRate: Double,
            hideBalances: Boolean,
            iconCache: Map<String, Bitmap>,
        ) {
            for (idx in 0 until 4) {
                val containerId = ROW_CONTAINER_IDS[idx]
                val row = rows.getOrNull(idx)
                if (row == null) {
                    views.setViewVisibility(containerId, View.GONE)
                    continue
                }
                views.setViewVisibility(containerId, View.VISIBLE)
                val iconBmp = iconCache[row.mint] ?: resolveCircularTokenBitmap(context, row.mint, row.symbol, row.imageUrl)
                views.setImageViewBitmap(ROW_ICON_IDS[idx], iconBmp)
                views.setTextViewText(ROW_TITLE_IDS[idx], row.symbol)

                val subText = if (isPortfolioHoldings && row.balance != null) {
                    if (hideBalances) "${PriceFormatter.MASKED_SHORT} ${row.symbol}"
                    else "${PriceFormatter.formatTokenQty(row.balance)} ${row.symbol}"
                } else {
                    row.name
                }
                views.setTextViewText(ROW_SUB_IDS[idx], subText)

                val primaryVal = if (isPortfolioHoldings && row.valueUsd != null) {
                    PriceFormatter.formatDisplayPrice(row.valueUsd, currency, fxRate, masked = hideBalances)
                } else if (row.priceUsd > 0.0) {
                    PriceFormatter.formatDisplayPrice(row.priceUsd, currency, fxRate)
                } else {
                    "--"
                }
                views.setTextViewText(ROW_PRIMARY_IDS[idx], primaryVal)

                val isUp = row.change24hPct >= 0.0
                views.setTextViewText(
                    ROW_DELTA_IDS[idx],
                    PriceFormatter.formatSignedPct(row.change24hPct),
                )
                views.setTextColor(
                    ROW_DELTA_IDS[idx],
                    Color.parseColor(if (isUp) "#2DD48F" else "#F25C69"),
                )

                val tokenIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(NotificationHelper.EXTRA_OPEN_MINT, row.mint)
                }
                val tokenPi = PendingIntent.getActivity(
                    context,
                    200 + idx,
                    tokenIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(containerId, tokenPi)
            }
            for (divIdx in ROW_DIVIDER_IDS.indices) {
                val showDivider = rows.size > divIdx + 1
                views.setViewVisibility(
                    ROW_DIVIDER_IDS[divIdx],
                    if (showDivider) View.VISIBLE else View.GONE,
                )
            }
        }

        private fun wireHeaderAndRootIntents(
            context: Context,
            views: RemoteViews,
            primaryTab: String,
        ) {
            val mainIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationHelper.EXTRA_OPEN_TAB, primaryTab)
            }
            val mainPi = PendingIntent.getActivity(
                context,
                100,
                mainIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val editIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationHelper.EXTRA_OPEN_TAB, "WIDGET_CONFIG")
            }
            val editPi = PendingIntent.getActivity(
                context,
                102,
                editIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val refreshIntent = Intent(context, VigilWidgetActionReceiver::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                103,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            views.setOnClickPendingIntent(R.id.widget_root, mainPi)
            views.setOnClickPendingIntent(R.id.widget_header_tap, mainPi)
            views.setOnClickPendingIntent(R.id.widget_portfolio_hero, mainPi)
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)
            views.setOnClickPendingIntent(R.id.widget_edit_btn, editPi)
        }

        private fun formatUpdatedTime(tsMs: Long): String {
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            return "Updated ${fmt.format(Date(tsMs))}"
        }

        private fun bundledDrawableForSymbol(symbol: String): Int? =
            when (symbol.trim().trimStart('$').uppercase(Locale.US)) {
                "SOL", "WSOL" -> R.drawable.token_sol
                "USDC" -> R.drawable.token_usdc
                "USDT" -> R.drawable.token_usdt
                "JUP" -> R.drawable.token_jup
                "BONK" -> R.drawable.token_bonk
                "SKR" -> R.drawable.token_skr
                "WIF" -> R.drawable.token_wif
                "JTO" -> R.drawable.token_jto
                "PYTH" -> R.drawable.token_pyth
                "RAY" -> R.drawable.token_ray
                "ORCA" -> R.drawable.token_orca
                "POPCAT" -> R.drawable.token_popcat
                "PENGU" -> R.drawable.token_pengu
                "FARTCOIN" -> R.drawable.token_fartcoin
                "TRUMP" -> R.drawable.token_trump
                else -> null
            }

        private fun resolveCircularTokenBitmap(
            context: Context,
            mint: String,
            symbol: String,
            imageUrl: String?,
        ): Bitmap {
            bundledDrawableForSymbol(symbol)?.let { resId ->
                val raw = runCatching { BitmapFactory.decodeResource(context.resources, resId) }.getOrNull()
                if (raw != null) {
                    return try {
                        cropCircleBitmap(raw)
                    } finally {
                        if (!raw.isRecycled) raw.recycle()
                    }
                }
            }

            val safeKey = mint.replace(Regex("[^A-Za-z0-9]"), "").take(36).ifBlank { symbol.take(8) }
            val cacheDir = File(context.cacheDir, "widget_icons").apply { mkdirs() }
            val cachedFile = File(cacheDir, "$safeKey.png")
            if (cachedFile.exists() && cachedFile.length() > 64) {
                val cached = runCatching { BitmapFactory.decodeFile(cachedFile.absolutePath) }.getOrNull()
                if (cached != null) return cached
            }

            if (!imageUrl.isNullOrBlank() && imageUrl.startsWith("http")) {
                val downloaded = runCatching {
                    val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3_500
                        readTimeout = 3_500
                        setRequestProperty("User-Agent", "VIGIL-Widget/1.0")
                    }
                    try {
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
                if (downloaded != null) {
                    val circular = try {
                        cropCircleBitmap(downloaded)
                    } finally {
                        if (!downloaded.isRecycled) downloaded.recycle()
                    }
                    runCatching {
                        FileOutputStream(cachedFile).use { out ->
                            circular.compress(Bitmap.CompressFormat.PNG, 95, out)
                        }
                    }
                    return circular
                }
            }

            return buildMonogramBitmap(symbol)
        }

        private fun cropCircleBitmap(source: Bitmap): Bitmap {
            val scaled = Bitmap.createScaledBitmap(source, ICON_PX, ICON_PX, true)
            val output = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(output)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
                val r = ICON_PX / 2f
                canvas.drawCircle(r, r, r, paint)
            } finally {
                if (scaled !== source && !scaled.isRecycled) scaled.recycle()
            }
            return output
        }

        private fun buildMonogramBitmap(symbol: String): Bitmap {
            val output = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val r = ICON_PX / 2f
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1C1A18")
                style = Paint.Style.FILL
            }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2E2B27")
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawCircle(r, r, r - 1f, fillPaint)
            canvas.drawCircle(r, r, r - 1f, strokePaint)

            val initial = symbol.trim().trimStart('$').firstOrNull()?.uppercaseChar()?.toString() ?: "T"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F5F2EB")
                textSize = 26f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val y = r - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(initial, r, y, textPaint)
            return output
        }
    }
}
