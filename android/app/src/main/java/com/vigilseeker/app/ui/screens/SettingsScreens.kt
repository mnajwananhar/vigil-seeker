package com.vigilseeker.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.vigilseeker.app.BuildConfig
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.AutoLockTimeout
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.PinSetupMode
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.VigilSubScreen
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.vigilPressable
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaMath
import java.util.Locale

/**
 * Full-screen Settings Hub replacing the cramped legacy SettingsSheet ModalBottomSheet.
 * Organizes consumer features into spacious, dedicated sub-pages.
 */
@Composable
fun SettingsHubScreen(
    state: VigilUiState,
    onNavigateSubScreen: (VigilSubScreen) -> Unit,
    onConnectWallet: () -> Unit,
    onCopyAddress: (String) -> Unit,
    onLockAppNow: () -> Unit,
    onRequestDisconnectWallet: () -> Unit,
    onBack: () -> Unit,
) {
    val securitySummary = when {
        state.isPinEnabled && state.isBiometricEnabled -> "PIN and biometrics active"
        state.isPinEnabled -> "6-digit PIN active"
        else -> "App Lock off"
    }
    val slippageLabel = String.format(Locale.US, "%.1f%% slippage", state.swapSlippageBps / 100.0)
    val displaySummary = "${state.displayCurrency.code} (${state.displayCurrency.symbol.trim()}), $slippageLabel"
    val contactCount = state.addressBookContacts.size
    val contactsSummary = if (contactCount == 0) {
        "Save trusted Solana recipients"
    } else {
        "$contactCount saved ${if (contactCount == 1) "contact" else "contacts"}"
    }
    val networkSummary = if (state.solanaCluster == "devnet") {
        "Solana Devnet Sandbox"
    } else {
        "Solana Mainnet"
    }

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VigilSubScreenHeader(
                title = "Settings",
                subtitle = "Security, display currency, contacts, and network",
                onBack = onBack,
                trailing = if (state.isPinEnabled) {
                    {
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.sm),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .height(42.dp)
                                .vigilPressable(scaleDown = 0.94f) { onLockAppNow() },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_lock),
                                    contentDescription = null,
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "Lock now",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                } else {
                    null
                },
            )

            // Top Wallet Account Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val walletAddr = state.walletAddress
                if (walletAddr == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconBadge(
                                iconRes = R.drawable.ic_wallet_connected,
                                tint = VigilPalette.Volt,
                                bg = VigilPalette.VoltContainer,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "No wallet connected",
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                )
                                Text(
                                    text = "Connect Seed Vault, Phantom, or Solflare",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.5.sp,
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VigilPalette.Volt,
                            modifier = Modifier
                                .height(42.dp)
                                .vigilPressable(scaleDown = 0.95f) { onConnectWallet() },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = "Connect",
                                    color = VigilPalette.OnVolt,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsIconBadge(
                                    iconRes = R.drawable.ic_wallet_connected,
                                    tint = VigilPalette.Safe,
                                    bg = VigilPalette.SafeSurface,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = state.walletSkrDomain?.takeIf { it.isNotBlank() }
                                                ?: PriceFormatter.shortAddress(walletAddr, 6, 4),
                                            color = VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(7.dp),
                                            color = if (state.solanaCluster == "devnet") {
                                                VigilPalette.CautionSurface
                                            } else {
                                                VigilPalette.SurfaceMid
                                            },
                                        ) {
                                            Text(
                                                text = if (state.solanaCluster == "devnet") "Devnet" else "Mainnet",
                                                color = if (state.solanaCluster == "devnet") {
                                                    VigilPalette.Caution
                                                } else {
                                                    VigilPalette.InkSecondary
                                                },
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (state.sgt.isGuardianUnlocked) {
                                            "Seeker Genesis verified, unified wallet"
                                        } else {
                                            PriceFormatter.shortAddress(walletAddr, 8, 8)
                                        },
                                        color = VigilPalette.InkMuted,
                                        fontFamily = if (state.sgt.isGuardianUnlocked) VigilFonts.Body else VigilFonts.Mono,
                                        fontSize = 12.sp,
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .height(42.dp)
                                    .vigilPressable(scaleDown = 0.94f) { onCopyAddress(walletAddr) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_copy),
                                        contentDescription = "Copy wallet address",
                                        tint = VigilPalette.InkPrimary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Copy",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 1: Protection & Personalization
            SettingsSectionLabel("Personalization & Security")
            SettingsGroupCard {
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_lock,
                    iconTint = VigilPalette.Volt,
                    title = "Security & Privacy",
                    subtitle = securitySummary,
                    badgeText = if (!state.isPinEnabled) "Recommended" else null,
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_SECURITY) },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_globe_currency,
                    iconTint = VigilPalette.Safe,
                    title = "Display & Trading",
                    subtitle = displaySummary,
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_DISPLAY) },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_contacts,
                    iconTint = VigilPalette.InkPrimary,
                    title = "Address Book",
                    subtitle = contactsSummary,
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_ADDRESS_BOOK) },
                )
            }

            // Section 2: Shortcuts, Network & About
            SettingsSectionLabel("System & Network")
            SettingsGroupCard {
                SettingsNavRow(
                    iconRes = R.drawable.ic_action_widget,
                    iconTint = VigilPalette.Volt,
                    title = "Widget & Notifications",
                    subtitle = "Home widget, Quick Audit, and push alerts",
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_WIDGET_ALERTS) },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_mark_solana,
                    iconTint = if (state.solanaCluster == "devnet") VigilPalette.Caution else VigilPalette.InkPrimary,
                    title = "Network & Sandbox",
                    subtitle = networkSummary,
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_NETWORK) },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_shield_check,
                    iconTint = VigilPalette.InkSecondary,
                    title = "About VIGIL",
                    subtitle = "Version ${BuildConfig.VERSION_NAME}, welcome tour, cache",
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_ABOUT) },
                )
            }

            if (state.walletAddress != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.DangerSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .vigilPressable(scaleDown = 0.98f) { onRequestDisconnectWallet() },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_logout),
                            contentDescription = null,
                            tint = VigilPalette.Danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Disconnect wallet",
                            color = VigilPalette.Danger,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            CoinGeckoFooter()
        }
    }
}

/**
 * Dedicated Sub-Page 1: Security & Privacy
 */
@Composable
fun SecurityPrivacyScreen(
    activity: FragmentActivity,
    state: VigilUiState,
    onStartPinFlow: (PinSetupMode) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onSelectAutoLockTimeout: (AutoLockTimeout) -> Unit,
    onToggleRequireTxAuth: (Boolean) -> Unit,
    onToggleHideBalances: (Boolean) -> Unit,
    onToggleHideInRecents: (Boolean) -> Unit,
    onShowMessage: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val biometricSupported = remember(ctx) { BiometricAuthHelper.isBiometricAvailable(ctx) }

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VigilSubScreenHeader(
                title = "Security & Privacy",
                subtitle = "App Lock, biometric verification, and screen privacy",
                onBack = onBack,
            )

            SettingsSectionLabel("App Lock")
            SettingsGroupCard {
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_v_lock,
                    iconTint = VigilPalette.Volt,
                    title = "6-digit PIN lock",
                    subtitle = if (state.isPinEnabled) {
                        "Protects VIGIL on launch and after background inactivity"
                    } else {
                        "Require a 6-digit PIN before opening VIGIL"
                    },
                    checked = state.isPinEnabled,
                    onCheckedChange = { wantEnabled ->
                        if (wantEnabled) {
                            onStartPinFlow(PinSetupMode.CREATE)
                        } else {
                            onStartPinFlow(PinSetupMode.DISABLE)
                        }
                    },
                )

                if (state.isPinEnabled) {
                    SettingsHairline()
                    SettingsNavRow(
                        iconRes = R.drawable.ic_v_edit,
                        iconTint = VigilPalette.InkPrimary,
                        title = "Change 6-digit PIN",
                        subtitle = "Verify current PIN and set a new code",
                        onClick = { onStartPinFlow(PinSetupMode.CHANGE) },
                    )

                    SettingsHairline()
                    SettingsSwitchRow(
                        iconRes = R.drawable.ic_v_fingerprint,
                        iconTint = if (biometricSupported) VigilPalette.Safe else VigilPalette.InkMuted,
                        title = "Biometric unlock",
                        subtitle = if (biometricSupported) {
                            "Unlock with fingerprint or face registered on this phone"
                        } else {
                            "Set up fingerprint or face unlock in Android Settings first"
                        },
                        checked = state.isBiometricEnabled && biometricSupported,
                        enabled = biometricSupported,
                        onCheckedChange = { enable ->
                            if (!biometricSupported) {
                                onShowMessage("Enroll fingerprint or face in Android Settings first", true)
                            } else if (enable) {
                                BiometricAuthHelper.authenticate(
                                    activity = activity,
                                    title = "Confirm biometric unlock",
                                    subtitle = "Verify once to enable biometric unlock for VIGIL",
                                    negativeButtonText = "Cancel",
                                    onSuccess = {
                                        HapticEngine.pulseConfirm(ctx)
                                        onToggleBiometric(true)
                                    },
                                    onError = { msg ->
                                        if (!msg.isNullOrBlank()) onShowMessage(msg, true)
                                    },
                                )
                            } else {
                                onToggleBiometric(false)
                            }
                        },
                    )

                    SettingsHairline()
                    SettingsSwitchRow(
                        iconRes = R.drawable.ic_v_shield_check,
                        iconTint = VigilPalette.Volt,
                        title = "Unlock before transactions",
                        subtitle = "Require PIN or biometrics before signing sends, swaps, or rent claims",
                        checked = state.requireAuthForTransactions,
                        onCheckedChange = onToggleRequireTxAuth,
                    )
                }
            }

            if (state.isPinEnabled) {
                SettingsSectionLabel("Auto-Lock Timeout")
                SettingsGroupCard {
                    AutoLockTimeout.entries.forEachIndexed { idx, option ->
                        val selected = state.autoLockTimeout == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable {
                                    HapticEngine.pulseTick(ctx)
                                    onSelectAutoLockTimeout(option)
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = option.label,
                                color = if (selected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check_circle),
                                    contentDescription = "Selected",
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (idx < AutoLockTimeout.entries.lastIndex) {
                            SettingsHairline()
                        }
                    }
                }
            }

            SettingsSectionLabel("Screen Privacy")
            SettingsGroupCard {
                SettingsSwitchRow(
                    iconRes = if (state.hideBalances) R.drawable.ic_v_eye_off else R.drawable.ic_v_eye,
                    iconTint = VigilPalette.InkPrimary,
                    title = "Hide portfolio balances",
                    subtitle = "Mask wallet net worth and token amounts in public",
                    checked = state.hideBalances,
                    onCheckedChange = onToggleHideBalances,
                )
                SettingsHairline()
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_v_overlay,
                    iconTint = VigilPalette.InkPrimary,
                    title = "Hide screen in recent apps",
                    subtitle = "Blank VIGIL preview in Android app switcher and block screenshots",
                    checked = state.hideScreenInRecents,
                    onCheckedChange = onToggleHideInRecents,
                )
            }
        }
    }
}

/**
 * Dedicated Sub-Page 2: Display & Trading Preferences (Global Currency, Slippage, Haptics)
 */
@Composable
fun DisplayTradingScreen(
    state: VigilUiState,
    onSelectDisplayCurrency: (DisplayCurrency) -> Unit,
    onSelectDefaultSlippageBps: (Int) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val solUsd = state.market.solPriceUsd.takeIf { it > 0.0 } ?: 0.0

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VigilSubScreenHeader(
                title = "Display & Trading",
                subtitle = "Global currency, default swap slippage, and haptics",
                onBack = onBack,
            )

            SettingsSectionLabel("Display Currency")
            SettingsGroupCard {
                DisplayCurrency.entries.forEachIndexed { idx, cur ->
                    val selected = state.displayCurrency == cur
                    val rate = state.usdToFiatRates[cur.code]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                    val solPreview = if (solUsd > 0.0) {
                        "1 SOL = ${PriceFormatter.formatDisplayPrice(solUsd, cur, rate)}"
                    } else {
                        cur.symbol.trim()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 58.dp)
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onSelectDisplayCurrency(cur)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${cur.code} (${cur.symbol.trim()})",
                                color = if (selected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = cur.fullName,
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = solPreview,
                                color = VigilPalette.InkSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check_circle),
                                    contentDescription = "Selected",
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    if (idx < DisplayCurrency.entries.lastIndex) {
                        SettingsHairline()
                    }
                }
            }

            SettingsSectionLabel("Default Swap Slippage")
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Maximum price movement tolerated on Jupiter swaps",
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.5.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            50 to "0.5%",
                            100 to "1.0%",
                            200 to "2.0%",
                            300 to "3.0%",
                        ).forEach { (bps, label) ->
                            val selected = state.swapSlippageBps == bps
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) VigilPalette.Volt else VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .vigilPressable(scaleDown = 0.95f) {
                                        onSelectDefaultSlippageBps(bps)
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        color = if (selected) VigilPalette.OnVolt else VigilPalette.InkPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SettingsSectionLabel("Interaction")
            SettingsGroupCard {
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_v_sliders,
                    iconTint = VigilPalette.Volt,
                    title = "Haptic feedback",
                    subtitle = "Physical tactile ticks on keypad presses, navigation, and risk alerts",
                    checked = state.hapticsEnabled,
                    onCheckedChange = onToggleHaptics,
                )
            }
        }
    }
}

/**
 * Dedicated Sub-Page 3: Saved Address Book (Contacts)
 */
@Composable
fun AddressBookScreen(
    state: VigilUiState,
    onSaveContact: (editId: String?, name: String, addressOrDomain: String, note: String) -> String?,
    onDeleteContact: (String) -> Unit,
    onSendToContact: (AddressBookContact) -> Unit,
    onInspectContactWallet: (String) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    var showEditor by remember { mutableStateOf(state.addressBookContacts.isEmpty()) }
    var editId by remember { mutableStateOf<String?>(null) }
    var nameInput by remember { mutableStateOf("") }
    var addressInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    fun resetEditor(open: Boolean) {
        editId = null
        nameInput = ""
        addressInput = ""
        noteInput = ""
        formError = null
        showEditor = open
    }

    val filteredContacts = remember(state.addressBookContacts, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            state.addressBookContacts
        } else {
            state.addressBookContacts.filter { c ->
                c.name.lowercase(Locale.US).contains(q) ||
                    c.addressOrDomain.lowercase(Locale.US).contains(q) ||
                    c.note.lowercase(Locale.US).contains(q)
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VigilSubScreenHeader(
                title = "Address Book",
                subtitle = "Trusted Solana addresses and .skr names for fast transfers",
                onBack = onBack,
                trailing = {
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.sm),
                        color = if (showEditor) VigilPalette.SurfaceMid else VigilPalette.Volt,
                        modifier = Modifier
                            .height(44.dp)
                            .vigilPressable(scaleDown = 0.95f) {
                                resetEditor(!showEditor)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(if (showEditor) R.drawable.ic_close else R.drawable.ic_v_plus),
                                contentDescription = null,
                                tint = if (showEditor) VigilPalette.InkPrimary else VigilPalette.OnVolt,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (showEditor) "Cancel" else "Add",
                                color = if (showEditor) VigilPalette.InkPrimary else VigilPalette.OnVolt,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                },
            )

            AnimatedVisibility(
                visible = showEditor,
                enter = fadeIn(tween(150)) + expandVertically(tween(170)),
                exit = fadeOut(tween(110)) + shrinkVertically(tween(140)),
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (editId != null) "Edit contact" else "New Solana contact",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        )

                        // Contact Name
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                            ) {
                                if (nameInput.isEmpty()) {
                                    Text("Contact name (e.g. Hardware Vault, Alex)", color = VigilPalette.InkMuted, fontSize = 14.sp)
                                }
                                BasicTextField(
                                    value = nameInput,
                                    onValueChange = {
                                        if (it.length <= 32) {
                                            nameInput = it
                                            formError = null
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    textStyle = TextStyle(color = VigilPalette.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        // Address or .skr with Paste
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (addressInput.isEmpty()) {
                                        Text("Base58 address or name.skr", color = VigilPalette.InkMuted, fontSize = 13.5.sp)
                                    }
                                    BasicTextField(
                                        value = addressInput,
                                        onValueChange = {
                                            addressInput = it
                                            formError = null
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                        textStyle = TextStyle(
                                            color = VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Mono,
                                            fontSize = 13.sp,
                                        ),
                                        cursorBrush = SolidColor(VigilPalette.Volt),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = VigilPalette.SurfaceHigh,
                                    modifier = Modifier.vigilPressable(scaleDown = 0.94f) {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                        if (clip.isNotBlank()) {
                                            addressInput = clip
                                            formError = null
                                        }
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_v_paste),
                                            contentDescription = "Paste",
                                            tint = VigilPalette.Volt,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text("Paste", color = VigilPalette.Volt, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        val cleanAddr = addressInput.trim()
                        if (SolanaMath.isValidBase58Address(cleanAddr) && cleanAddr.length >= 16) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = VigilPalette.Safe, fontWeight = FontWeight.SemiBold)) {
                                        append("Verified Base58: ")
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                        append(cleanAddr.take(6))
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.InkMuted)) {
                                        append(" ... ")
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                        append(cleanAddr.takeLast(6))
                                    }
                                },
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                            )
                        }

                        // Optional Note
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                if (noteInput.isEmpty()) {
                                    Text("Note (optional)", color = VigilPalette.InkMuted, fontSize = 13.5.sp)
                                }
                                BasicTextField(
                                    value = noteInput,
                                    onValueChange = { if (it.length <= 60) noteInput = it },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    textStyle = TextStyle(color = VigilPalette.InkPrimary, fontSize = 13.5.sp),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        formError?.let { err ->
                            Text(text = err, color = VigilPalette.Danger, fontSize = 12.sp)
                        }

                        Button(
                            onClick = {
                                keyboard?.hide()
                                val err = onSaveContact(editId, nameInput, addressInput, noteInput)
                                if (err != null) {
                                    HapticEngine.pulseError(ctx)
                                    formError = err
                                } else {
                                    HapticEngine.pulseConfirm(ctx)
                                    resetEditor(false)
                                }
                            },
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(
                                text = if (editId != null) "Update contact" else "Save contact",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (state.addressBookContacts.size >= 3) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text("Search saved contacts", color = VigilPalette.InkMuted, fontSize = 13.5.sp)
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = VigilPalette.InkPrimary, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (filteredContacts.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_contacts),
                            contentDescription = null,
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = if (state.addressBookContacts.isEmpty()) "No saved contacts yet" else "No matching contacts",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        )
                        Text(
                            text = "Save frequent Solana wallets or .skr domains to avoid address-poisoning mistakes when sending SOL or SPL tokens.",
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
                SettingsGroupCard {
                    filteredContacts.forEachIndexed { idx, contact ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = contact.name,
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (contact.addressOrDomain.endsWith(".skr", ignoreCase = true)) {
                                            contact.addressOrDomain
                                        } else {
                                            PriceFormatter.shortAddress(contact.addressOrDomain, 6, 6)
                                        },
                                        color = VigilPalette.InkSecondary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 12.5.sp,
                                    )
                                    if (contact.note.isNotBlank()) {
                                        Text(
                                            text = contact.note,
                                            color = VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = VigilPalette.Volt,
                                        modifier = Modifier
                                            .height(38.dp)
                                            .vigilPressable(scaleDown = 0.94f) {
                                                onSendToContact(contact)
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_send),
                                                contentDescription = null,
                                                tint = VigilPalette.OnVolt,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = "Send",
                                                color = VigilPalette.OnVolt,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = VigilPalette.SurfaceMid,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .vigilPressable(scaleDown = 0.92f) {
                                                onInspectContactWallet(contact.addressOrDomain)
                                            },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_xray),
                                                contentDescription = "Inspect wallet",
                                                tint = VigilPalette.InkSecondary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = VigilPalette.SurfaceMid,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .vigilPressable(scaleDown = 0.92f) {
                                                editId = contact.id
                                                nameInput = contact.name
                                                addressInput = contact.addressOrDomain
                                                noteInput = contact.note
                                                formError = null
                                                showEditor = true
                                            },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_v_edit),
                                                contentDescription = "Edit contact",
                                                tint = VigilPalette.InkSecondary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = VigilPalette.DangerSurface,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .vigilPressable(scaleDown = 0.92f) {
                                                onDeleteContact(contact.id)
                                            },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_trash),
                                                contentDescription = "Delete contact",
                                                tint = VigilPalette.Danger,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (idx < filteredContacts.lastIndex) {
                            SettingsHairline()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Sub-Page 4: Home Screen Widget, Quick Audit & Push Notifications
 */
@Composable
fun WidgetAlertsSettingsScreen(
    onOpenWidgetConfig: () -> Unit,
    onPreviewNotification: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VigilSubScreenHeader(
                title = "Widget & Notifications",
                subtitle = "Home screen portfolio widget, Quick Audit, and alerts",
                onBack = onBack,
            )

            SettingsSectionLabel("Home Screen & Cross-App Tools")
            SettingsGroupCard {
                SettingsNavRow(
                    iconRes = R.drawable.ic_action_widget,
                    iconTint = VigilPalette.Volt,
                    title = "Home screen widget",
                    subtitle = "Configure live wallet portfolio or 4 watched tokens",
                    onClick = onOpenWidgetConfig,
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_overlay,
                    iconTint = VigilPalette.Volt,
                    title = "Quick Audit floating card",
                    subtitle = "Select or share any Solana address in Telegram, X, or Chrome",
                    badgeText = "Try demo",
                    onClick = {
                        val demoIntent = Intent(ctx, QuickAuditActivity::class.java).apply {
                            putExtra(QuickAuditActivity.EXTRA_DEMO_TEXT, "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN")
                        }
                        runCatching { ctx.startActivity(demoIntent) }
                    },
                )
            }

            SettingsSectionLabel("Push Notifications")
            SettingsGroupCard {
                SettingsNavRow(
                    iconRes = R.drawable.ic_bell_ping,
                    iconTint = VigilPalette.Safe,
                    title = "Send preview alert",
                    subtitle = "Test how VIGIL price, exit-plan, and outflow alerts vibrate and appear",
                    badgeText = "Test",
                    onClick = onPreviewNotification,
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_settings,
                    iconTint = VigilPalette.InkSecondary,
                    title = "Android notification settings",
                    subtitle = "Manage sound, lock-screen visibility, and priority channels",
                    onClick = {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            }
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", ctx.packageName, null)
                            }
                        }
                        runCatching { ctx.startActivity(intent) }
                    },
                )
            }
        }
    }
}

/**
 * Dedicated Sub-Page 5: Solana Network & Diagnostics
 */
@Composable
fun NetworkDiagnosticsScreen(
    state: VigilUiState,
    onSelectCluster: (String) -> Unit,
    onRequestDevnetAirdrop: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val isDevnet = state.solanaCluster == "devnet"

    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VigilSubScreenHeader(
                title = "Network & Sandbox",
                subtitle = "Switch between Mainnet and Devnet without disconnecting your wallet",
                onBack = onBack,
            )

            SettingsSectionLabel("Active Solana Cluster")
            SettingsGroupCard {
                listOf(
                    Triple(
                        "mainnet",
                        "Solana Mainnet",
                        "Real balances, live Jupiter swaps, SPL transfers, and rent reclamation",
                    ),
                    Triple(
                        "devnet",
                        "Solana Devnet Sandbox",
                        "Risk-free testing with real on-chain Devnet mirror SPL swaps, sends, and rent claims",
                    ),
                ).forEachIndexed { idx, (id, title, desc) ->
                    val selected = state.solanaCluster == id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onSelectCluster(id)
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = title,
                                color = if (selected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                            )
                            Text(
                                text = desc,
                                color = VigilPalette.InkSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        if (selected) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check_circle),
                                contentDescription = "Selected",
                                tint = VigilPalette.Volt,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    if (idx == 0) SettingsHairline()
                }
            }

            if (isDevnet) {
                SettingsSectionLabel("Devnet Test Faucet")
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsIconBadge(
                                    iconRes = R.drawable.ic_faucet,
                                    tint = VigilPalette.Volt,
                                    bg = VigilPalette.VoltContainer,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Devnet test SOL",
                                        color = VigilPalette.InkPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                    )
                                    Text(
                                        text = "Fund your connected wallet to test swaps and transfers",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = if (state.isRequestingAirdrop) VigilPalette.SurfaceMid else VigilPalette.Volt,
                                modifier = Modifier
                                    .height(42.dp)
                                    .vigilPressable(enabled = !state.isRequestingAirdrop, scaleDown = 0.95f) {
                                        onRequestDevnetAirdrop()
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (state.isRequestingAirdrop) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = VigilPalette.Volt,
                                        )
                                        Text("Funding", color = VigilPalette.InkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    } else {
                                        Text("Get SOL", color = VigilPalette.OnVolt, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        state.airdropStatusMessage?.let { statusMsg ->
                            Text(
                                text = statusMsg,
                                color = if (state.airdropStatusIsError) VigilPalette.Caution else VigilPalette.Safe,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            if (state.airdropStatusIsError && state.walletAddress != null) {
                                Surface(
                                    shape = RoundedCornerShape(11.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .vigilPressable(scaleDown = 0.97f) {
                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Solana address", state.walletAddress))
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://faucet.solana.com")))
                                            }
                                        },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Copy address & open faucet.solana.com",
                                            color = VigilPalette.Volt,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsSectionLabel("Telemetry Status")
            SettingsGroupCard {
                DiagnosticsValueRow(
                    label = "Market intelligence",
                    value = when (state.dataSourceMode) {
                        DataSourceMode.PROXY_CONNECTED -> "CoinGecko Pro Cloud Connected"
                        DataSourceMode.DIRECT_PUBLIC_FALLBACK -> "Direct Public Fallback"
                        DataSourceMode.OFFLINE -> if (state.isOnline) "Connecting..." else "Offline"
                    },
                    valueColor = when (state.dataSourceMode) {
                        DataSourceMode.PROXY_CONNECTED -> VigilPalette.Safe
                        DataSourceMode.DIRECT_PUBLIC_FALLBACK -> VigilPalette.Caution
                        DataSourceMode.OFFLINE -> VigilPalette.InkMuted
                    },
                )
                SettingsHairline()
                DiagnosticsValueRow(
                    label = "Solana RPC endpoint",
                    value = if (isDevnet) SolanaRpcClient.DEVNET_RPC.removePrefix("https://")
                    else SolanaRpcClient.PUBLICNODE_MAINNET_RPC.removePrefix("https://"),
                    mono = true,
                )
                SettingsHairline()
                DiagnosticsValueRow(
                    label = "Device connectivity",
                    value = if (state.isOnline) "Online" else "No internet connection",
                    valueColor = if (state.isOnline) VigilPalette.Safe else VigilPalette.Danger,
                )
            }
        }
    }
}

/**
 * Dedicated Sub-Page 6: About VIGIL
 */
@Composable
fun AboutVigilScreen(
    onReplayWelcomeTour: () -> Unit,
    onClearMarketCache: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = VigilPalette.Canvas) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VigilSubScreenHeader(
                title = "About VIGIL",
                subtitle = "Solana security, market radar, and self-custody protection",
                onBack = onBack,
            )

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(60.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(R.drawable.ic_vigil_logo),
                                contentDescription = "VIGIL",
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                    Text(
                        text = "VIGIL for Solana Seeker",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "100% self-custody architecture. Private keys never enter VIGIL; every transfer, swap, and account cleanup is signed inside your own Solana Mobile Wallet Adapter app.",
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            SettingsSectionLabel("Support & Maintenance")
            SettingsGroupCard {
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_shield_check,
                    iconTint = VigilPalette.Volt,
                    title = "Replay welcome tour",
                    subtitle = "Walk through VIGIL security features and setup again",
                    onClick = onReplayWelcomeTour,
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_refresh,
                    iconTint = VigilPalette.InkPrimary,
                    title = "Clear cached market data",
                    subtitle = "Purge local token feed snapshots and reload live prices",
                    onClick = onClearMarketCache,
                )
            }

            CoinGeckoFooter()
        }
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        color = VigilPalette.InkMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun SettingsGroupCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsHairline() {
    HorizontalDivider(
        color = VigilPalette.Hairline,
        thickness = 0.5.dp,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun SettingsIconBadge(
    iconRes: Int,
    tint: Color,
    bg: Color = VigilPalette.SurfaceMid,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SettingsNavRow(
    iconRes: Int,
    iconTint: Color,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .vigilPressable(scaleDown = 0.985f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsIconBadge(iconRes = iconRes, tint = iconTint)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = VigilPalette.InkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = VigilPalette.VoltContainer,
                ) {
                    Text(
                        text = badgeText,
                        color = VigilPalette.Volt,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = VigilPalette.InkMuted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    iconRes: Int,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(enabled = enabled) {
                HapticEngine.pulseTick(ctx)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsIconBadge(iconRes = iconRes, tint = iconTint)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = if (enabled) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = {
                HapticEngine.pulseTick(ctx)
                onCheckedChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = VigilPalette.OnVolt,
                checkedTrackColor = VigilPalette.Volt,
                checkedBorderColor = VigilPalette.Volt,
                uncheckedThumbColor = VigilPalette.InkMuted,
                uncheckedTrackColor = VigilPalette.SurfaceMid,
                uncheckedBorderColor = VigilPalette.BorderSubtle,
            ),
        )
    }
}

@Composable
private fun DiagnosticsValueRow(
    label: String,
    value: String,
    valueColor: Color = VigilPalette.InkPrimary,
    mono: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = VigilPalette.InkMuted, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = valueColor,
            fontFamily = if (mono) VigilFonts.Mono else VigilFonts.Body,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
