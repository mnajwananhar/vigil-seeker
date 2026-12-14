package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.LstEarnOption
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSectionOverline
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.vigilPressable
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

/**
 * Full-Screen Native Solana Liquid Staking ("SOL Earn"):
 * Compares live official validator APYs across JitoSOL, JupSOL, mSOL, and bSOL,
 * projects annual & monthly rewards in the user's display currency, and executes
 * instant 1-tap stake / unstake with zero epoch lockup.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolEarnScreen(
    state: VigilUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onStakeOption: (LstEarnOption, String?) -> Unit,
    onUnstakeOption: (LstEarnOption) -> Unit,
) {
    val idleSol = (state.solBalanceCluster ?: 0.0).coerceAtLeast(0.0)
    val initialPreviewSol = remember {
        when {
            idleSol >= 0.015 -> (idleSol - 0.006).coerceAtLeast(0.005)
            else -> 10.0
        }
    }
    var previewSol by remember { mutableDoubleStateOf(initialPreviewSol) }
    var userEditedPreview by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(idleSol) {
        if (!userEditedPreview && idleSol >= 0.015) {
            previewSol = (idleSol - 0.006).coerceAtLeast(0.005)
        }
    }

    val options = state.lstEarnBundle?.options.orEmpty()
    val solPriceUsd = state.lstEarnBundle?.solPriceUsd?.takeIf { it > 0.0 }
        ?: state.market.solPriceUsd.takeIf { it > 0.0 }
        ?: 140.0
    val bestOption = options.maxByOrNull { it.apyPct }

    val heldByMint = remember(state.ownWalletXray) {
        state.ownWalletXray?.holdings.orEmpty().associateBy { it.mint }
    }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                VigilSubScreenHeader(
                    title = "SOL Liquid Staking",
                    subtitle = "Earn validator yield with instant exit anytime",
                    onBack = onBack,
                )
            }

            PullToRefreshBox(
                isRefreshing = state.isLoadingLstEarn && options.isNotEmpty(),
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.solanaCluster != "mainnet") {
                        item(key = "devnet_notice") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VigilPalette.CautionSurface,
                                border = BorderStroke(0.75.dp, VigilPalette.Caution.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Liquid staking executes on Solana Mainnet only. Switch network in Settings to stake or unstake.",
                                    color = VigilPalette.Caution,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                )
                            }
                        }
                    }

                    // Interactive Yield Projection Card
                    item(key = "projection_card") {
                        val bestApy = bestOption?.apyPct ?: 5.2
                        val yearlySolGain = previewSol * (bestApy / 100.0)
                        val yearlyUsdGain = yearlySolGain * solPriceUsd
                        val monthlyUsdGain = yearlyUsdGain / 12.0

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VigilPalette.SurfaceLow,
                            border = BorderStroke(0.75.dp, VigilPalette.Hairline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    VigilSectionOverline(text = "Projected annual reward")
                                    Text(
                                        text = "Idle ${String.format(Locale.US, "%.3f", idleSol)} SOL",
                                        color = VigilPalette.InkSecondary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }

                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(
                                            SpanStyle(
                                                color = VigilPalette.Safe,
                                                fontFamily = VigilFonts.Display,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 38.sp,
                                                letterSpacing = (-1.2).sp,
                                                fontFeatureSettings = "tnum",
                                            ),
                                        ) {
                                            append("+${String.format(Locale.US, "%.3f", yearlySolGain)}")
                                        }
                                        withStyle(
                                            SpanStyle(
                                                color = VigilPalette.InkSecondary,
                                                fontFamily = VigilFonts.Body,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 15.sp,
                                            ),
                                        ) {
                                            append(" SOL / yr")
                                        }
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                Text(
                                    text = "≈ ${PriceFormatter.formatDisplayPrice(yearlyUsdGain, state.displayCurrency, state.usdToDisplayRate)} per year (${
                                        PriceFormatter.formatDisplayPrice(monthlyUsdGain, state.displayCurrency, state.usdToDisplayRate)
                                    } / mo) at ${String.format(Locale.US, "%.2f%%", bestApy)} APY",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.5.sp,
                                )

                                // Quick SOL size selector pills
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val presets = buildList {
                                        if (idleSol >= 0.012) {
                                            val maxSpend = (idleSol - 0.006).coerceAtLeast(0.005)
                                            add("Wallet (${String.format(Locale.US, "%.3f", maxSpend).trimEnd('0').trimEnd('.')})" to maxSpend)
                                        }
                                        add("1 SOL" to 1.0)
                                        add("10 SOL" to 10.0)
                                        add("50 SOL" to 50.0)
                                        add("100 SOL" to 100.0)
                                    }
                                    presets.forEach { (label, amt) ->
                                        val selected = kotlin.math.abs(previewSol - amt) < 0.001
                                        Surface(
                                            shape = RoundedCornerShape(VigilRadius.full),
                                            color = if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                            border = if (selected) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.6f)) else null,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(VigilRadius.full))
                                                .clickable {
                                                    userEditedPreview = true
                                                    previewSol = amt
                                                },
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    when {
                        state.isLoadingLstEarn && options.isEmpty() -> {
                            item(key = "loading") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 44.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    VexMascot(mood = VexMood.SCAN, size = 76.dp)
                                    CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                    Text("Fetching live Solana validator yields...", color = VigilPalette.InkSecondary, fontSize = 13.sp)
                                }
                            }
                        }

                        state.lstEarnError != null && options.isEmpty() -> {
                            item(key = "error") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 40.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VexMascot(mood = VexMood.OFFLINE, size = 92.dp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Validator yields unavailable",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = "Check your connection or pull down to refresh.",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }

                        options.isEmpty() -> {
                            item(key = "empty_waiting") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 44.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    VexMascot(mood = VexMood.SCAN, size = 76.dp)
                                    CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                    Text("Fetching live Solana validator yields...", color = VigilPalette.InkSecondary, fontSize = 13.sp)
                                }
                            }
                        }

                        else -> {
                            items(options, key = { it.mint }) { opt ->
                                val held = heldByMint[opt.mint]
                                val stakeAmtStr = if (idleSol >= 0.012) {
                                    String.format(Locale.US, "%.4f", previewSol.coerceAtMost((idleSol - 0.006).coerceAtLeast(0.005))).trimEnd('0').trimEnd('.')
                                } else {
                                    String.format(Locale.US, "%.2f", previewSol).trimEnd('0').trimEnd('.')
                                }
                                LstOptionCard(
                                    option = opt,
                                    heldBalance = held?.balance ?: 0.0,
                                    heldValueUsd = held?.valueUsd ?: 0.0,
                                    state = state,
                                    onStake = { onStakeOption(opt, stakeAmtStr) },
                                    onUnstake = { onUnstakeOption(opt) },
                                )
                            }
                        }
                    }

                    item(key = "footer") {
                        Text(
                            text = "Liquid Staking Tokens accrue Solana validator rewards automatically inside their exchange rate vs SOL and can be swapped back to native SOL anytime.",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        CoinGeckoFooter()
                    }
                }
            }
        }
    }
}

@Composable
private fun LstOptionCard(
    option: LstEarnOption,
    heldBalance: Double,
    heldValueUsd: Double,
    state: VigilUiState,
    onStake: () -> Unit,
    onUnstake: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(0.75.dp, VigilPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    VigilTokenAvatar(
                        symbol = option.symbol,
                        imageUrl = option.imageUrl,
                        size = 42.dp,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = option.symbol,
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.3).sp,
                        )
                        Text(
                            text = option.protocol,
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = VigilPalette.SafeSurface,
                ) {
                    Text(
                        text = "${String.format(Locale.US, "%.2f%%", option.apyPct)} APY",
                        color = VigilPalette.Safe,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        letterSpacing = (-0.2).sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            Text(
                text = option.highlight,
                color = VigilPalette.InkSecondary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "1 ${option.symbol} ≈ ${String.format(Locale.US, "%.4f", option.solExchangeRate)} SOL",
                    color = VigilPalette.InkMuted,
                    fontSize = 11.5.sp,
                )
                Text(
                    text = option.apySource,
                    color = VigilPalette.InkMuted,
                    fontSize = 11.sp,
                )
            }

            if (heldBalance > 0.0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Your staked balance", color = VigilPalette.InkMuted, fontSize = 12.sp)
                        Text(
                            text = "${PriceFormatter.formatTokenQty(heldBalance)} ${option.symbol} (${
                                PriceFormatter.formatDisplayPrice(heldValueUsd, state.displayCurrency, state.usdToDisplayRate, masked = state.hideBalances)
                            })",
                            color = VigilPalette.Safe,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VigilPalette.Volt,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .vigilPressable(scaleDown = 0.96f) { onStake() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Stake SOL",
                            color = VigilPalette.OnVolt,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                        )
                    }
                }
                if (heldBalance > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .vigilPressable(scaleDown = 0.96f) { onUnstake() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Unstake to SOL",
                                color = VigilPalette.InkPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
