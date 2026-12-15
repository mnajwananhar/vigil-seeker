package com.vigilseeker.app.ui.screens

import android.Manifest
import android.app.Activity
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as AndroidIcon
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vigilseeker.app.assist.VigilMediaScreenScanner
import com.vigilseeker.app.assist.VigilQuickTileService
import com.vigilseeker.app.assist.VigilVoiceInteractionService
import com.vigilseeker.app.assist.VigilVoiceWakeService
import com.vigilseeker.app.data.GuardAlertStore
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
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.PinSetupMode
import com.vigilseeker.app.data.VigilSubScreen
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSectionOverline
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
    onOpenWalletCleanup: (preferApprovals: Boolean) -> Unit,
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
    val cleanupReport = state.walletCleanupReport
    val cleanupEmptyCount = cleanupReport?.emptyAccounts?.size ?: 0
    val cleanupDustCount = cleanupReport?.dustAccounts?.size ?: 0
    val cleanupApprovalCount = cleanupReport?.activeApprovals?.size ?: 0
    val tokenAccountsSummary = when {
        cleanupReport == null -> "Close empty accounts, burn dust, revoke delegates"
        cleanupApprovalCount > 0 && cleanupEmptyCount > 0 ->
            "$cleanupEmptyCount empty, $cleanupApprovalCount active ${if (cleanupApprovalCount == 1) "approval" else "approvals"}"
        cleanupApprovalCount > 0 ->
            "$cleanupApprovalCount active token ${if (cleanupApprovalCount == 1) "approval" else "approvals"} to review"
        cleanupEmptyCount > 0 ->
            "$cleanupEmptyCount empty ${if (cleanupEmptyCount == 1) "account" else "accounts"}, +${String.format(Locale.US, "%.4f", cleanupReport.totalReclaimableSol)} SOL rent"
        cleanupDustCount > 0 ->
            "$cleanupDustCount dust ${if (cleanupDustCount == 1) "account" else "accounts"} under $1"
        else -> "Close empty accounts, burn dust, revoke delegates"
    }
    val slippageLabel = String.format(Locale.US, "%.1f%% slippage", state.swapSlippageBps / 100.0)
    val displaySummary = "$slippageLabel, ${if (state.hapticsEnabled) "haptics on" else "haptics off"}"
    val contactCount = state.addressBookContacts.size
    val contactsSummary = if (contactCount == 0) {
        "Save trusted Solana recipients"
    } else {
        "$contactCount saved ${if (contactCount == 1) "contact" else "contacts"}"
    }
    val networkSummary = if (state.solanaCluster == "devnet") {
        "Solana Devnet (Testnet mode)"
    } else {
        "Solana Mainnet"
    }

    VigilAmbientSurface {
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
                subtitle = "Security, trading preferences, contacts, and network",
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
                                        if (state.solanaCluster == "devnet") {
                                            Text(
                                                text = "DEVNET",
                                                color = VigilPalette.Caution,
                                                fontFamily = VigilFonts.Mono,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.2.sp,
                                            )
                                        }
                                    }
                                    Text(
                                        text = when {
                                            state.sgt.hasOnChainSgt -> "Seeker Genesis verified, unified wallet"
                                            state.sgt.isSeekerHardware -> "Seeker device, unified wallet"
                                            else -> PriceFormatter.shortAddress(walletAddr, 8, 8)
                                        },
                                        color = VigilPalette.InkMuted,
                                        fontFamily = if (state.sgt.hasOnChainSgt || state.sgt.isSeekerHardware) VigilFonts.Body else VigilFonts.Mono,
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
                if (state.walletAddress != null) {
                    SettingsHairline()
                    SettingsNavRow(
                        iconRes = R.drawable.ic_v_sliders,
                        iconTint = if (cleanupApprovalCount > 0) VigilPalette.Caution else VigilPalette.InkPrimary,
                        title = "Token accounts & approvals",
                        subtitle = tokenAccountsSummary,
                        badgeText = if (cleanupApprovalCount > 0) "Review" else null,
                        onClick = { onOpenWalletCleanup(cleanupApprovalCount > 0 && cleanupEmptyCount == 0) },
                    )
                }
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_sliders,
                    iconTint = VigilPalette.Safe,
                    title = "Trading & Haptics",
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
                    title = "Quick Scan, Widget & Alerts",
                    subtitle = "Screen assistant, Quick Tile, home widget, push alerts",
                    onClick = { onNavigateSubScreen(VigilSubScreen.SETTINGS_WIDGET_ALERTS) },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_mark_solana,
                    iconTint = if (state.solanaCluster == "devnet") VigilPalette.Caution else VigilPalette.InkPrimary,
                    title = "Network",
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
    onToggleHideInRecents: (Boolean) -> Unit,
    onShowMessage: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val biometricSupported = remember(ctx) { BiometricAuthHelper.isBiometricAvailable(ctx) }

    VigilAmbientSurface {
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
                        subtitle = "Require PIN or biometrics before signing sends, swaps, or account actions",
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
 * Dedicated Sub-Page 2: Trading & Haptics Preferences (Default Swap Slippage, Tactile Haptics)
 */
@Composable
fun DisplayTradingScreen(
    state: VigilUiState,
    @Suppress("UNUSED_PARAMETER") onSelectDisplayCurrency: (DisplayCurrency) -> Unit,
    onSelectDefaultSlippageBps: (Int) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current

    VigilAmbientSurface {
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
                title = "Trading & Haptics",
                subtitle = "Default swap slippage and tactile feedback",
                onBack = onBack,
            )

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
    var pendingDeleteContact by remember { mutableStateOf<AddressBookContact?>(null) }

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

    VigilAmbientSurface {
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
                subtitle = "Saved Solana & .skr contacts",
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
                                        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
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
                                        append("Resolved address: ")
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
                        if (query.isNotEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { query = "" },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Clear search",
                                    tint = VigilPalette.InkMuted,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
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
                        VexMascot(
                            mood = VexMood.CALM,
                            size = 84.dp,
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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

                                Spacer(Modifier.width(10.dp))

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
                                        modifier = Modifier.padding(horizontal = 14.dp),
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
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .vigilPressable(scaleDown = 0.95f) {
                                            onInspectContactWallet(contact.addressOrDomain)
                                        },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_xray),
                                            contentDescription = null,
                                            tint = VigilPalette.InkSecondary,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text("Inspect", color = VigilPalette.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .vigilPressable(scaleDown = 0.95f) {
                                            editId = contact.id
                                            nameInput = contact.name
                                            addressInput = contact.addressOrDomain
                                            noteInput = contact.note
                                            formError = null
                                            showEditor = true
                                        },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_v_edit),
                                            contentDescription = null,
                                            tint = VigilPalette.InkSecondary,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text("Edit", color = VigilPalette.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = VigilPalette.DangerSurface,
                                    modifier = Modifier
                                        .height(34.dp)
                                        .vigilPressable(scaleDown = 0.95f) {
                                            pendingDeleteContact = contact
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_trash),
                                            contentDescription = "Delete contact",
                                            tint = VigilPalette.Danger,
                                            modifier = Modifier.size(13.dp),
                                        )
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

        pendingDeleteContact?.let { target ->
            com.vigilseeker.app.ui.components.VigilConfirmDialog(
                title = "Remove ${target.name}?",
                body = "This removes ${target.addressOrDomain} from your saved Address Book.",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = {
                    pendingDeleteContact = null
                    onDeleteContact(target.id)
                },
                onDismiss = { pendingDeleteContact = null },
            )
        }
    }
}

/**
 * Dedicated Sub-Page 4: Home Screen Widget & Push Notifications
 */
@Composable
fun WidgetAlertsSettingsScreen(
    onOpenWidgetConfig: () -> Unit,
    onPreviewNotification: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isDefaultAssistant by remember { mutableStateOf(isVigilDefaultAssistant(ctx)) }
    val hasScreenCapture by VigilMediaScreenScanner.isReady.collectAsState()
    val voiceWakeListening by VigilVoiceWakeService.isListening.collectAsState()
    var voiceWakePref by remember { mutableStateOf(GuardAlertStore(ctx).loadVoiceWakeEnabled()) }
    val voiceWakeActive = voiceWakeListening || voiceWakePref

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            voiceWakePref = true
            VigilVoiceWakeService.start(ctx, res.resultCode, res.data)
            Toast.makeText(ctx, "Say \"VIGIL\" over any app to scan the screen", Toast.LENGTH_SHORT).show()
        } else {
            // Still allow voice wake + clipboard fallback if screen share was cancelled
            voiceWakePref = true
            VigilVoiceWakeService.start(ctx)
            Toast.makeText(ctx, "Voice wake active (grant screen scan anytime for zero-copy OCR)", Toast.LENGTH_LONG).show()
        }
    }

    fun launchScreenCaptureConsent() {
        val mpm = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (mpm != null) {
            runCatching { screenCaptureLauncher.launch(mpm.createScreenCaptureIntent()) }.onFailure {
                voiceWakePref = true
                VigilVoiceWakeService.start(ctx)
            }
        } else {
            voiceWakePref = true
            VigilVoiceWakeService.start(ctx)
        }
    }

    val voiceWakePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            launchScreenCaptureConsent()
        } else {
            voiceWakePref = false
            Toast.makeText(ctx, "Microphone permission is required for hands-free \"VIGIL\"", Toast.LENGTH_LONG).show()
        }
    }

    DisposableEffect(lifecycleOwner, ctx) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultAssistant = isVigilDefaultAssistant(ctx)
                voiceWakePref = GuardAlertStore(ctx).loadVoiceWakeEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    VigilAmbientSurface {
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
                title = "Voice & Screen Radar",
                subtitle = "Hands-free wake word, screen scan, Quick Tile, and widget",
                onBack = onBack,
            )

            SettingsSectionLabel("Hands-Free Voice & Screen Radar")
            SettingsGroupCard {
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_v_mic,
                    iconTint = if (voiceWakeActive) VigilPalette.Safe else VigilPalette.Volt,
                    title = "Say \"VIGIL\" hands-free",
                    subtitle = if (voiceWakeActive) {
                        "Listening offline on-device for \"VIGIL\" over WhatsApp, Telegram, X, and all apps"
                    } else {
                        "Say \"VIGIL\" over any app to glow and scan the whole screen automatically"
                    },
                    checked = voiceWakeActive,
                    onCheckedChange = { enable ->
                        if (enable) {
                            val needed = buildList {
                                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                    add(Manifest.permission.RECORD_AUDIO)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            if (needed.isEmpty()) {
                                launchScreenCaptureConsent()
                            } else {
                                voiceWakePermLauncher.launch(needed.toTypedArray())
                            }
                        } else {
                            voiceWakePref = false
                            VigilVoiceWakeService.stop(ctx)
                        }
                    },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_overlay,
                    iconTint = if (hasScreenCapture) VigilPalette.Safe else VigilPalette.Volt,
                    title = "Live Screen Scan (OCR & QR)",
                    subtitle = if (hasScreenCapture) {
                        "Active: saying \"VIGIL\" reads chat CAs, memes, links, and QRs over any app"
                    } else {
                        "Grant 1-tap screen scan consent so saying \"VIGIL\" reads WA, Telegram, and X automatically"
                    },
                    badgeText = if (hasScreenCapture) "Active" else "Enable",
                    onClick = {
                        val hasMic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                        if (!hasMic) {
                            voiceWakePermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        } else {
                            launchScreenCaptureConsent()
                        }
                    },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_v_shield_check,
                    iconTint = if (isDefaultAssistant) VigilPalette.Safe else VigilPalette.InkPrimary,
                    title = "Digital Assistant (Hold Power)",
                    subtitle = if (isDefaultAssistant) {
                        "Holding Power 2s or swiping bottom corner also triggers VIGIL scan"
                    } else {
                        "Optional: replace Power-hold shortcut with VIGIL, or keep your current assistant"
                    },
                    badgeText = if (isDefaultAssistant) "Active" else "Optional",
                    onClick = {
                        val assistIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
                        runCatching { ctx.startActivity(assistIntent) }.onFailure {
                            runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                        }
                    },
                )
                SettingsHairline()
                SettingsNavRow(
                    iconRes = R.drawable.ic_action_scan,
                    iconTint = VigilPalette.Volt,
                    title = "Add Quick Settings tile",
                    subtitle = "Pull down Quick Settings and tap VIGIL Scan over any chat or browser",
                    badgeText = "Add tile",
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val sbm = ctx.getSystemService(StatusBarManager::class.java)
                            if (sbm != null) {
                                sbm.requestAddTileService(
                                    ComponentName(ctx, VigilQuickTileService::class.java),
                                    "VIGIL Scan",
                                    AndroidIcon.createWithResource(ctx, R.drawable.ic_notif_vigil),
                                    ctx.mainExecutor,
                                ) { resultCode ->
                                    val msg = when (resultCode) {
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "VIGIL Scan added to Quick Settings"
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "VIGIL Scan is already in Quick Settings"
                                        else -> null
                                    }
                                    if (msg != null) {
                                        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        } else {
                            Toast.makeText(
                                ctx,
                                "Pull down Quick Settings and tap Edit to add VIGIL Scan",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                )
            }

            SettingsSectionLabel("Home Screen Widget")
            SettingsGroupCard {
                SettingsNavRow(
                    iconRes = R.drawable.ic_action_widget,
                    iconTint = VigilPalette.Volt,
                    title = "Home screen widget",
                    subtitle = "Configure live wallet portfolio or 4 watched tokens",
                    onClick = onOpenWidgetConfig,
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

    VigilAmbientSurface {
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
                title = "Network",
                subtitle = "Solana Mainnet is active by default",
                onBack = onBack,
            )

            SettingsSectionLabel("Primary Network")
            SettingsGroupCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = isDevnet) {
                            HapticEngine.pulseTick(ctx)
                            onSelectCluster("mainnet")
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
                            text = "Solana Mainnet",
                            color = if (!isDevnet) VigilPalette.Safe else VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                        )
                        Text(
                            text = "Live balances, Jupiter swaps, SPL transfers, and SOL rent recovery",
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    if (!isDevnet) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check_circle),
                            contentDescription = "Active",
                            tint = VigilPalette.Safe,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            SettingsSectionLabel("Developer Settings")
            SettingsGroupCard {
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_faucet,
                    iconTint = if (isDevnet) VigilPalette.Caution else VigilPalette.InkMuted,
                    title = "Testnet mode (Devnet)",
                    subtitle = if (isDevnet) {
                        "Active using Solana Devnet test network"
                    } else {
                        "Switch temporarily to Solana Devnet for testing"
                    },
                    checked = isDevnet,
                    onCheckedChange = { enableDevnet ->
                        onSelectCluster(if (enableDevnet) "devnet" else "mainnet")
                    },
                )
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
                                        text = "Fund your connected wallet to test Devnet transfers",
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
    VigilAmbientSurface {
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
                    VexMascot(
                        mood = VexMood.CALM,
                        size = 78.dp,
                    )
                    Text(
                        text = "VIGIL for Solana Seeker",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME}",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "100% self-custody architecture. Private keys never enter VIGIL; every transfer, swap, and token account action is signed inside your own Solana Mobile Wallet Adapter app.",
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
                    iconRes = R.drawable.ic_trash,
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
    VigilSectionOverline(
        text = text,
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
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                )
                Text(
                    text = subtitle,
                    color = VigilPalette.InkMuted,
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
                Text(
                    text = badgeText,
                    color = VigilPalette.Volt,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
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
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                )
                Text(
                    text = subtitle,
                    color = VigilPalette.InkMuted,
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

private fun isVigilDefaultAssistant(ctx: Context): Boolean {
    val assist = runCatching {
        Settings.Secure.getString(ctx.contentResolver, "assistant")
    }.getOrNull().orEmpty()
    val voice = runCatching {
        Settings.Secure.getString(ctx.contentResolver, "voice_interaction_service")
    }.getOrNull().orEmpty()
    return assist.contains(ctx.packageName, ignoreCase = true) ||
        voice.contains(ctx.packageName, ignoreCase = true)
}
