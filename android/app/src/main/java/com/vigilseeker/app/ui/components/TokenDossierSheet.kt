package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.CryptoNewsArticle
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.OhlcvPoint
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.RoundTripSimResult
import com.vigilseeker.app.data.SecurityCheckItem
import com.vigilseeker.app.data.SecurityCheckStatus
import com.vigilseeker.app.data.SourcesHealth
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.TokenClusterMapResult
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.ExitPlanEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale
import kotlin.math.abs

private enum class DossierSubTab(val label: String) {
    SAFETY("Safety"),
    HOLDERS("Holders"),
    TRADES("Trades"),
    NEWS("News"),
}

private val DossierEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Full-bleed Deep Token Detail & Safety Audit — rebuilt from full-res teardowns of:
 * DEX Screener (s02/s03), GeckoTerminal (s01/s04), Phantom (s03), Robinhood (s01),
 * WHOOP (s02/s03), and Solflare (s04):
 * - Open borderless scrubbable chart directly on #0B0A09 OLED canvas
 * - Unified Market & Pool matrix (Market cap | Liquidity | 24h volume + venue/age + 5m/1h/6h/24h + Buys/Sells)
 * - Bespoke CNC-machined etched metallic Safety Seal + WHOOP-style ring + Round-Trip Exit simulation
 * - Single grouped WHOOP 3-bar security check card + collapsible clean Data sources (ZERO raw ok/unavailable dump!)
 * - Underlined editorial sub-tabs (Safety | Holders | Trades) with Signal Vermilion indicator
 */
@Composable
fun TokenDossierSheet(
    pool: PoolRadarItem?,
    audit: TokenAuditResult?,
    tokenNews: List<CryptoNewsArticle> = emptyList(),
    isLoadingTokenNews: Boolean = false,
    liveTick: LivePriceTick?,
    activeAddress: String?,
    activeTimeframe: ChartTimeframe,
    isStarred: Boolean,
    alertsCountForToken: Int,
    heldBalance: Double? = null,
    activeExitPlan: ExitPlan? = null,
    watchedAddressesLower: Set<String> = emptySet(),
    ownWalletAddressLower: String? = null,
    displayCurrency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    isLoading: Boolean,
    error: String?,
    detectedAsWallet: Boolean,
    openedFromScan: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onToggleStar: (mint: String, symbol: String) -> Unit,
    onCopyAddress: (String) -> Unit,
    onSelectTimeframe: (ChartTimeframe) -> Unit,
    onOpenBuySheet: () -> Unit,
    onOpenAlertSheet: (AlertTokenPreset) -> Unit,
    onOpenExitPlan: (AlertTokenPreset, ExitPlan?) -> Unit,
    onWatchWalletAddress: (address: String, suggestedLabel: String?) -> Unit = { _, _ -> },
    onCheckAsWallet: (String) -> Unit,
    onSendSolToAddress: (String) -> Unit,
    onOpenOfficialMint: (String) -> Unit = {},
    clusterMap: TokenClusterMapResult? = null,
    isLoadingClusterMap: Boolean = false,
    clusterMapError: String? = null,
    onLoadClusterMap: (Boolean) -> Unit = {},
    onTraceHolderFlow: (String) -> Unit = {},
    onOpenFullScreenClusterMap: (mint: String, symbol: String, name: String) -> Unit = { _, _, _ -> },
) {
    val ctx = LocalContext.current
    val mint = audit?.tokenAddress ?: pool?.tokenAddress ?: activeAddress.orEmpty()
    val symbol = audit?.symbol ?: pool?.symbol ?: if (isLoading) "" else "TOKEN"
    val rawName = audit?.name ?: pool?.name ?: ""
    val cleanName = rawName.substringBefore(" / ").substringBefore("/").trim()
    val imageUrl = audit?.imageUrl ?: pool?.imageUrl

    var subTab by remember(mint) { mutableStateOf(DossierSubTab.SAFETY) }
    var scrubbedPoint by remember(mint, activeTimeframe) { mutableStateOf<OhlcvPoint?>(null) }
    var showSourcesExpanded by remember(mint) { mutableStateOf(false) }
    var whalesOnly by remember(mint) { mutableStateOf(false) }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 1. Clean Top Header (48dp touch targets, unified VIGIL vectors)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLoading && audit == null && pool == null) {
                    VigilSkeletonBox(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        VigilSkeletonBox(modifier = Modifier.width(96.dp).height(16.dp), shape = RoundedCornerShape(4.dp))
                        VigilSkeletonBox(modifier = Modifier.width(124.dp).height(11.dp), shape = RoundedCornerShape(4.dp))
                    }
                } else {
                    VigilTokenAvatar(
                        symbol = symbol.ifBlank { "SPL" },
                        imageUrl = imageUrl,
                        size = 40.dp,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    val isVerifiedAsset = !pool?.coingeckoCoinId.isNullOrBlank() ||
                        (audit?.coingeckoGlobalPriceUsd != null && audit.riskLevel != RiskLevel.CRITICAL)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = cleanName.ifBlank { symbol.ifBlank { "Token" } },
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isVerifiedAsset) {
                                Image(
                                    painter = painterResource(R.drawable.ic_verified_badge),
                                    contentDescription = "Verified on CoinGecko",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = mint.isNotBlank()) {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Solana Mint", mint))
                                    HapticEngine.pulseTick(ctx)
                                    onCopyAddress(mint)
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            Text(
                                text = "${symbol.uppercase()}, ${PriceFormatter.shortAddress(mint, 5, 4)}",
                                color = VigilPalette.InkMuted,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 11.sp,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = "Copy contract address",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }

                if (mint.isNotBlank() && (!isLoading || audit != null || pool != null)) {
                    IconButton(onClick = {
                        HapticEngine.pulseTick(ctx)
                        onToggleStar(mint, symbol.ifBlank { "TOKEN" })
                    }) {
                        Icon(
                            painter = painterResource(if (isStarred) R.drawable.ic_v_star_filled else R.drawable.ic_v_star),
                            contentDescription = if (isStarred) "Remove from watchlist" else "Add to watchlist",
                            tint = if (isStarred) VigilPalette.Volt else VigilPalette.InkSecondary,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

            when {
                isLoading && audit == null && pool == null -> {
                    DossierSkeletonBody(modifier = Modifier.weight(1f))
                }

                detectedAsWallet && mint.isNotBlank() -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        VexMascot(
                            mood = VexMood.CALM,
                            size = 108.dp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Solana wallet address",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = PriceFormatter.shortAddress(mint, 8, 8),
                            color = VigilPalette.InkSecondary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(22.dp))
                        Button(
                            onClick = { onCheckAsWallet(mint) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(VigilRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_nav_wallet), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Inspect wallet holdings", fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.sm),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(RoundedCornerShape(VigilRadius.sm))
                                .clickable { onSendSolToAddress(mint) },
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_send), contentDescription = null, tint = VigilPalette.InkPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Send SOL", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                error != null && audit == null && pool == null -> {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        VexMascot(mood = VexMood.OFFLINE, size = 92.dp)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Could not load token details",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = error,
                            color = VigilPalette.InkSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onRetry,
                            shape = RoundedCornerShape(VigilRadius.sm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                        ) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                else -> {
                    val priceUsd = scrubbedPoint?.closeUsd
                        ?: liveTick?.priceUsd?.takeIf { it > 0 }
                        ?: audit?.priceUsd?.takeIf { it > 0 }
                        ?: pool?.priceUsd
                        ?: 0.0
                    val change24h = liveTick?.change24h ?: audit?.priceChange24h ?: pool?.priceChange24h ?: 0.0
                    val change5m = audit?.priceChange5m ?: pool?.priceChange5m ?: 0.0
                    val change1h = audit?.priceChange1h ?: pool?.priceChange1h ?: 0.0
                    val change6h = audit?.priceChange6h ?: pool?.priceChange6h ?: 0.0
                    val liqUsd = audit?.totalLiquidityUsd ?: pool?.liquidityUsd ?: 0.0
                    val volUsd = audit?.volume24hUsd ?: pool?.volume24hUsd ?: 0.0
                    val fdvUsd = audit?.fdvUsd ?: pool?.fdvUsd ?: 0.0
                    val buys1h = audit?.buys1h ?: pool?.buys1h ?: 0
                    val sells1h = audit?.sells1h ?: pool?.sells1h ?: 0
                    val dexName = pool?.dexName?.takeIf { it.isNotBlank() }
                        ?: audit?.topPools?.firstOrNull()?.dexName?.takeIf { it.isNotBlank() }
                    val poolAgeHours = pool?.poolAgeHours
                    val riskLevel = audit?.riskLevel ?: pool?.riskLevel ?: RiskLevel.LOW
                    val riskScore = audit?.riskScore ?: pool?.riskScore ?: 0
                    val ohlcvPoints = audit?.ohlcvPoints.orEmpty()
                    val fallbackClose = audit?.ohlcvClose?.takeIf { it.size >= 2 } ?: pool?.sparkline.orEmpty()

                    val failedChecksById = audit?.securityChecks
                        .orEmpty()
                        .filter { it.status == SecurityCheckStatus.FAIL }
                        .associateBy { it.id }

                    val criticalReasons = buildList {
                        if (audit?.roundTripSim?.honeypotSuspected == true || audit?.security?.isHoneypot?.equals("yes", true) == true) {
                            add("Live round-trip sell simulation failed or lost 45% or more on exit.")
                        } else if ((audit?.roundTripSim?.roundTripLossPct ?: 0.0) >= 25.0) {
                            add("Simulating a 0.1 SOL exit loses ${String.format(Locale.US, "%.1f", audit?.roundTripSim?.roundTripLossPct)}%.")
                        } else if (failedChecksById["roundtrip_exit"] != null) {
                            add(failedChecksById.getValue("roundtrip_exit").detail)
                        }
                        failedChecksById["liquidity"]?.takeIf {
                            it.title.contains("Spoofed", ignoreCase = true)
                        }?.let { add(it.detail) }
                        if (failedChecksById["mint_authority"] != null) {
                            add("Mint authority is active on an unverified token. Creator can print new supply.")
                        }
                        if (failedChecksById["freeze_authority"] != null) {
                            add("Freeze authority is active on an unverified token. Creator can lock holder wallets.")
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        // Conditional High-Severity Threat Callout (full 1dp Crimson border, bespoke mini seal)
                        if (criticalReasons.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.DangerDiffTint,
                                border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.55f)),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    VigilSafetySealImage(riskLevel = RiskLevel.CRITICAL, size = 44.dp)
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = "Critical security warning",
                                            color = VigilPalette.Danger,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                        )
                                        criticalReasons.forEach { reason ->
                                            Text(
                                                text = reason,
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Impersonator / Fake Canonical Clone Side-by-Side Comparison Card
                        audit?.impersonatorOf?.let { imp ->
                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.DangerDiffTint,
                                border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        VexMascot(
                                            mood = VexMood.ALERT,
                                            size = 42.dp,
                                            interactive = false,
                                            showShadow = false,
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "Unverified ${imp.symbol} lookalike contract",
                                                color = VigilPalette.Danger,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                            )
                                            Text(
                                                text = imp.reason.ifBlank {
                                                    "This contract copies ${imp.symbol} (${imp.name}) but does not match the official Solana mint."
                                                },
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 12.sp,
                                                lineHeight = 16.5.sp,
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = VigilPalette.Canvas.copy(alpha = 0.72f),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Text(
                                                    text = "This token",
                                                    color = VigilPalette.Danger,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = "Liq ${PriceFormatter.formatCompactUsd(liqUsd)}",
                                                    color = VigilPalette.InkPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = "MCap ${if (fdvUsd > 0) PriceFormatter.formatCompactUsd(fdvUsd) else "--"}",
                                                    color = VigilPalette.InkMuted,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = VigilPalette.SafeSurface,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Text(
                                                    text = "Official ${imp.symbol}",
                                                    color = VigilPalette.Safe,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = "Liq ${PriceFormatter.formatCompactUsd(imp.liquidityUsd)}",
                                                    color = VigilPalette.InkPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = "MCap ${if (imp.fdvUsd > 0) PriceFormatter.formatCompactUsd(imp.fdvUsd) else "--"}",
                                                    color = VigilPalette.InkSecondary,
                                                    fontSize = 11.sp,
                                                )
                                            }
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            onOpenOfficialMint(imp.officialMint)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp),
                                        shape = RoundedCornerShape(11.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VigilPalette.Volt,
                                            contentColor = VigilPalette.OnVolt,
                                        ),
                                    ) {
                                        Text(
                                            text = "Switch to official ${imp.symbol}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Open Sculptural Price Hero + Market Cap Anchor (Phantom / Robinhood rhythm)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                val heroPriceSize = if (displayCurrency.zeroDecimal && priceUsd * usdToFiatRate >= 100_000.0) 30f else 38f
                                if (scrubbedPoint != null) {
                                    Text(
                                        text = PriceFormatter.formatDisplayPrice(
                                            scrubbedPoint!!.closeUsd,
                                            displayCurrency,
                                            usdToFiatRate,
                                        ),
                                        color = VigilPalette.InkPrimary,
                                        style = MaterialTheme.typography.displayMedium.copy(
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = heroPriceSize.sp,
                                            letterSpacing = (-1.1).sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = formatUtcShort(scrubbedPoint!!.timestampSec),
                                        color = VigilPalette.Volt,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                } else {
                                    VigilLivePriceText(
                                        basePriceUsd = priceUsd,
                                        liveTick = liveTick,
                                        fontSizeSp = heroPriceSize,
                                        fontWeight = FontWeight.ExtraBold,
                                        currency = displayCurrency,
                                        usdToFiatRate = usdToFiatRate,
                                    )
                                    val isUp = change24h >= 0.0
                                    val deltaTone = if (isUp) VigilPalette.Safe else VigilPalette.Danger
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        val arrow = if (isUp) "↑" else "↓"
                                        Text(
                                            text = String.format(Locale.US, "%s %.2f%%", arrow, abs(change24h)),
                                            color = deltaTone,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                        Text(
                                            text = "24h",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }

                            if (fdvUsd > 0.0) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    VigilSectionOverline(text = "Market cap")
                                    Text(
                                        text = PriceFormatter.formatCompactDisplay(fdvUsd, displayCurrency, usdToFiatRate),
                                        color = VigilPalette.InkPrimary,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                            letterSpacing = (-0.35).sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        // 3. Open Borderless Interactive Scrubbable Chart on pure OLED canvas (Robinhood / Phantom)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val chartColor = if (change24h >= 0) VigilPalette.Safe else VigilPalette.Danger
                            if (ohlcvPoints.size >= 2 || fallbackClose.size >= 2) {
                                VigilInteractiveChart(
                                    points = ohlcvPoints,
                                    fallbackValues = fallbackClose,
                                    lineColor = chartColor,
                                    onScrubChange = { scrubbedPoint = it },
                                    modifier = Modifier.fillMaxWidth().height(176.dp),
                                )
                            } else {
                                VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(176.dp))
                            }

                            // Crisp borderless timeframe strip (active gets single Vermilion container block)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                ChartTimeframe.entries.forEach { tf ->
                                    val selected = activeTimeframe == tf
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(VigilRadius.xs))
                                            .background(if (selected) VigilPalette.VoltContainer else Color.Transparent)
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                onSelectTimeframe(tf)
                                            },
                                    ) {
                                        Text(
                                            text = tf.label,
                                            color = if (selected) VigilPalette.Volt else VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }

                        // 4. Unified Market & Pool Matrix (WHERE Liquidity, DEX Venue & Age Belong! — DEX Screener s02)
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    StatColumn(
                                        "Market cap",
                                        if (fdvUsd > 0) PriceFormatter.formatCompactDisplay(fdvUsd, displayCurrency, usdToFiatRate) else "--",
                                        Alignment.Start,
                                    )
                                    StatColumn(
                                        "Liquidity",
                                        PriceFormatter.formatCompactDisplay(liqUsd, displayCurrency, usdToFiatRate),
                                        Alignment.CenterHorizontally,
                                    )
                                    StatColumn(
                                        "24h volume",
                                        PriceFormatter.formatCompactDisplay(volUsd, displayCurrency, usdToFiatRate),
                                        Alignment.End,
                                    )
                                }

                                if (dexName != null || poolAgeHours != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = dexName ?: "Solana",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        if (poolAgeHours != null) {
                                            Text(
                                                text = "Pool age ${formatPoolAge(poolAgeHours)}",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                                // Joined 4-window momentum strip
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    MomentumCell("5m", change5m)
                                    MomentumCell("1h", change1h)
                                    MomentumCell("6h", change6h)
                                    MomentumCell("24h", change24h)
                                }

                                // Split Buys vs Sells pressure bar
                                if (buys1h + sells1h > 0) {
                                    val totalTx = (buys1h + sells1h).coerceAtLeast(1)
                                    val buyFrac = (buys1h.toFloat() / totalTx.toFloat()).coerceIn(0.06f, 0.94f)
                                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text("Buys 1h: $buys1h", color = VigilPalette.Safe, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            Text("Sells 1h: $sells1h", color = VigilPalette.Danger, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Box(modifier = Modifier.weight(buyFrac).height(6.dp).background(VigilPalette.Safe))
                                            Box(modifier = Modifier.weight(1f - buyFrac).height(6.dp).background(VigilPalette.Danger))
                                        }
                                    }
                                }
                            }
                        }

                        // 5. Bespoke Safety Instrument Bay — CNC Etched Metallic Seal + Open WHOOP Ring + Live Exit Check
                        SafetyInstrumentBay(
                            riskLevel = riskLevel,
                            riskScore = riskScore,
                            liquidityUsd = liqUsd,
                            top10HolderPct = audit?.security?.top10HolderPct,
                            roundTripSim = audit?.roundTripSim,
                            prominent = openedFromScan,
                        )

                        // 5b. Self-Custody Exit Plan Strip (STRICTLY for SPL tokens held in connected wallet!)
                        val ownsThisToken = (heldBalance != null && heldBalance > 0.0) || activeExitPlan != null
                        if (ownsThisToken && mint.isNotBlank() && mint != VigilViewModel.SOL_MINT && priceUsd > 0.0) {
                            val armed = activeExitPlan != null && activeExitPlan.active
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onOpenExitPlan(
                                        AlertTokenPreset(
                                            symbol = symbol,
                                            name = cleanName.ifBlank { symbol },
                                            tokenAddress = mint,
                                            currentPriceUsd = priceUsd,
                                            liquidityUsd = liqUsd,
                                            imageUrl = imageUrl,
                                            sparkline = fallbackClose,
                                        ),
                                        activeExitPlan,
                                    )
                                },
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_risk_verified),
                                            contentDescription = null,
                                            tint = if (armed) VigilPalette.Safe else VigilPalette.Volt,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = if (armed) "Exit plan armed" else "Protect your $symbol position",
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = if (activeExitPlan != null) {
                                                    ExitPlanEvaluator.compactRulesText(activeExitPlan)
                                                } else if (heldBalance != null && heldBalance > 0.0) {
                                                    "Holding ${PriceFormatter.formatTokenQty(heldBalance)} $symbol"
                                                } else {
                                                    "Set TP, SL & rug guard with 1-tap Sell to SOL"
                                                },
                                                color = if (armed) VigilPalette.Safe else VigilPalette.InkSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (armed) VigilPalette.SafeSurface else VigilPalette.VoltContainer,
                                    ) {
                                        Text(
                                            text = if (activeExitPlan != null) "Edit" else "Set up",
                                            color = if (armed) VigilPalette.Safe else VigilPalette.Volt,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // 6. Smooth Spring-Sliding Editorial Sub-Tabs (Safety | Holders | Trades | News)
                        VigilEditorialTabs(
                            tabs = DossierSubTab.entries.map { it.label },
                            selectedIndex = DossierSubTab.entries.indexOf(subTab).coerceAtLeast(0),
                            onSelect = { idx -> subTab = DossierSubTab.entries[idx] },
                            scrollable = false,
                            spacing = 24.dp,
                        )

                        // 7. Sub-Tab Content
                        when (subTab) {
                            DossierSubTab.SAFETY -> {
                                // CoinGecko Fair Price Check (when global CEX index exists)
                                val globalP = audit?.coingeckoGlobalPriceUsd
                                val spread = audit?.dexSpreadPct
                                if (globalP != null && globalP > 0 && spread != null) {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column {
                                                Text(
                                                    text = "CoinGecko fair price check",
                                                    color = VigilPalette.InkPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = "Global index ${PriceFormatter.formatUsdPrice(globalP)}",
                                                    color = VigilPalette.InkMuted,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                            Text(
                                                text = "${if (spread >= 0) "+" else ""}${String.format(Locale.US, "%.2f", spread)}% diff",
                                                color = if (abs(spread) > 3.0) VigilPalette.Caution else VigilPalette.Safe,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.labelLarge,
                                            )
                                        }
                                    }
                                }

                                // Single Grouped WHOOP-Style Security Checks Card (ZERO 6 separate bordered boxes!)
                                val checks = audit?.securityChecks.orEmpty()
                                if (checks.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth().animateContentSize(tween(220, easing = DossierEaseOut)),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            checks.forEachIndexed { idx, chk ->
                                                WhoopSecurityCheckRow(chk)
                                                if (idx < checks.lastIndex) {
                                                    HorizontalDivider(
                                                        color = VigilPalette.Hairline,
                                                        thickness = 0.5.dp,
                                                        modifier = Modifier.padding(horizontal = 14.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (isLoading) {
                                    repeat(4) {
                                        VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(54.dp))
                                    }
                                }

                                // Clean Collapsible Data Sources Row (ZERO raw "ok, unavailable" debug dump!)
                                audit?.sourcesStatus?.let { sources ->
                                    DataSourcesDisclosure(
                                        sources = sources,
                                        expanded = showSourcesExpanded,
                                        onToggle = { showSourcesExpanded = !showSourcesExpanded },
                                    )
                                }
                            }

                            DossierSubTab.HOLDERS -> {
                                if (mint.isNotBlank() && !mint.equals(VigilViewModel.SOL_MINT, ignoreCase = true)) {
                                    TokenClusterBubbleSection(
                                        tokenMint = mint,
                                        tokenSymbol = symbol,
                                        tokenName = cleanName,
                                        clusterMap = clusterMap,
                                        isLoading = isLoadingClusterMap,
                                        errorMessage = clusterMapError,
                                        displayCurrency = displayCurrency,
                                        usdToDisplayRate = usdToFiatRate,
                                        isAddressWatched = { addr -> addr.lowercase(Locale.US) in watchedAddressesLower },
                                        onLoadClusterMap = onLoadClusterMap,
                                        onTraceWalletFlow = onTraceHolderFlow,
                                        onWatchWallet = onWatchWalletAddress,
                                        onOpenFullScreen = onOpenFullScreenClusterMap,
                                    )
                                }
                                audit?.holderDistribution?.let { dist ->
                                    VigilHolderDistributionBar(distribution = dist)
                                }
                                Text(
                                    text = "Top addresses can include DEX liquidity pools, exchange hot wallets, or protocol treasuries.",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                )
                                val holders = audit?.topHolders.orEmpty()
                                if (isLoading && audit == null) {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            repeat(4) {
                                                VigilSkeletonBox(
                                                    modifier = Modifier.fillMaxWidth().height(34.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                )
                                            }
                                        }
                                    }
                                } else if (holders.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 22.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            VexMascot(mood = VexMood.CALM, size = 68.dp, interactive = false, showShadow = false)
                                            Text(
                                                text = "Holder breakdown is unavailable for this token.",
                                                color = VigilPalette.InkSecondary,
                                                fontSize = 13.sp,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                    ) {
                                        Column {
                                            holders.take(10).forEachIndexed { idx, h ->
                                                val holderWatched = h.address.lowercase(Locale.US) in watchedAddressesLower
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                            cm.setPrimaryClip(ClipData.newPlainText("Holder Address", h.address))
                                                            HapticEngine.pulseTick(ctx)
                                                            onCopyAddress(h.address)
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Row(
                                                        modifier = Modifier.weight(1f),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Text(
                                                            text = "#${h.rank}",
                                                            color = VigilPalette.InkMuted,
                                                            fontFamily = VigilFonts.Mono,
                                                            fontSize = 11.sp,
                                                            modifier = Modifier.width(26.dp),
                                                        )
                                                        Column {
                                                            Text(
                                                                text = h.label ?: PriceFormatter.shortAddress(h.address, 6, 5),
                                                                color = VigilPalette.InkPrimary,
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                            if (h.label != null) {
                                                                Text(
                                                                    text = PriceFormatter.shortAddress(h.address, 6, 4),
                                                                    color = VigilPalette.InkMuted,
                                                                    fontFamily = VigilFonts.Mono,
                                                                    fontSize = 10.sp,
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Column(horizontalAlignment = Alignment.End) {
                                                            Text(
                                                                text = String.format(Locale.US, "%.2f%%", h.percentage),
                                                                color = VigilPalette.InkPrimary,
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                style = MaterialTheme.typography.labelLarge,
                                                            )
                                                            if (h.valueUsd > 0) {
                                                                Text(
                                                                    text = PriceFormatter.formatCompactDisplay(h.valueUsd, displayCurrency, usdToFiatRate),
                                                                    color = VigilPalette.InkMuted,
                                                                    fontSize = 11.sp,
                                                                )
                                                            }
                                                        }
                                                        if (ownWalletAddressLower == null || !h.address.equals(ownWalletAddressLower, ignoreCase = true)) {
                                                            Surface(
                                                                onClick = {
                                                                    HapticEngine.pulseTick(ctx)
                                                                    onWatchWalletAddress(
                                                                        h.address,
                                                                        h.label ?: "$symbol Whale #${h.rank}",
                                                                    )
                                                                },
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = if (holderWatched) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                                                            ) {
                                                                Text(
                                                                    text = if (holderWatched) "Watching" else "Watch",
                                                                    color = if (holderWatched) VigilPalette.Safe else VigilPalette.Volt,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                if (idx < holders.take(10).lastIndex) {
                                                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 14.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            DossierSubTab.TRADES -> {
                                val trades = audit?.recentTrades.orEmpty()
                                val whaleCount = remember(trades) { trades.count { it.usdAmount >= 1000.0 } }
                                val visibleTrades = remember(trades, whalesOnly) {
                                    if (whalesOnly) trades.filter { it.usdAmount >= 1000.0 } else trades
                                }
                                if (isLoading && audit == null) {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            repeat(4) {
                                                VigilSkeletonBox(
                                                    modifier = Modifier.fillMaxWidth().height(38.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                )
                                            }
                                        }
                                    }
                                } else if (trades.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 22.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            VexMascot(mood = VexMood.CALM, size = 68.dp, interactive = false, showShadow = false)
                                            Text(
                                                text = "No recent DEX swaps indexed yet.",
                                                color = VigilPalette.InkSecondary,
                                                fontSize = 13.sp,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                whalesOnly = false
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (!whalesOnly) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                                        ) {
                                            Text(
                                                text = "All swaps (${trades.size})",
                                                color = if (!whalesOnly) VigilPalette.Volt else VigilPalette.InkSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            )
                                        }
                                        Surface(
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                whalesOnly = true
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (whalesOnly) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                                        ) {
                                            Text(
                                                text = "Whales \$1K+ ($whaleCount)",
                                                color = if (whalesOnly) VigilPalette.Volt else VigilPalette.InkSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            )
                                        }
                                    }

                                    if (visibleTrades.isEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(VigilRadius.md),
                                            color = VigilPalette.SurfaceLow,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 22.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                VexMascot(mood = VexMood.CALM, size = 68.dp, interactive = false, showShadow = false)
                                                Text(
                                                    text = "No swaps of \$1,000 or more in recent pool trades.",
                                                    color = VigilPalette.InkSecondary,
                                                    fontSize = 13.sp,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(VigilRadius.md),
                                            color = VigilPalette.SurfaceLow,
                                        ) {
                                            Column {
                                                visibleTrades.take(15).forEachIndexed { idx, tr ->
                                                val isBuy = tr.kind.equals("buy", ignoreCase = true)
                                                val traderWatched = tr.traderAddress.lowercase(Locale.US) in watchedAddressesLower
                                                val tintBg = if (isBuy) VigilPalette.SafeDiffTint.copy(alpha = 0.06f) else VigilPalette.DangerDiffTint.copy(alpha = 0.06f)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(tintBg)
                                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            Text(
                                                                text = if (isBuy) "↑ Buy" else "↓ Sell",
                                                                color = if (isBuy) VigilPalette.Safe else VigilPalette.Danger,
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.Bold,
                                                            )
                                                            Text(
                                                                text = tr.dex,
                                                                color = VigilPalette.InkMuted,
                                                                fontSize = 11.sp,
                                                            )
                                                        }
                                                        Text(
                                                            text = PriceFormatter.shortAddress(tr.traderAddress, 5, 4),
                                                            color = VigilPalette.InkMuted,
                                                            fontFamily = VigilFonts.Mono,
                                                            fontSize = 11.sp,
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text(
                                                                text = PriceFormatter.formatCompactDisplay(tr.usdAmount, displayCurrency, usdToFiatRate),
                                                                color = VigilPalette.InkPrimary,
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                style = MaterialTheme.typography.labelLarge,
                                                            )
                                                            Text(
                                                                text = PriceFormatter.formatLocalRelativeTime(tr.timestampIso),
                                                                color = VigilPalette.InkMuted,
                                                                fontSize = 11.sp,
                                                            )
                                                        }
                                                        if (tr.traderAddress.length in 32..44 &&
                                                            (ownWalletAddressLower == null || !tr.traderAddress.equals(ownWalletAddressLower, ignoreCase = true))
                                                        ) {
                                                            Surface(
                                                                onClick = {
                                                                    HapticEngine.pulseTick(ctx)
                                                                    onWatchWalletAddress(
                                                                        tr.traderAddress,
                                                                        "$symbol Trader",
                                                                    )
                                                                },
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = if (traderWatched) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                                                            ) {
                                                                Text(
                                                                    text = if (traderWatched) "Watching" else "Watch",
                                                                    color = if (traderWatched) VigilPalette.Safe else VigilPalette.Volt,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                if (idx < visibleTrades.take(15).lastIndex) {
                                                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                                                }
                                            }
                                        }
                                    }
                                    }
                                }
                            }

                            DossierSubTab.NEWS -> {
                                when {
                                    isLoadingTokenNews && tokenNews.isEmpty() -> {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            repeat(3) { NewsSkeletonRow(horizontalPadding = 0.dp) }
                                        }
                                    }
                                    tokenNews.isEmpty() -> {
                                        Surface(
                                            shape = RoundedCornerShape(VigilRadius.md),
                                            color = VigilPalette.SurfaceLow,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 22.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                VexMascot(mood = VexMood.CALM, size = 68.dp, interactive = false, showShadow = false)
                                                Text(
                                                    text = "No recent CoinGecko news indexed for ${symbol.ifBlank { "this token" }} yet.",
                                                    color = VigilPalette.InkMuted,
                                                    fontSize = 13.sp,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            tokenNews.forEachIndexed { idx, article ->
                                                NewsCompactArticle(
                                                    article = article,
                                                    showRelatedChips = false,
                                                    horizontalPadding = 0.dp,
                                                )
                                                if (idx < tokenNews.lastIndex) {
                                                    HorizontalDivider(
                                                        color = VigilPalette.Hairline,
                                                        thickness = 0.5.dp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Informational check only. Always review contract details before signing.",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                        CoinGeckoFooter()
                        Spacer(Modifier.height(6.dp))
                    }

                    // 8. Sticky Bottom Action Bar: Swap | Alert | Share (sentence case, one label per intent)
                    Surface(
                        color = VigilPalette.Canvas,
                        border = BorderStroke(0.5.dp, VigilPalette.Hairline),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val isHoneypot = audit?.roundTripSim?.honeypotSuspected == true
                            Button(
                                onClick = onOpenBuySheet,
                                modifier = Modifier.weight(1.35f).height(52.dp),
                                shape = RoundedCornerShape(VigilRadius.sm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isHoneypot) VigilPalette.DangerSurface else VigilPalette.Volt,
                                    contentColor = if (isHoneypot) VigilPalette.Danger else VigilPalette.OnVolt,
                                ),
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_swap), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = if (isHoneypot) "Risky swap" else "Swap",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(VigilRadius.sm))
                                    .clickable {
                                        onOpenAlertSheet(
                                            AlertTokenPreset(
                                                symbol = symbol.ifBlank { "TOKEN" },
                                                name = cleanName.ifBlank { symbol },
                                                tokenAddress = mint,
                                                currentPriceUsd = priceUsd,
                                                liquidityUsd = liqUsd,
                                                imageUrl = imageUrl,
                                                sparkline = fallbackClose,
                                            ),
                                        )
                                    },
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_bell_ping),
                                        contentDescription = null,
                                        tint = VigilPalette.InkPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (alertsCountForToken > 0) "Alerts ($alertsCountForToken)" else "Alert",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(VigilRadius.sm))
                                    .clickable {
                                        val verdict = riskShortWord(riskLevel)
                                        val shareBody = "VIGIL check: $symbol ($verdict)\n" +
                                            "Price: ${PriceFormatter.formatUsdPrice(priceUsd)} (${PriceFormatter.formatSignedPct(change24h)})\n" +
                                            "Market cap: ${PriceFormatter.formatCompactUsd(fdvUsd)}\n" +
                                            "Liquidity: ${PriceFormatter.formatCompactUsd(liqUsd)}\n" +
                                            "CA: $mint"
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareBody)
                                        }
                                        runCatching { ctx.startActivity(Intent.createChooser(send, "Share token check")) }
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_share),
                                        contentDescription = "Share token check",
                                        tint = VigilPalette.InkPrimary,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bespoke VIGIL Safety Instrument Bay:
 * Combines our CNC-machined etched metallic safety seal (Solflare s04 craft) with a clean
 * WHOOP circular score ring (ZERO colliding needle!) and connected live round-trip exit check.
 */
@Composable
private fun SafetyInstrumentBay(
    riskLevel: RiskLevel,
    riskScore: Int,
    liquidityUsd: Double,
    top10HolderPct: Double?,
    roundTripSim: RoundTripSimResult?,
    prominent: Boolean,
) {
    val safetyTone = riskToneColor(riskLevel)
    val healthPct = (100 - riskScore).coerceIn(4, 99)
    var armed by remember(riskLevel, riskScore) { mutableStateOf(false) }
    LaunchedEffect(riskLevel, riskScore) { armed = true }
    val ringSweep by animateFloatAsState(
        targetValue = if (armed) (healthPct / 100f) * 280f else 18f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "safety_ring_sweep",
    )

    Surface(
        shape = RoundedCornerShape(VigilRadius.lg),
        color = VigilPalette.SurfaceLow,
        border = if (prominent || riskLevel == RiskLevel.HIGH || riskLevel == RiskLevel.CRITICAL) {
            BorderStroke(1.dp, safetyTone.copy(alpha = 0.35f))
        } else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Bespoke CNC Metallic Safety Seal wrapped inside an open WHOOP precision arc
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sw = 4.dp.toPx()
                        val inset = sw / 2f + 1.dp.toPx()
                        val sz = Size(size.width - inset * 2f, size.height - inset * 2f)
                        drawArc(
                            color = VigilPalette.SurfaceHigh,
                            startAngle = 130f,
                            sweepAngle = 280f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = sz,
                            style = Stroke(width = sw, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = safetyTone,
                            startAngle = 130f,
                            sweepAngle = ringSweep,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = sz,
                            style = Stroke(width = sw, cap = StrokeCap.Round),
                        )
                    }
                    VigilSafetySealImage(riskLevel = riskLevel, size = 60.dp)
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = riskHumanHeadline(riskLevel),
                        color = safetyTone,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = riskHumanSummary(riskLevel, liquidityUsd, top10HolderPct),
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }

            // Connected Live Round-Trip Exit Simulation Strip
            roundTripSim?.let { sim ->
                val exitTone = when (sim.verdict) {
                    "CLEAN" -> VigilPalette.Safe
                    "ELEVATED_COST" -> VigilPalette.Caution
                    "HIGH_EXIT_LOSS", "HONEYPOT" -> VigilPalette.Danger
                    else -> VigilPalette.InkMuted
                }
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Exit simulation (0.1 SOL)",
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when {
                                !sim.canSell -> "Cannot sell"
                                sim.roundTripLossPct != null -> "${String.format(Locale.US, "%.2f", sim.roundTripLossPct)}% exit cost"
                                else -> "Checked"
                            },
                            color = exitTone,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Text(
                        text = sim.summary.ifBlank {
                            "Simulated buying 0.1 SOL and selling back immediately via Jupiter."
                        },
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    if (sim.canSell && sim.solBack > 0.0) {
                        Text(
                            text = "0.1000 SOL in  →  ${String.format(Locale.US, "%.4f", sim.solBack)} SOL back  (${sim.routeLabels.take(2).joinToString(" → ").ifBlank { "Jupiter" }})",
                            color = VigilPalette.InkMuted,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WhoopSecurityCheckRow(check: SecurityCheckItem) {
    var expanded by remember(check.id) { mutableStateOf(check.status != SecurityCheckStatus.PASS) }
    val tone = when (check.status) {
        SecurityCheckStatus.PASS -> VigilPalette.Safe
        SecurityCheckStatus.WARN -> VigilPalette.Caution
        SecurityCheckStatus.FAIL -> VigilPalette.Danger
        SecurityCheckStatus.UNKNOWN -> VigilPalette.InkMuted
    }
    val activeBarIndex = when (check.status) {
        SecurityCheckStatus.FAIL -> 0
        SecurityCheckStatus.WARN -> 1
        SecurityCheckStatus.PASS -> 2
        SecurityCheckStatus.UNKNOWN -> -1
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = check.title,
                color = VigilPalette.InkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            // WHOOP-style 3-segment precision bar (Poor | Caution | Clear)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (barIdx in 0..2) {
                    val lit = barIdx == activeBarIndex
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(if (lit) tone else VigilPalette.SurfaceHigh),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_v_chevron_down),
                    contentDescription = null,
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = check.detail,
                color = VigilPalette.InkSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun DataSourcesDisclosure(
    sources: SourcesHealth,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VigilRadius.md))
            .clickable { onToggle() },
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Audit sources (${sources.activeSourceCount}/4)",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_v_chevron_down),
                    contentDescription = "Toggle data sources",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "CoinGecko" to sources.coingecko,
                        "RugCheck" to sources.rugcheck,
                        "Jupiter Shield" to sources.jupiterShield,
                        "DexScreener" to sources.dexscreener,
                    ).forEach { (label, status) ->
                        val ok = status.equals("ok", ignoreCase = true)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = label, color = VigilPalette.InkPrimary, fontSize = 12.sp)
                            Text(
                                text = if (ok) "Checked" else "Unavailable",
                                color = if (ok) VigilPalette.Safe else VigilPalette.InkMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String, align: Alignment.Horizontal) {
    Column(horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        VigilSectionOverline(text = label)
        Text(
            text = value,
            color = VigilPalette.InkPrimary,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = VigilFonts.Display,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun MomentumCell(label: String, pct: Double) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        VigilSectionOverline(text = label)
        Text(
            text = PriceFormatter.formatSignedPct(pct),
            color = if (pct >= 0.0) VigilPalette.Safe else VigilPalette.Danger,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = VigilFonts.Display,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

private fun formatPoolAge(hours: Double): String = when {
    hours < 1.0 -> "${(hours * 60).toInt().coerceAtLeast(1)}m"
    hours < 48.0 -> "${hours.toInt()}h"
    else -> "${(hours / 24.0).toInt()}d"
}

@Composable
private fun DossierSkeletonBody(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VexMascot(mood = VexMood.SCAN, size = 86.dp)
            Text(
                text = "Scanning contract safety and exit liquidity",
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(152.dp))
        VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(104.dp))
        VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(110.dp))
    }
}
