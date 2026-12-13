package com.vigilseeker.app.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaMath

/**
 * Clean Warm Matte Carbon bottom sheet for adding or editing an external Watched Solana Wallet:
 * - Supports raw Solana Base58 addresses and .skr Seeker domains.
 * - 6+6 anti-poisoning highlighted address preview.
 * - Swaps only (trader/whale copy-alert) vs All moves (swaps + transfers).
 * - Minimum USD threshold chips and opt-in per-wallet phone push alerts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddWatchedWalletSheet(
    state: VigilUiState,
    onClearError: () -> Unit,
    onSave: (
        editId: String?,
        rawAddressOrSkr: String,
        label: String,
        mode: WalletWatchMode,
        minUsd: Double,
        notifyEnabled: Boolean,
    ) -> Unit,
    onRequestDelete: (WatchedWallet) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val editTarget = state.watchWalletEditTarget
    val isEditing = editTarget != null

    var addressInput by remember(editTarget?.id, state.watchWalletPrefillAddress) {
        mutableStateOf(
            editTarget?.skrDomain
                ?: editTarget?.address
                ?: state.watchWalletPrefillAddress.orEmpty(),
        )
    }
    var labelInput by remember(editTarget?.id, state.watchWalletPrefillLabel) {
        mutableStateOf(
            editTarget?.label
                ?: state.watchWalletPrefillLabel.orEmpty(),
        )
    }
    var selectedMode by remember(editTarget?.id) {
        mutableStateOf(editTarget?.mode ?: WalletWatchMode.SWAPS_ONLY)
    }
    var selectedMinUsd by remember(editTarget?.id) {
        mutableDoubleStateOf(editTarget?.minUsd ?: 0.0)
    }
    var notifyEnabled by remember(editTarget?.id) {
        mutableStateOf(editTarget?.notifyEnabled ?: false)
    }

    val cleanTrimmed = addressInput.trim()
    val validRawAddress = remember(cleanTrimmed) {
        cleanTrimmed.takeIf { SolanaMath.isValidBase58Address(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VigilPalette.Canvas,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(VigilPalette.BorderSubtle),
            )

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (isEditing) "Edit watched wallet" else "Watch a wallet",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                )
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onDismiss()
                    },
                    shape = CircleShape,
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            // Address / .skr Input
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Wallet address or .skr domain",
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (addressInput.isEmpty()) {
                                Text(
                                    text = "Paste Solana address or name.skr",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = addressInput,
                                onValueChange = {
                                    if (!isEditing) {
                                        addressInput = it
                                        onClearError()
                                    }
                                },
                                enabled = !isEditing,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = if (isEditing) VigilPalette.InkSecondary else VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 13.sp,
                                ),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!isEditing) {
                            Surface(
                                onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                    if (clip.isNotEmpty()) {
                                        HapticEngine.pulseTick(ctx)
                                        onClearError()
                                        addressInput = clip
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = VigilPalette.SurfaceMid,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_paste),
                                        contentDescription = "Paste",
                                        tint = VigilPalette.Volt,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Paste",
                                        color = VigilPalette.Volt,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }

                // 6+6 Anti-Poisoning Address Verification Line
                val previewAddr = editTarget?.address ?: validRawAddress
                if (previewAddr != null && previewAddr.length >= 16) {
                    val head = previewAddr.take(6)
                    val middle = previewAddr.substring(6, (previewAddr.length - 6).coerceAtMost(14))
                    val tail = previewAddr.takeLast(6)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 2.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check_circle),
                            contentDescription = null,
                            tint = VigilPalette.Safe,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = VigilPalette.InkPrimary, fontWeight = FontWeight.Bold)) {
                                    append(head)
                                }
                                withStyle(SpanStyle(color = VigilPalette.InkMuted)) {
                                    append(middle)
                                    append("...")
                                }
                                withStyle(SpanStyle(color = VigilPalette.InkPrimary, fontWeight = FontWeight.Bold)) {
                                    append(tail)
                                }
                            },
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.sp,
                        )
                    }
                }

                state.watchWalletInputError?.let { err ->
                    Text(
                        text = err,
                        color = VigilPalette.Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }

            // Custom Nickname Input
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Label",
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (labelInput.isEmpty()) {
                            Text(
                                text = "Optional nickname (e.g. Orca Whale, Sniper #1)",
                                color = VigilPalette.InkMuted,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = labelInput,
                            onValueChange = { if (it.length <= 28) labelInput = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Body,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { keyboard?.hide() },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Watch Mode Segmented Control: Swaps only | All moves
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Alert events",
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WalletWatchMode.entries.forEach { mode ->
                            val selected = selectedMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) VigilPalette.Volt else VigilPalette.SurfaceLow)
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        selectedMode = mode
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) VigilPalette.OnVolt else VigilPalette.InkSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = if (selectedMode == WalletWatchMode.SWAPS_ONLY) {
                        "Tracks DEX buys and sells with automatic CoinGecko liquidity and honeypot check."
                    } else {
                        "Tracks all DEX swaps plus incoming and outgoing wallet transfers."
                    },
                    color = VigilPalette.InkMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }

            // Minimum Trade Size Filter Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Minimum value",
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        0.0 to "Any",
                        50.0 to "$50+",
                        250.0 to "$250+",
                        1000.0 to "$1K+",
                    ).forEach { (minVal, chipLabel) ->
                        val selected = selectedMinUsd == minVal
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                selectedMinUsd = minVal
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) VigilPalette.SurfaceHigh else VigilPalette.SurfaceLow,
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = chipLabel,
                                    color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                }
            }

            // Push Notification Preference (opt-in per wallet so watch list never spams phone)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            HapticEngine.pulseTick(ctx)
                            notifyEnabled = !notifyEnabled
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Phone push alerts",
                            color = VigilPalette.InkPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (notifyEnabled) {
                                "Send push notification when new activity matches filters"
                            } else {
                                "Track quietly inside the Wallet Watch feed only"
                            },
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = notifyEnabled,
                        onCheckedChange = {
                            HapticEngine.pulseTick(ctx)
                            notifyEnabled = it
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = VigilPalette.OnVolt,
                            checkedTrackColor = VigilPalette.Volt,
                            uncheckedThumbColor = VigilPalette.InkMuted,
                            uncheckedTrackColor = VigilPalette.SurfaceMid,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            // Primary Save Button
            Button(
                onClick = {
                    keyboard?.hide()
                    onSave(
                        editTarget?.id,
                        addressInput,
                        labelInput,
                        selectedMode,
                        selectedMinUsd,
                        notifyEnabled,
                    )
                },
                enabled = !state.isSavingWatchedWallet,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                if (state.isSavingWatchedWallet) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.OnVolt,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Verifying wallet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(
                        text = if (isEditing) "Save changes" else "Watch wallet",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Destructive Remove Action in Edit Mode (goes through VigilConfirmDialog + Undo!)
            if (editTarget != null) {
                Surface(
                    onClick = {
                        keyboard?.hide()
                        onRequestDelete(editTarget)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.DangerSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_trash),
                            contentDescription = null,
                            tint = VigilPalette.Danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Stop watching wallet",
                            color = VigilPalette.Danger,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
