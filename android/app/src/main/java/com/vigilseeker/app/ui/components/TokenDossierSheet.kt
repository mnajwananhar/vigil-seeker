package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vigilseeker.app.R
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.OhlcvPoint
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import java.util.Locale

private enum class DossierTab(val label: String) {
    SECURITY("Security"),
    WHALES("Whales"),
    TRADES("Trades"),
}

@Composable
fun TokenDossierSheet(
    pool: PoolRadarItem?,
    audit: TokenAuditResult?,
    activeTimeframe: ChartTimeframe,
    isLoading: Boolean,
    error: String?,
    isWalletConnected: Boolean,
    onDismiss: () -> Unit,
    onSelectTimeframe: (ChartTimeframe) -> Unit,
    onArmGuard: (String, String, GuardCondition, Double) -> Unit,
    onSignAttestation: (String, Int, RiskLevel) -> Unit,
    onStampOnChain: (String, Int, RiskLevel) -> Unit,
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(DossierTab.SECURITY) }
    var scrubbedPoint by remember(audit?.tokenAddress, activeTimeframe) { mutableStateOf<OhlcvPoint?>(null) }
    var copiedMint by remember { mutableStateOf(false) }

    val symbol = audit?.symbol ?: pool?.symbol ?: "TOKEN"
    val name = audit?.name ?: pool?.name ?: "Solana Asset"
    val mint = audit?.tokenAddress ?: pool?.tokenAddress ?: ""
    val imageUrl = audit?.imageUrl ?: pool?.imageUrl
    val priceUsd = audit?.priceUsd ?: pool?.priceUsd ?: 0.0
    val change24h = audit?.priceChange24h ?: pool?.priceChange24h ?: 0.0
    val liqUsd = audit?.totalLiquidityUsd ?: pool?.liquidityUsd ?: 0.0
    val vol24Usd = audit?.volume24hUsd ?: pool?.volume24hUsd ?: 0.0
    val fdvUsd = audit?.fdvUsd ?: pool?.fdvUsd ?: 0.0
    val buys1h = audit?.buys1h ?: pool?.buys1h ?: 0
    val sells1h = audit?.sells1h ?: pool?.sells1h ?: 0
    val healthScore = audit?.healthScore ?: pool?.healthScore ?: 100
    val riskScore = audit?.riskScore ?: pool?.riskScore ?: 0
    val riskLevel = audit?.riskLevel ?: pool?.riskLevel ?: RiskLevel.LOW

    val displayPrice = scrubbedPoint?.closeUsd ?: priceUsd
    val lineColor = if (change24h >= 0.0) VigilPalette.Safe else VigilPalette.Danger
    val safetyTone = riskToneColor(riskLevel)
    val bannerUrl = audit?.security?.bannerImageUrl

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilPalette.Canvas),
    ) {
        // Subtle CoinGecko Analyst Pro token banner faded seamlessly into obsidian
        if (!bannerUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
            ) {
                AsyncImage(
                    model = bannerUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.18f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    VigilPalette.Canvas.copy(alpha = 0.45f),
                                    VigilPalette.Canvas,
                                ),
                            ),
                        ),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Top Token Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VigilPalette.Canvas.copy(alpha = 0.88f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        VigilTokenAvatar(symbol = symbol, imageUrl = imageUrl, size = 42.dp)
                        Column {
                            Text(
                                text = symbol,
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                maxLines = 1,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.clickable {
                                    if (mint.isNotBlank()) {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Solana Mint", mint))
                                        copiedMint = true
                                    }
                                },
                            ) {
                                Text(
                                    text = name,
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (mint.isNotBlank()) {
                                    Text(
                                        text = if (copiedMint) "Copied" else shortAddress(mint),
                                        color = if (copiedMint) VigilPalette.Volt else VigilPalette.InkMuted,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = VigilPalette.SurfaceMid,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, VigilPalette.Hairline),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { onDismiss() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = VigilPalette.Hairline.copy(alpha = 0.7f), thickness = 0.5.dp)
            }

            if (error != null && audit == null && pool == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = error,
                        color = VigilPalette.Danger,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    // Giant Display Price & Scrub Readout
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VigilSpacing.lg, vertical = 6.dp),
                        ) {
                            Text(
                                text = formatPriceUsd(displayPrice),
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.displayLarge,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = formatSignedPct(change24h),
                                    color = lineColor,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = scrubbedPoint?.let { formatUtcShort(it.timestampSec) }
                                        ?: "Drag chart to inspect",
                                    color = VigilPalette.InkMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    // Full-Bleed Interactive OHLCV Curve
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .padding(top = 8.dp),
                        ) {
                            VigilInteractiveChart(
                                points = audit?.ohlcvPoints.orEmpty(),
                                fallbackValues = audit?.ohlcvClose ?: pool?.sparkline.orEmpty(),
                                lineColor = lineColor,
                                onScrubChange = { scrubbedPoint = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = VigilSpacing.md),
                            )
                            if (isLoading) {
                                CircularProgressIndicator(
                                    color = VigilPalette.Volt,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(end = 24.dp, top = 8.dp)
                                        .size(16.dp),
                                )
                            }
                        }

                        // Timeframe Selector (1H | 24H | 7D | 30D)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VigilSpacing.lg, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            ChartTimeframe.entries.forEach { tf ->
                                val selected = tf == activeTimeframe
                                Column(
                                    modifier = Modifier
                                        .clickable { onSelectTimeframe(tf) }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Text(
                                        text = tf.label,
                                        color = if (selected) VigilPalette.Volt else VigilPalette.InkMuted,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(if (selected) 20.dp else 0.dp)
                                            .height(2.dp)
                                            .background(VigilPalette.Volt),
                                    )
                                }
                            }
                        }
                    }

                    // 3-Column Metrics Strip (separated by hairlines, zero boxed card bloat)
                    item {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VigilSpacing.lg, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            DossierStatCol("Liquidity", formatCompactUsd(liqUsd), Modifier.weight(1f))
                            DossierStatCol("24h Volume", formatCompactUsd(vol24Usd), Modifier.weight(1f))
                            DossierStatCol("FDV", formatCompactUsd(fdvUsd), Modifier.weight(1f))
                        }
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    }

                    // Global CoinGecko vs Solana DEX Spread Bar (when available)
                    val globalPrice = audit?.coingeckoGlobalPriceUsd
                    val spreadPct = audit?.dexSpreadPct
                    if (globalPrice != null && spreadPct != null) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(VigilPalette.SurfaceLow)
                                    .padding(horizontal = VigilSpacing.lg, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "Global Spot vs Solana DEX",
                                        color = VigilPalette.InkSecondary,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Text(
                                        text = "CoinGecko ${formatPriceUsd(globalPrice)}",
                                        color = VigilPalette.InkMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Text(
                                    text = formatSignedPct(spreadPct),
                                    color = if (kotlin.math.abs(spreadPct) >= 2.5) VigilPalette.Caution else VigilPalette.Safe,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                )
                            }
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        }
                    }

                    // 1H Order Flow Tug-of-War Bar
                    if (buys1h + sells1h > 0) {
                        item {
                            val totalTx = (buys1h + sells1h).coerceAtLeast(1)
                            val buyFraction = (buys1h.toFloat() / totalTx.toFloat()).coerceIn(0.05f, 0.95f)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = VigilSpacing.lg, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "$buys1h Buys (1H)",
                                        color = VigilPalette.Safe,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Text(
                                        text = "$sells1h Sells (1H)",
                                        color = VigilPalette.Danger,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(buyFraction)
                                            .fillMaxSize()
                                            .background(VigilPalette.Safe),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f - buyFraction)
                                            .fillMaxSize()
                                            .background(VigilPalette.Danger),
                                    )
                                }
                            }
                        }
                    }

                    // 3-Tab Analyst Pro Deep Intelligence Switcher (Security | Whales | Trades)
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VigilSpacing.lg, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                        ) {
                            DossierTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                Column(
                                    modifier = Modifier
                                        .clickable { activeTab = tab }
                                        .padding(vertical = 6.dp),
                                ) {
                                    Text(
                                        text = tab.label,
                                        color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(if (selected) 26.dp else 0.dp)
                                            .height(2.5.dp)
                                            .background(VigilPalette.Volt),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    }

                    // Tab Body Content
                    item {
                        when (activeTab) {
                            DossierTab.SECURITY -> SecurityIntelSection(
                                healthScore = healthScore,
                                safetyTone = safetyTone,
                                riskLevel = riskLevel,
                                audit = audit,
                                fallbackSignals = pool?.signals.orEmpty(),
                            )

                            DossierTab.WHALES -> WhalesIntelSection(audit = audit, isLoading = isLoading)
                            DossierTab.TRADES -> TradesTapeSection(audit = audit, isLoading = isLoading)
                        }
                    }

                    item {
                        CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
                    }
                }
            }

            // Sticky Bottom Action Bar
            Surface(
                color = VigilPalette.SurfaceLow,
                border = BorderStroke(0.5.dp, VigilPalette.Hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = VigilSpacing.lg, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Primary Signal Volt Swap CTA -> Jupiter Mobile / Web deep link
                    Surface(
                        color = VigilPalette.Volt,
                        shape = RoundedCornerShape(VigilRadius.full),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable {
                                if (mint.isNotBlank()) {
                                    val url = "https://jup.ag/swap/SOL-$mint"
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                }
                            },
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_swap),
                                contentDescription = null,
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Swap on Jupiter",
                                color = VigilPalette.OnVolt,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Arm Background Guard Alert
                    Surface(
                        color = VigilPalette.SurfaceHigh,
                        shape = RoundedCornerShape(VigilRadius.full),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable {
                                val target = if (priceUsd > 0) priceUsd * 0.92 else 1.0
                                onArmGuard(symbol, mint, GuardCondition.PRICE_BELOW, target)
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = "Alert",
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                    // Sign Seeker Connect Proof / On-Chain Memo
                    Surface(
                        color = VigilPalette.SurfaceHigh,
                        shape = RoundedCornerShape(VigilRadius.full),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable {
                                if (isWalletConnected) {
                                    onStampOnChain(symbol, riskScore, riskLevel)
                                } else {
                                    onSignAttestation(symbol, riskScore, riskLevel)
                                }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = if (isWalletConnected) "Stamp" else "Sign",
                                color = VigilPalette.Volt,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DossierStatCol(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            color = VigilPalette.InkMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
        )
    }
}

@Composable
private fun SecurityIntelSection(
    healthScore: Int,
    safetyTone: Color,
    riskLevel: RiskLevel,
    audit: TokenAuditResult?,
    fallbackSignals: List<com.vigilseeker.app.data.RiskSignal>,
) {
    val sec = audit?.security
    val signals = audit?.signals ?: fallbackSignals

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Large Side-by-Side Scores (VIGIL Safety Score + CoinGecko GT Score)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "VIGIL Safety",
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "$healthScore",
                        color = safetyTone,
                        style = MaterialTheme.typography.displayMedium,
                    )
                    Text(
                        text = riskShortWord(riskLevel),
                        color = safetyTone,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }

            if (sec?.gtScore != null) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = "GeckoTerminal Score",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = String.format(Locale.US, "%.1f", sec.gtScore),
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.displayMedium,
                    )
                }
            }
        }

        // 5-Pillar GT Score Breakdown Bars (Analyst Pro)
        sec?.gtScoreDetails?.let { d ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillarBarRow("Pool Depth", d.pool)
                PillarBarRow("Transactions", d.transaction)
                PillarBarRow("Contract Age", d.creation)
                PillarBarRow("Token Info", d.info)
                PillarBarRow("Holder Spread", d.holders)
            }
        }

        // Authority & Contract Checks Table (clean hairline rows, zero middots, zero dot-pills)
        if (sec != null) {
            Column {
                val mintRevoked = sec.mintAuthority.equals("no", ignoreCase = true)
                val freezeRevoked = sec.freezeAuthority.equals("no", ignoreCase = true)
                KeyValRow(
                    label = "Mint Authority",
                    value = if (mintRevoked) "Revoked" else sec.mintAuthority.replaceFirstChar { it.uppercase() },
                    valueColor = if (mintRevoked) VigilPalette.Safe else VigilPalette.Danger,
                )
                KeyValRow(
                    label = "Freeze Authority",
                    value = if (freezeRevoked) "Revoked" else sec.freezeAuthority.replaceFirstChar { it.uppercase() },
                    valueColor = if (freezeRevoked) VigilPalette.Safe else VigilPalette.Danger,
                )
                sec.holdersCount?.let {
                    KeyValRow(label = "Total Holders", value = formatCompactCount(it), valueColor = VigilPalette.InkPrimary)
                }
                sec.top10HolderPct?.let {
                    KeyValRow(
                        label = "Top 10 Holders",
                        value = String.format(Locale.US, "%.1f%%", it),
                        valueColor = if (it > 55.0) VigilPalette.Caution else VigilPalette.InkPrimary,
                    )
                }
                sec.devHoldingPct?.let {
                    KeyValRow(
                        label = "Creator Holding",
                        value = String.format(Locale.US, "%.2f%%", it),
                        valueColor = if (it > 5.0) VigilPalette.Danger else VigilPalette.Safe,
                    )
                }
            }
        }

        // Deterministic Risk Findings
        if (signals.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Audit Signals",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.titleSmall,
                )
                signals.forEach { sig ->
                    val tone = riskToneColor(sig.severity)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.sm))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sig.label,
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = sig.detail,
                                color = VigilPalette.InkSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (sig.penalty > 0) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "-${sig.penalty}",
                                color = tone,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillarBarRow(label: String, score: Double) {
    val clamped = (score / 100.0).toFloat().coerceIn(0f, 1f)
    val tone = when {
        score >= 75.0 -> VigilPalette.Safe
        score >= 45.0 -> VigilPalette.Caution
        else -> VigilPalette.Danger
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, color = VigilPalette.InkSecondary, style = MaterialTheme.typography.bodySmall)
            Text(
                text = String.format(Locale.US, "%.0f", score),
                color = VigilPalette.InkPrimary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(VigilPalette.SurfaceHigh, RoundedCornerShape(2.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped.coerceAtLeast(0.03f))
                    .height(4.dp)
                    .background(tone, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@Composable
private fun KeyValRow(label: String, value: String, valueColor: Color) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, color = VigilPalette.InkSecondary, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = value,
                color = valueColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
    }
}

@Composable
private fun WhalesIntelSection(audit: TokenAuditResult?, isLoading: Boolean) {
    val holders = audit?.topHolders.orEmpty()
    val growth = audit?.holdersChart.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (growth.size >= 2) {
            val firstCount = growth.first().count
            val lastCount = growth.last().count
            val delta = lastCount - firstCount
            val tone = if (delta >= 0) VigilPalette.Safe else VigilPalette.Danger

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.md))
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column {
                        Text(
                            text = "7-Day Holder Trend",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = formatCompactCount(lastCount),
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                    Text(
                        text = "${if (delta >= 0) "+" else ""}$delta",
                        color = tone,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.height(10.dp))
                VigilSparkline(
                    values = growth.map { it.count.toDouble() },
                    lineColor = tone,
                    strokeWidthDp = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                )
            }
        }

        if (isLoading && holders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp)
            }
        } else if (holders.isEmpty()) {
            Text(
                text = "Top holder telemetry is not indexed for this pool yet.",
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Text(
                text = "Top 10 Whale Wallets",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.titleSmall,
            )
            holders.forEach { w ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "#${w.rank}",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(24.dp),
                            )
                            Text(
                                text = w.label ?: shortAddress(w.address),
                                color = VigilPalette.InkPrimary,
                                fontFamily = if (w.label != null) VigilFonts.Body else VigilFonts.Mono,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = formatCompactUsd(w.valueUsd),
                                color = VigilPalette.InkSecondary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = String.format(Locale.US, "%.2f%%", w.percentage),
                                color = VigilPalette.Volt,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(VigilPalette.SurfaceHigh, RoundedCornerShape(2.dp)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((w.percentage / 100.0).toFloat().coerceIn(0.02f, 1f))
                                .height(3.dp)
                                .background(VigilPalette.Volt.copy(alpha = 0.85f), RoundedCornerShape(2.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TradesTapeSection(audit: TokenAuditResult?, isLoading: Boolean) {
    val trades = audit?.recentTrades.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
    ) {
        if (isLoading && trades.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp)
            }
        } else if (trades.isEmpty()) {
            Text(
                text = "No recent whale swaps recorded above \$100.",
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            trades.forEach { t ->
                val isBuy = t.kind.equals("buy", ignoreCase = true)
                val tone = if (isBuy) VigilPalette.Safe else VigilPalette.Danger
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (isBuy) "BUY" else "SELL",
                            color = tone,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(38.dp),
                        )
                        Column {
                            Text(
                                text = formatCompactUsd(t.usdAmount),
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = t.dex.replaceFirstChar { it.uppercase() },
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = shortAddress(t.traderAddress),
                            color = VigilPalette.InkSecondary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.sp,
                        )
                        val timePart = t.timestampIso.substringAfter("T", "").take(8)
                        if (timePart.isNotBlank()) {
                            Text(
                                text = "$timePart UTC",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                HorizontalDivider(color = VigilPalette.Hairline.copy(alpha = 0.6f), thickness = 0.5.dp)
            }
        }
    }
}
