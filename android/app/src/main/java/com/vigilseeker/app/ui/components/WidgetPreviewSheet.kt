package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter

/**
 * Interactive OEM-safe Home Screen Widget setup modal.
 * Zero stock Icons.Rounded.*, zero 1dp border cages, Warm Carbon + Signal Vermilion live widget preview.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetPreviewSheet(
    market: MarketOverview,
    activeAlertsCount: Int,
    flaggedPoolsCount: Int,
    onPinWidget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val oemName = Build.MANUFACTURER.orEmpty()
    val isRestrictedOem = oemName.contains("xiaomi", ignoreCase = true) ||
        oemName.contains("redmi", ignoreCase = true) ||
        oemName.contains("poco", ignoreCase = true) ||
        oemName.contains("oppo", ignoreCase = true) ||
        oemName.contains("vivo", ignoreCase = true)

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Home screen widget",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    onClick = onDismiss,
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

            Text(
                text = "Keep live SOL, SKR, and active safety alerts pinned on your Android home screen.",
                color = VigilPalette.InkSecondary,
                fontSize = 14.sp,
            )

            // Wallpaper-framed live Compose preview mirroring widget_vigil_home.xml
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF211A16), Color(0xFF12100E), Color(0xFF1D1510)),
                        ),
                    )
                    .padding(18.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0E0D0C),
                    shadowElevation = 12.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(15.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(R.drawable.ic_vigil_logo),
                                    contentDescription = "VIGIL",
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = "VIGIL",
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                )
                            }
                            Text(
                                text = "$activeAlertsCount alerts active",
                                color = VigilPalette.Volt,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.token_sol),
                                        contentDescription = "SOL",
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clip(CircleShape),
                                    )
                                    Text("SOL", color = VigilPalette.InkMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                                Text(
                                    text = PriceFormatter.formatUsdPrice(market.solPriceUsd.takeIf { it > 0 } ?: 57.80),
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${PriceFormatter.formatSignedPct(market.solChange24h)} 24h",
                                    color = if (market.solChange24h >= 0) VigilPalette.Safe else VigilPalette.Danger,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.token_skr),
                                        contentDescription = "SKR",
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clip(CircleShape),
                                    )
                                    Text("SKR", color = VigilPalette.InkMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                                Text(
                                    text = PriceFormatter.formatUsdPrice(market.skrPriceUsd ?: 0.0082),
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                val skrCh = market.skrChange24h ?: 0.0
                                Text(
                                    text = "${PriceFormatter.formatSignedPct(skrCh)} 24h",
                                    color = if (skrCh >= 0) VigilPalette.Safe else VigilPalette.Danger,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (flaggedPoolsCount > 0) VigilPalette.DangerDiffTint else VigilPalette.SurfaceLow,
                        ) {
                            Text(
                                text = if (flaggedPoolsCount > 0) {
                                    "$flaggedPoolsCount pools flagged in live Solana scan"
                                } else {
                                    "Tracking Solana pools live via CoinGecko"
                                },
                                color = if (flaggedPoolsCount > 0) VigilPalette.Danger else VigilPalette.InkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Data by CoinGecko", color = VigilPalette.InkMuted, fontSize = 10.sp)
                            Text("Sync", color = VigilPalette.Volt, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    HapticEngine.pulseConfirm(ctx)
                    onPinWidget()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_overlay),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Pin to home screen", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }

            // Honest OEM guidance (HyperOS / MIUI / Samsung / Pixel)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isRestrictedOem) {
                            "Using $oemName / HyperOS?"
                        } else {
                            "If your launcher doesn't show a prompt"
                        },
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "1. Long-press an empty space on your home screen\n2. Tap Widgets and find VIGIL\n3. Drag the VIGIL card onto your screen\n(On Xiaomi/HyperOS, enable Home screen shortcuts in App Info.)",
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Surface(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", ctx.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { ctx.startActivity(intent) }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Open app settings",
                                color = VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
