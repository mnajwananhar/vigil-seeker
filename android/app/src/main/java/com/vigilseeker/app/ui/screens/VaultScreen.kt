package com.vigilseeker.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilPortfolioHealthGauge
import com.vigilseeker.app.ui.components.VigilSkeletonBox
import com.vigilseeker.app.ui.components.VigilTokenAvatarWithSafety
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.QrCodeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Tab 4: Wallet — Ground-up Solflare + Jupiter Mobile + WHOOP + OKX Redesign.
 * - Zero stock Icons.Rounded.*, zero 1dp cages, zero OutlinedTextField boxes, zero redundant 3-button bar.
 * - Connected: Full-width machined carbon Seeker Pass hero backed by bespoke card_seeker_pass_carbon.png,
 *   sculptural split-contrast balance (whole dollars #F5F2EB + muted decimals #948E84), top-right QR modal trigger,
 *   honest on-chain SGT verification badge ONLY when verified, and 2 clean tonal pills (Receive | Verify pass).
 * - Disconnected: Single composed dark hero with bespoke art_empty_wallet.png + Connect wallet + sample link.
 * - Strict $0 honesty: Never renders "100 Holdings clear" on empty $0 / 0-token wallets.
 * - Borderless Inspect any wallet / .skr lookup + persistent chronological Recent activity receipts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    state: VigilUiState,
    onOpenSettings: () -> Unit,
    onConnect: () -> Unit,
    onRefreshWallet: () -> Unit,
    onVerifyPass: () -> Unit,
    onRetryOwnScan: () -> Unit,
    onInspectSampleWhale: () -> Unit,
    onXrayAddressChange: (String) -> Unit,
    onRunXray: (String) -> Unit,
    onInspectHoldingMint: (String) -> Unit,
    onCopyFeedback: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lookupFocus = remember { FocusRequester() }
    var showReceiveQrModal by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilPalette.Canvas)
            .imePadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = VigilSpacing.bottomDockClearance + 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Editorial Single-Row Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Wallet",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.walletAddress != null) {
                        Surface(
                            onClick = {
                                if (!state.isCheckingSgt) {
                                    HapticEngine.pulseTick(ctx)
                                    onRefreshWallet()
                                }
                            },
                            shape = CircleShape,
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.size(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isCheckingSgt) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = VigilPalette.Volt,
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_refresh),
                                        contentDescription = "Refresh wallet",
                                        tint = VigilPalette.InkSecondary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onOpenSettings()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = "Settings",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Hero: Disconnected Composed Art OR Connected CNC Machined Carbon Seeker Pass
        item {
            if (state.walletAddress == null) {
                DisconnectedWalletHero(
                    walletAvailability = state.walletAvailability,
                    isBusy = state.isWalletBusy,
                    onConnect = {
                        HapticEngine.pulseTick(ctx)
                        onConnect()
                    },
                    onInspectSample = {
                        HapticEngine.pulseTick(ctx)
                        onInspectSampleWhale()
                    },
                )
            } else {
                ConnectedSeekerPassHero(
                    state = state,
                    onOpenQr = {
                        HapticEngine.pulseTick(ctx)
                        showReceiveQrModal = true
                    },
                    onVerifyPass = {
                        HapticEngine.pulseTick(ctx)
                        onVerifyPass()
                    },
                    onCopyAddress = { addr ->
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Solana address", addr))
                        HapticEngine.pulseTick(ctx)
                        onCopyFeedback("Wallet address copied")
                    },
                )
            }
        }

        // Connected Wallet Protection (Strict $0 Honesty — Only When Connected)
        if (state.walletAddress != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Wallet protection",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )

                    when {
                        state.isScanningOwnWallet && state.ownWalletXray == null -> {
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
                                    VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(74.dp))
                                    VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(50.dp))
                                    VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(50.dp))
                                }
                            }
                        }

                        state.ownWalletError != null && state.ownWalletXray == null -> {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = state.ownWalletError,
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Surface(
                                        onClick = onRetryOwnScan,
                                        shape = RoundedCornerShape(10.dp),
                                        color = VigilPalette.Volt,
                                    ) {
                                        Text(
                                            text = "Retry",
                                            color = VigilPalette.OnVolt,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }

                        state.ownWalletXray != null -> {
                            WalletProtectionResultCard(
                                xray = state.ownWalletXray,
                                isOwnWallet = true,
                                onInspectHoldingMint = onInspectHoldingMint,
                                onOpenSettings = onOpenSettings,
                                onInspectSample = onInspectSampleWhale,
                            )
                        }
                    }
                }
            }
        }

        // Separate Borderless "Inspect any wallet or .skr" Lookup
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Inspect any wallet",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = "Try sample whale",
                        color = VigilPalette.Volt,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onInspectSampleWhale()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                // Single Borderless Tonal Lookup Bar (ZERO OutlinedTextField!)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { runCatching { lookupFocus.requestFocus() } },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .padding(end = 8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (state.xrayInputAddress.isEmpty()) {
                                Text(
                                    text = "Solana address or name.skr",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = state.xrayInputAddress,
                                onValueChange = onXrayAddressChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontFamily = VigilFonts.Body,
                                ),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboard?.hide()
                                        onRunXray(state.xrayInputAddress)
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(lookupFocus),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                    if (clip.isNotBlank()) {
                                        HapticEngine.pulseTick(ctx)
                                        onXrayAddressChange(clip)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_paste),
                                contentDescription = "Paste wallet address",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Surface(
                            onClick = {
                                keyboard?.hide()
                                if (!state.isScanningXray) {
                                    HapticEngine.pulseTick(ctx)
                                    onRunXray(state.xrayInputAddress)
                                }
                            },
                            shape = RoundedCornerShape(11.dp),
                            color = VigilPalette.Volt,
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.isScanningXray) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = VigilPalette.OnVolt,
                                    )
                                } else {
                                    Text(
                                        text = "Scan",
                                        color = VigilPalette.OnVolt,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.xrayError != null) {
                    Text(
                        text = state.xrayError,
                        color = VigilPalette.Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                if (state.isScanningXray && state.walletXray == null) {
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
                            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(72.dp))
                            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(48.dp))
                            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(48.dp))
                        }
                    }
                }

                state.walletXray?.let { externalXray ->
                    WalletProtectionResultCard(
                        xray = externalXray,
                        isOwnWallet = false,
                        onInspectHoldingMint = onInspectHoldingMint,
                        onOpenSettings = onOpenSettings,
                        onInspectSample = onInspectSampleWhale,
                    )
                }
            }
        }

        // Persistent Chronological Recent Activity Receipts
        if (state.activityReceipts.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Recent activity",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val list = state.activityReceipts.take(12)
                            list.forEachIndexed { idx, rec ->
                                ActivityReceiptRow(
                                    receipt = rec,
                                    onClick = {
                                        if (!rec.explorerUrl.isNullOrBlank()) {
                                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rec.explorerUrl))) }
                                        } else {
                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Signature", rec.signatureBase58))
                                            HapticEngine.pulseTick(ctx)
                                            onCopyFeedback("Signature copied")
                                        }
                                    },
                                )
                                if (idx < list.lastIndex) {
                                    HorizontalDivider(
                                        color = VigilPalette.Hairline,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { CoinGeckoFooter() }
    }

    // Native Pure-White Receive QR Sheet Triggered from Seeker Pass Top-Right QR Icon / Receive Pill
    val connectedAddr = state.walletAddress
    if (showReceiveQrModal && connectedAddr != null) {
        val uri = remember(connectedAddr, state.walletSkrDomain) {
            QrCodeGenerator.buildSolanaPayUri(
                recipient = connectedAddr,
                amountSol = null,
                label = state.walletSkrDomain ?: "VIGIL Seeker",
                message = null,
            )
        }
        val qrBitmap by produceState<Bitmap?>(initialValue = null, key1 = uri) {
            value = withContext(Dispatchers.Default) { QrCodeGenerator.generateBitmap(uri, sizePx = 560) }
        }
        ModalBottomSheet(
            onDismissRequest = { showReceiveQrModal = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = VigilPalette.Canvas,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.BorderSubtle),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Receive SOL",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Surface(
                        onClick = { showReceiveQrModal = false },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = state.walletSkrDomain ?: "Solana address",
                            color = Color(0xFF5A554E),
                            fontFamily = if (state.walletSkrDomain != null) VigilFonts.Mono else VigilFonts.Body,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = "Wallet QR code",
                                modifier = Modifier.size(220.dp),
                            )
                        } else {
                            Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = VigilPalette.Volt)
                            }
                        }
                        Text(
                            text = connectedAddr,
                            color = Color(0xFF141311),
                            fontFamily = VigilFonts.Mono,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
                Button(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Solana address", connectedAddr))
                        HapticEngine.pulseTick(ctx)
                        onCopyFeedback("Wallet address copied")
                        showReceiveQrModal = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Copy address", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun DisconnectedWalletHero(
    walletAvailability: String,
    isBusy: Boolean,
    onConnect: () -> Unit,
    onInspectSample: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.art_empty_wallet),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(136.dp),
            )
            Text(
                text = "Connect your Solana wallet",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (walletAvailability == "NONE") {
                    "No Solana wallet app found yet. Install Solflare, Phantom, or Seed Vault to connect and sign."
                } else {
                    "Scan every token you hold, verify your Seeker Pass, and sign swaps directly from your phone."
                },
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onConnect,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.OnVolt,
                    )
                } else {
                    Text("Connect wallet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ConnectedSeekerPassHero(
    state: VigilUiState,
    onOpenQr: () -> Unit,
    onVerifyPass: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    val wallet = state.walletAddress ?: return
    val solAmt = state.solBalanceCluster ?: 0.0
    val solValUsd = solAmt * state.market.solPriceUsd
    val totalUsd = state.ownWalletXray?.totalValueUsd?.takeIf { it > solValUsd } ?: solValUsd
    val (wholeStr, decStr) = splitUsdBalance(totalUsd)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Full-Width Machined Carbon Topographic Seeker Pass Card (22dp)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Image(
                    painter = painterResource(R.drawable.card_seeker_pass_carbon),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.72f,
                    modifier = Modifier.matchParentSize(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x660B0A09),
                                    Color(0xB80B0A09),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Top Row: Honest SGT Badge (only when verified!) + Network + Crisp QR Icon Shortcut
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (state.sgt.hasOnChainSgt) R.drawable.ic_risk_verified else R.drawable.ic_wallet_connected,
                                ),
                                contentDescription = null,
                                tint = if (state.sgt.hasOnChainSgt) VigilPalette.Safe else VigilPalette.Volt,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (state.sgt.hasOnChainSgt) "Seeker Genesis" else "Solana wallet",
                                color = if (state.sgt.hasOnChainSgt) VigilPalette.Safe else VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "· ${if (state.solanaCluster == "mainnet") "Mainnet" else "Devnet"}",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                        }

                        Surface(
                            onClick = onOpenQr,
                            shape = CircleShape,
                            color = VigilPalette.Canvas.copy(alpha = 0.65f),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_qr),
                                    contentDescription = "Show wallet QR",
                                    tint = VigilPalette.InkPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // Sculptural Split-Contrast Portfolio Balance (Jupiter / Solflare craft)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 36.sp,
                                    ),
                                ) {
                                    append(wholeStr)
                                }
                                withStyle(
                                    SpanStyle(
                                        color = VigilPalette.InkMuted,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 26.sp,
                                    ),
                                ) {
                                    append(decStr)
                                }
                            },
                            fontFamily = VigilFonts.Display,
                            maxLines = 1,
                        )
                        Text(
                            text = state.solBalanceCluster?.let {
                                "${String.format(Locale.US, "%.4f", it)} SOL"
                            } ?: "Loading SOL balance...",
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    // Tappable .skr / Truncated Address Pill
                    Surface(
                        onClick = { onCopyAddress(wallet) },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.Canvas.copy(alpha = 0.68f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                text = state.walletSkrDomain?.let {
                                    "$it · ${PriceFormatter.shortAddress(wallet, 4, 4)}"
                                } ?: PriceFormatter.shortAddress(wallet, 6, 6),
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = "Copy address",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2 Clean Tonal Action Pills Directly Beneath Card (Receive | Verify pass)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = onOpenQr,
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_qr),
                        contentDescription = null,
                        tint = VigilPalette.InkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Receive",
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Surface(
                onClick = { if (!state.isWalletBusy) onVerifyPass() },
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.VoltContainer,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_risk_verified),
                        contentDescription = null,
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (state.sgt.hasOnChainSgt) "Verified pass" else "Verify pass",
                        color = VigilPalette.Volt,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun splitUsdBalance(amount: Double): Pair<String, String> {
    val safe = if (amount.isFinite() && amount > 0.0) amount else 0.0
    val formatted = String.format(Locale.US, "%,.2f", safe)
    val dot = formatted.lastIndexOf('.')
    return if (dot >= 0) {
        "$${formatted.substring(0, dot)}" to formatted.substring(dot)
    } else {
        "$$formatted" to ".00"
    }
}

@Composable
private fun WalletProtectionResultCard(
    xray: WalletXrayResult,
    isOwnWallet: Boolean,
    onInspectHoldingMint: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onInspectSample: () -> Unit,
) {
    val cleanHoldings = remember(xray.holdings) { xray.holdings.filterNot { it.isSpamOrDust } }
    val quarantined = remember(xray.holdings) { xray.holdings.filter { it.isSpamOrDust } }
    var showQuarantine by remember(xray.address) { mutableStateOf(false) }

    // STRICT $0 HONESTY: Never render "100 Holdings clear" on an empty wallet!
    if (xray.holdings.isEmpty() && xray.totalValueUsd < 0.01) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "No tokens in this wallet yet",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    text = if (isOwnWallet) {
                        "Receive SOL or tokens to inspect liquidity, mint authority, and exit safety across your portfolio."
                    } else {
                        "This address holds no active SPL tokens on ${xray.network}."
                    },
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                if (isOwnWallet) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Get Devnet test SOL in Settings",
                        color = VigilPalette.Volt,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSettings() }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
        return
    }

    // Populated Wallet: Open WHOOP 210° Protection Ring + Borderless OKX Holdings Rows
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!isOwnWallet) {
                Text(
                    text = PriceFormatter.shortAddress(xray.address, 6, 6),
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Mono,
                    fontSize = 12.sp,
                )
            }

            VigilPortfolioHealthGauge(
                healthScore = xray.portfolioHealthScore,
                highRiskCount = xray.highRiskCount,
                totalValueUsd = xray.totalValueUsd,
                tokenCount = xray.tokenCount,
            )

            if (cleanHoldings.isNotEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Column {
                    cleanHoldings.forEachIndexed { idx, h ->
                        HoldingRow(holding = h, onClick = { onInspectHoldingMint(h.mint) })
                        if (idx < cleanHoldings.lastIndex) {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        }
                    }
                }
            }

            if (quarantined.isNotEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showQuarantine = !showQuarantine }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Spam & dust (${quarantined.size})",
                        color = VigilPalette.InkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_v_chevron_down),
                        contentDescription = if (showQuarantine) "Collapse spam" else "Expand spam",
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(if (showQuarantine) 180f else 0f),
                    )
                }
                AnimatedVisibility(visible = showQuarantine) {
                    Column {
                        quarantined.forEachIndexed { idx, q ->
                            HoldingRow(holding = q, onClick = { onInspectHoldingMint(q.mint) })
                            if (idx < quarantined.lastIndex) {
                                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(
    holding: WalletHoldingXray,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatarWithSafety(
            symbol = holding.symbol,
            imageUrl = holding.imageUrl,
            riskLevel = holding.riskLevel,
            size = 40.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = holding.symbol,
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            val sub = if (holding.securityFlags.isNotEmpty()) {
                holding.securityFlags.take(2).joinToString(" · ")
            } else {
                "${PriceFormatter.formatTokenQty(holding.balance)} ${holding.symbol}"
            }
            Text(
                text = sub,
                color = if (holding.securityFlags.isNotEmpty()) VigilPalette.Caution else VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = PriceFormatter.formatCompactUsd(holding.valueUsd),
                color = VigilPalette.InkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = PriceFormatter.formatUsdPrice(holding.priceUsd),
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun ActivityReceiptRow(
    receipt: ActivityReceipt,
    onClick: () -> Unit,
) {
    val statusColor = when (receipt.status) {
        "Confirmed", "Signed" -> VigilPalette.Safe
        "Failed on-chain" -> VigilPalette.Danger
        else -> VigilPalette.Caution
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = receipt.title,
                color = VigilPalette.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${receipt.amountSummary} · ${PriceFormatter.formatLocalClock(receipt.timestampMs)}",
                color = VigilPalette.InkSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = receipt.status,
                color = statusColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (!receipt.explorerUrl.isNullOrBlank()) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_external),
                    contentDescription = "Open Solscan",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
