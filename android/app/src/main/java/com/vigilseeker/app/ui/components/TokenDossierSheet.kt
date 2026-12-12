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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
    SAFETY("Safety"),
    HOLDERS("Holders"),
    ACTIVITY("Activity"),
}

@Composable
fun TokenDossierSheet(
    pool: PoolRadarItem?,
    audit: TokenAuditResult?,
    activeAddress: String?,
    activeTimeframe: ChartTimeframe,
    isLoading: Boolean,
    error: String?,
    detectedAsWallet: Boolean,
    openedFromScan: Boolean,
    onDismiss: () -> Unit,
    onSelectTimeframe: (ChartTimeframe) -> Unit,
    onOpenBuySheet: () -> Unit,
    onArmGuard: (String, String, GuardCondition, Double) -> Unit,
    onSignAttestation: (String, Int, RiskLevel) -> Unit,
    onCheckAsWallet: (String) -> Unit,
    onSendSolToAddress: (String) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    var activeTab by remember { mutableStateOf(DossierTab.SAFETY) }
    var scrubbedPoint by remember(audit?.tokenAddress, activeTimeframe) { mutableStateOf<OhlcvPoint?>(null) }
    var copiedMint by remember { mutableStateOf(false) }

    val symbol = audit?.symbol ?: pool?.symbol ?: if (detectedAsWallet) "WALLET" else "ADDRESS"
    val name = audit?.name ?: pool?.name ?: if (detectedAsWallet) "Solana Wallet" else "Solana Address"
    val mint = audit?.tokenAddress ?: pool?.tokenAddress ?: activeAddress.orEmpty()
    val imageUrl = audit?.imageUrl ?: pool?.imageUrl
    val priceUsd = audit?.priceUsd ?: pool?.priceUsd ?: 0.0
    val change24h = audit?.priceChange24h ?: pool?.priceChange24h ?: 0.0
    val liqUsd = audit?.totalLiquidityUsd ?: pool?.liquidityUsd ?: 0.0
    val vol24Usd = audit?.volume24hUsd ?: pool?.volume24hUsd ?: 0.0
    val marketCapUsd = audit?.fdvUsd ?: pool?.fdvUsd ?: 0.0
    val buys1h = audit?.buys1h ?: pool?.buys1h ?: 0
    val sells1h = audit?.sells1h ?: pool?.sells1h ?: 0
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
                        .alpha(0.16f),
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
            // Fixed Top Header with clean bottom hairline
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VigilPalette.Canvas.copy(alpha = 0.92f)),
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
                        VigilTokenAvatar(symbol = symbol, imageUrl = imageUrl, size = 40.dp)
                        Column {
                            Text(
                                text = name,
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.clickable {
                                    if (mint.isNotBlank()) {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Address", mint))
                                        copiedMint = true
                                    }
                                },
                            ) {
                                Text(
                                    text = symbol,
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                if (mint.isNotBlank()) {
                                    Text(
                                        text = if (copiedMint) "Address copied" else shortAddress(mint),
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
                        shape = RoundedCornerShape(VigilRadius.xs),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(VigilRadius.xs))
                            .clickable { onDismiss() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = VigilPalette.Hairline.copy(alpha = 0.7f), thickness = 0.5.dp)
            }

            val hasNoCoinData = error != null && audit == null && pool == null
            val isInitialLookup = isLoading && audit == null && pool == null
            if (isInitialLookup) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(
                            color = VigilPalette.Volt,
                            strokeWidth = 2.4.dp,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            text = "Checking Solana & CoinGecko...",
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (mint.isNotBlank()) {
                            Text(
                                text = shortAddress(mint),
                                color = VigilPalette.InkMuted,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            } else if (hasNoCoinData) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = VigilPalette.SurfaceLow,
                        shape = RoundedCornerShape(VigilRadius.md),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = if (detectedAsWallet) "SOLANA WALLET DETECTED" else "NOT LISTED AS A COIN",
                                color = VigilPalette.Volt,
                                fontFamily = VigilFonts.Mono,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 1.2.sp,
                            )
                            Text(
                                text = if (detectedAsWallet) {
                                    "This QR is a Solana wallet address"
                                } else {
                                    "No CoinGecko pool found"
                                },
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            Text(
                                text = if (detectedAsWallet) {
                                    "Check what tokens this wallet holds, or send SOL to it directly."
                                } else {
                                    error ?: "This address isn't listed on CoinGecko Solana DEX pools yet."
                                },
                                color = VigilPalette.InkSecondary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (mint.isNotBlank()) {
                                Text(
                                    text = shortAddress(mint),
                                    color = VigilPalette.InkMuted,
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 12.sp,
                                )
                            }
                            if (mint.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Surface(
                                    color = VigilPalette.Volt,
                                    shape = RoundedCornerShape(VigilRadius.sm),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(VigilRadius.sm))
                                        .clickable { onCheckAsWallet(mint) },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Check Wallet Holdings",
                                            color = VigilPalette.OnVolt,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Surface(
                                    color = VigilPalette.SurfaceHigh,
                                    shape = RoundedCornerShape(VigilRadius.sm),
                                    border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(VigilRadius.sm))
                                        .clickable { onSendSolToAddress(mint) },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Send SOL to This Address",
                                            color = VigilPalette.InkPrimary,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    // Dramatic Scan Reveal: when opened from QR/address scan, put the VIGIL Safety Gauge hero right at top!
                    if (openedFromScan) {
                        item {
                            VigilSafetyGaugeCard(
                                riskLevel = riskLevel,
                                riskScore = riskScore,
                                liquidityUsd = liqUsd,
                                top10HolderPct = audit?.security?.top10HolderPct,
                                prominent = true,
                                modifier = Modifier.padding(
                                    horizontal = VigilSpacing.lg,
                                    vertical = 12.dp,
                                ),
                            )
                        }
                    }

                    // Hero Price + Scrub Readout
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VigilSpacing.lg, vertical = 10.dp),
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
                                        ?: "Touch chart to inspect",
                                    color = VigilPalette.InkMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    // Full-Bleed Interactive Price Curve
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(184.dp),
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

                        // Timeframe Tabs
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

                    // Signature VIGIL Precision Safety Gauge (compact instrument bay when opened from Markets)
                    if (!openedFromScan) {
                        item {
                            VigilSafetyGaugeCard(
                                riskLevel = riskLevel,
                                riskScore = riskScore,
                                liquidityUsd = liqUsd,
                                top10HolderPct = audit?.security?.top10HolderPct,
                                prominent = false,
                                modifier = Modifier.padding(
                                    horizontal = VigilSpacing.lg,
                                    vertical = 8.dp,
                                ),
                            )
                        }
                    }

                    // Clean 3-Column Market Stats (Plain Human Labels)
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = VigilSpacing.lg, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            DossierStatCol("Liquidity", formatCompactUsd(liqUsd), Modifier.weight(1f))
                            DossierStatCol("24h Volume", formatCompactUsd(vol24Usd), Modifier.weight(1f))
                            DossierStatCol("Market Cap", formatCompactUsd(marketCapUsd), Modifier.weight(1f))
                        }
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    }

                    // Human 3-Tab Switcher (Safety | Holders | Activity)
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

                    // Tab Body
                    item {
                        when (activeTab) {
                            DossierTab.SAFETY -> PlainEnglishSafetyTab(
                                audit = audit,
                                fallbackSignals = pool?.signals.orEmpty(),
                            )

                            DossierTab.HOLDERS -> HoldersTab(audit = audit, isLoading = isLoading)
                            DossierTab.ACTIVITY -> ActivityTab(
                                buys1h = buys1h,
                                sells1h = sells1h,
                                audit = audit,
                                isLoading = isLoading,
                            )
                        }
                    }

                    item {
                        CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
                    }
                }
            }

            // Sticky Consumer Bottom Bar (hidden while looking up or when address isn't a tradable coin!)
            if (!hasNoCoinData && !isInitialLookup) {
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
                    Surface(
                        color = VigilPalette.Volt,
                        shape = RoundedCornerShape(VigilRadius.sm),
                        modifier = Modifier
                            .weight(1.45f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.sm))
                            .clickable { onOpenBuySheet() },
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
                                text = "Buy with Wallet",
                                color = VigilPalette.OnVolt,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Surface(
                        color = VigilPalette.SurfaceHigh,
                        shape = RoundedCornerShape(VigilRadius.sm),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.sm))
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

                    Surface(
                        color = VigilPalette.SurfaceHigh,
                        shape = RoundedCornerShape(VigilRadius.sm),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.sm))
                            .clickable { onSignAttestation(symbol, riskScore, riskLevel) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = "Sign",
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

/**
 * Plain-English human safety breakdown.
 * Translates raw Solana contract & CoinGecko Analyst Pro fields into sentences
 * anyone can understand without knowing smart contract terminology.
 */
@Composable
private fun PlainEnglishSafetyTab(
    audit: TokenAuditResult?,
    fallbackSignals: List<com.vigilseeker.app.data.RiskSignal>,
) {
    val sec = audit?.security
    val signals = (audit?.signals ?: fallbackSignals).filter { it.severity != RiskLevel.LOW }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (sec != null) {
            val mintSafe = sec.mintAuthority.equals("no", ignoreCase = true)
            HumanCheckRow(
                title = if (mintSafe) "Supply is locked" else "Extra coins can be printed",
                subtitle = if (mintSafe) "Creator cannot mint additional supply" else "Deployer still controls token minting",
                status = if (mintSafe) "Locked" else "Active",
                statusColor = if (mintSafe) VigilPalette.Safe else VigilPalette.Danger,
            )

            val freezeSafe = sec.freezeAuthority.equals("no", ignoreCase = true)
            HumanCheckRow(
                title = if (freezeSafe) "Wallets cannot be frozen" else "Transfers can be blocked",
                subtitle = if (freezeSafe) "You can freely sell or move your balance anytime" else "Deployer can freeze holder wallets",
                status = if (freezeSafe) "Clear" else "Active",
                statusColor = if (freezeSafe) VigilPalette.Safe else VigilPalette.Danger,
            )

            sec.devHoldingPct?.let { pct ->
                val lowDev = pct <= 5.0
                HumanCheckRow(
                    title = "Creator balance",
                    subtitle = if (lowDev) "Creator wallet holds very little supply" else "Creator holds a large share of supply",
                    status = String.format(Locale.US, "%.1f%%", pct),
                    statusColor = if (lowDev) VigilPalette.Safe else VigilPalette.Danger,
                )
            }

            sec.top10HolderPct?.let { pct ->
                val spreadOk = pct <= 50.0
                HumanCheckRow(
                    title = "Top 10 wallets share",
                    subtitle = if (spreadOk) {
                        "Ownership is well distributed across holders"
                    } else {
                        "Includes protocol vaults, DEX pools, and exchanges"
                    },
                    status = String.format(Locale.US, "%.1f%%", pct),
                    statusColor = if (spreadOk) VigilPalette.InkPrimary else VigilPalette.Caution,
                )
            }

            sec.holdersCount?.let { count ->
                HumanCheckRow(
                    title = "Total holders",
                    subtitle = "Active Solana wallets holding this coin",
                    status = formatCompactCount(count),
                    statusColor = VigilPalette.InkPrimary,
                )
            }
        }

        // Global CoinGecko vs Solana DEX Price Match
        val globalPrice = audit?.coingeckoGlobalPriceUsd
        val spreadPct = audit?.dexSpreadPct
        if (globalPrice != null && spreadPct != null) {
            val fair = kotlin.math.abs(spreadPct) < 2.5
            HumanCheckRow(
                title = "Fair price check",
                subtitle = "Global CoinGecko spot is ${formatPriceUsd(globalPrice)}",
                status = if (fair) "Matches" else formatSignedPct(spreadPct),
                statusColor = if (fair) VigilPalette.Safe else VigilPalette.Caution,
            )
        }

        // Specific risk warnings (only shown when actual flags trigger!)
        if (signals.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Things to watch",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            signals.forEach { sig ->
                val tone = riskToneColor(sig.severity)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.sm))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = sig.label,
                        color = tone,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text = sig.detail,
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun HumanCheckRow(
    title: String,
    subtitle: String,
    status: String,
    statusColor: Color,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title,
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                text = status,
                color = statusColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        HorizontalDivider(color = VigilPalette.Hairline.copy(alpha = 0.65f), thickness = 0.5.dp)
    }
}

@Composable
private fun HoldersTab(audit: TokenAuditResult?, isLoading: Boolean) {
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
                            text = "Wallets holding (7 days)",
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
                        text = "${if (delta >= 0) "+" else ""}$delta this week",
                        color = tone,
                        style = MaterialTheme.typography.labelMedium,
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
                text = "Top holder breakdown is not available for this coin yet.",
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Largest Wallets",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Top balances often include protocol treasuries, DEX pools, and exchanges.",
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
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
private fun ActivityTab(
    buys1h: Int,
    sells1h: Int,
    audit: TokenAuditResult?,
    isLoading: Boolean,
) {
    val trades = audit?.recentTrades.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (buys1h + sells1h > 0) {
            val totalTx = (buys1h + sells1h).coerceAtLeast(1)
            val buyFraction = (buys1h.toFloat() / totalTx.toFloat()).coerceIn(0.05f, 0.95f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$buys1h Buys (last hour)",
                        color = VigilPalette.Safe,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = "$sells1h Sells",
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
                text = "No large swaps recorded recently.",
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Text(
                text = "Recent Large Swaps",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.titleSmall,
            )
            Column {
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
                                text = if (isBuy) "Bought" else "Sold",
                                color = tone,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(52.dp),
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
}
