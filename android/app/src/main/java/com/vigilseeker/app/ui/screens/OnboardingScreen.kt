package com.vigilseeker.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.ui.components.VigilMotion
import com.vigilseeker.app.ui.components.rememberReducedMotion
import com.vigilseeker.app.ui.components.vigilPressable
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.PriceFormatter

/**
 * Skippable 3-step consumer welcome flow shown once on first launch (and replayable from Settings -> About).
 * Introduces real VIGIL security & self-custody tools and lets the user choose their display currency
 * and optionally set up 6-digit PIN + Biometric App Lock before entering the app.
 */
@Composable
fun OnboardingScreen(
    state: VigilUiState,
    onSelectCurrency: (DisplayCurrency) -> Unit,
    onSetupAppLock: () -> Unit,
    onComplete: () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    var movingForward by remember { mutableStateOf(true) }

    fun goTo(next: Int) {
        val clamped = next.coerceIn(0, 2)
        movingForward = clamped >= stepIndex
        stepIndex = clamped
    }

    BackHandler(enabled = true) {
        if (stepIndex > 0) goTo(stepIndex - 1) else onComplete()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            // Top bar: brand emblem + 3-segment progress + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_vigil_logo),
                        contentDescription = "VIGIL",
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = "VIGIL",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onComplete() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Skip",
                        color = VigilPalette.InkSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (i in 0..2) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (i <= stepIndex) VigilPalette.Volt else VigilPalette.SurfaceMid),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            AnimatedContent(
                targetState = stepIndex,
                transitionSpec = {
                    VigilMotion.pushPopScreenTransition(isPush = movingForward, reducedMotion = reducedMotion)
                },
                label = "onboarding_step_transition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> OnboardingSecurityPage()
                    1 -> OnboardingProtectionPage()
                    else -> OnboardingPersonalizePage(
                        state = state,
                        onSelectCurrency = onSelectCurrency,
                        onSetupAppLock = onSetupAppLock,
                    )
                }
            }

            // Bottom Navigation Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (stepIndex > 0) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .height(52.dp)
                            .width(96.dp)
                            .vigilPressable(scaleDown = 0.96f) { goTo(stepIndex - 1) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Back",
                                color = VigilPalette.InkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        if (stepIndex < 2) goTo(stepIndex + 1) else onComplete()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text(
                        text = if (stepIndex < 2) "Continue" else "Start using VIGIL",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingSecurityPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.size(164.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(18.dp)) {
                Image(
                    painter = painterResource(R.drawable.seal_safety_clear),
                    contentDescription = "Token safety check",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Check every Solana token before you sign",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 30.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Live CoinGecko market feeds paired with real-time Jupiter exit simulation flag sell traps, mint risks, and thin pools upfront.",
                color = VigilPalette.InkSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OnboardingFeatureRow(
                iconRes = R.drawable.ic_v_shield_check,
                title = "Live round-trip exit check",
                subtitle = "Simulates selling back to SOL so hidden sell taxes are spotted before buying.",
            )
            OnboardingFeatureRow(
                iconRes = R.drawable.ic_action_scan,
                title = "Camera scan and cross-app lookup",
                subtitle = "Scan any contract QR, .skr domain, or Solana Pay request in seconds.",
            )
            OnboardingFeatureRow(
                iconRes = R.drawable.ic_swap,
                title = "Self-custody wallet signing",
                subtitle = "Connect Phantom, Solflare, or Seed Vault. Your keys never leave your wallet.",
            )
        }
    }
}

@Composable
private fun OnboardingProtectionPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.size(164.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(18.dp)) {
                Image(
                    painter = painterResource(R.drawable.art_empty_alerts),
                    contentDescription = "Alerts and wallet tools",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Protect holdings and track wallets live",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 30.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Stay ahead of volatility with self-custody Exit Plans, multi-wallet activity feeds, and zero-fee SOL rent recovery.",
                color = VigilPalette.InkSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OnboardingFeatureRow(
                iconRes = R.drawable.ic_bell_ping,
                title = "Exit plans and price alerts",
                subtitle = "Arm Take-Profit, Stop-Loss, and Rug Guard alerts with 1-tap sell to SOL.",
            )
            OnboardingFeatureRow(
                iconRes = R.drawable.ic_xray,
                title = "Multi-wallet watch feed",
                subtitle = "Follow external wallets with per-wallet mute controls and instant trade inspect.",
            )
            OnboardingFeatureRow(
                iconRes = R.drawable.ic_faucet,
                title = "Reclaim locked SOL rent",
                subtitle = "Close empty SPL accounts and revoke stale delegate approvals with 0% platform fee.",
            )
        }
    }
}

@Composable
private fun OnboardingPersonalizePage(
    state: VigilUiState,
    onSelectCurrency: (DisplayCurrency) -> Unit,
    onSetupAppLock: () -> Unit,
) {
    val solPriceUsd = state.market.solPriceUsd.takeIf { it > 0.0 } ?: 140.0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Personalize your workspace",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 30.sp,
            )
            Text(
                text = "Pick your display currency across markets, portfolio, and home screen widget. Everything can be adjusted anytime in Settings.",
                color = VigilPalette.InkSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }

        // Display Currency 2x3 Grid
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Display currency",
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            DisplayCurrency.entries.chunked(2).forEach { rowCurrencies ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowCurrencies.forEach { cur ->
                        val selected = state.displayCurrency == cur
                        val rate = state.usdToFiatRates[cur.code]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) VigilPalette.SurfaceHigh else VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .weight(1f)
                                .vigilPressable(scaleDown = 0.97f) { onSelectCurrency(cur) },
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${cur.code} (${cur.symbol.trim()})",
                                        color = if (selected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (selected) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check_circle),
                                            contentDescription = "Selected",
                                            tint = VigilPalette.Volt,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = cur.fullName,
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "1 SOL ≈ ${PriceFormatter.formatDisplayPrice(solPriceUsd, cur, rate)}",
                                    color = VigilPalette.InkSecondary,
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Optional App Lock Setup Card
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "App security (optional)",
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(if (state.isPinEnabled) VigilPalette.SafeSurface else VigilPalette.SurfaceMid),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (state.isPinEnabled) R.drawable.ic_v_shield_check else R.drawable.ic_v_lock,
                                ),
                                contentDescription = null,
                                tint = if (state.isPinEnabled) VigilPalette.Safe else VigilPalette.Volt,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isPinEnabled) "App Lock is active" else "Lock VIGIL with PIN and biometrics",
                                color = VigilPalette.InkPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (state.isPinEnabled) {
                                    "Your 6-digit PIN is protecting this device."
                                } else {
                                    "Require a 6-digit PIN or fingerprint when opening VIGIL or confirming transactions."
                                },
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }

                    if (!state.isPinEnabled) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .vigilPressable(scaleDown = 0.97f) { onSetupAppLock() },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_fingerprint),
                                    contentDescription = null,
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Set up 6-digit PIN now",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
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
private fun OnboardingFeatureRow(
    iconRes: Int,
    title: String,
    subtitle: String,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(VigilPalette.SurfaceMid),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = VigilPalette.Volt,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = VigilPalette.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    color = VigilPalette.InkMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                )
            }
        }
    }
}
