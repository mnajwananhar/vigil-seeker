package com.vigilseeker.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SecurityCheckItem
import com.vigilseeker.app.data.SecurityCheckStatus
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.ui.components.VigilSafetySealImage
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilTheme
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaInputParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Android OS-Exclusive Floating Cross-App Safety Overlay ("Check with VIGIL").
 * Triggered directly from Chrome, Telegram, X, or WhatsApp via ACTION_PROCESS_TEXT
 * or Share Sheet without leaving the host app.
 * - Stage 1 (Shazam): Translucent Warm Carbon resolving pill.
 * - Stage 2 (<= 58% viewport): Compact dark bottom sheet with bespoke CNC metallic Safety Seal,
 *   non-truncated Round-Trip Exit simulation, 4 borderless diff-tinted checks, and sticky Quick buy | Open | Alert bar.
 */
class QuickAuditActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DEMO_TEXT = "vigil_extra_demo_text"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val rawText = when (intent?.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> intent?.getStringExtra(EXTRA_DEMO_TEXT)
        }.orEmpty()

        val apiClient = VigilApiClient()
        val store = GuardAlertStore(this)

        setContent {
            VigilTheme {
                QuickAuditOverlayScreen(
                    rawText = rawText,
                    proxyUrl = store.loadProxyUrl(),
                    apiClient = apiClient,
                    onDismiss = { finish() },
                    onOpenFullDossier = { mint ->
                        val open = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(NotificationHelper.EXTRA_OPEN_MINT, mint)
                        }
                        startActivity(open)
                        finish()
                    },
                    onQuickSwap = { mint ->
                        val swap = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT, mint)
                        }
                        startActivity(swap)
                        finish()
                    },
                    onOpenAlerts = {
                        val alertsIntent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(NotificationHelper.EXTRA_OPEN_TAB, "ALERTS")
                        }
                        startActivity(alertsIntent)
                        finish()
                    },
                )
            }
        }
    }
}

@Composable
private fun QuickAuditOverlayScreen(
    rawText: String,
    proxyUrl: String,
    apiClient: VigilApiClient,
    onDismiss: () -> Unit,
    onOpenFullDossier: (String) -> Unit,
    onQuickSwap: (String) -> Unit,
    onOpenAlerts: () -> Unit,
) {
    BackHandler { onDismiss() }

    val parsed = remember(rawText) { SolanaInputParser.parse(rawText) }
    val targetMint = remember(parsed) {
        when (parsed) {
            is ParsedSolanaTarget.Address -> parsed.base58
            is ParsedSolanaTarget.SolanaPayUri -> parsed.splToken ?: parsed.recipient
            else -> null
        }
    }

    var isLoading by remember { mutableStateOf(targetMint != null) }
    var audit by remember { mutableStateOf<TokenAuditResult?>(null) }
    var errorMsg by remember {
        mutableStateOf(
            if (targetMint == null) "No Solana token address found in the highlighted text." else null,
        )
    }

    val ctx = LocalContext.current
    LaunchedEffect(targetMint) {
        val mint = targetMint ?: return@LaunchedEffect
        isLoading = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching { apiClient.auditToken(proxyUrl, mint, ChartTimeframe.H24) }
        }
        res.onSuccess { loaded ->
            HapticEngine.pulseForRisk(ctx, loaded.riskLevel)
            audit = loaded
            isLoading = false
        }.onFailure { err ->
            errorMsg = if (err.message.orEmpty().contains("404")) {
                "Not an active Solana token pool yet."
            } else {
                "Could not reach VIGIL right now."
            }
            isLoading = false
        }
    }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.58f).dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (isLoading && targetMint != null) {
            // Stage 1 (Shazam): Translucent Warm Carbon resolving pill floating over Chrome/Telegram
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .navigationBarsPadding()
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(999.dp),
                color = VigilPalette.SurfaceLow.copy(alpha = 0.95f),
                shadowElevation = 14.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.Volt,
                    )
                    Text(
                        text = "Checking ${PriceFormatter.shortAddress(targetMint, 6, 4)}...",
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else {
            // Stage 2: Compact Warm Carbon Safety Sheet (<= 58% viewport, zero outer border cage)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = VigilPalette.Canvas,
                shadowElevation = 24.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(VigilPalette.BorderSubtle),
                    )
                    Spacer(Modifier.height(12.dp))

                    val data = audit
                    if (data != null) {
                        OverlayAuditContent(
                            audit = data,
                            onDismiss = onDismiss,
                            onQuickSwap = { onQuickSwap(data.tokenAddress) },
                            onOpenAlerts = onOpenAlerts,
                            onOpenFull = { onOpenFullDossier(data.tokenAddress) },
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "VIGIL quick check",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Surface(
                                onClick = onDismiss,
                                shape = CircleShape,
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier.size(34.dp),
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
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = errorMsg ?: "Unable to check this selection.",
                            color = VigilPalette.InkSecondary,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.SurfaceMid,
                                contentColor = VigilPalette.InkPrimary,
                            ),
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayAuditContent(
    audit: TokenAuditResult,
    onDismiss: () -> Unit,
    onQuickSwap: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenFull: () -> Unit,
) {
    val isHoneypot = audit.roundTripSim?.honeypotSuspected == true ||
        audit.roundTripSim?.verdict == "HONEYPOT" ||
        audit.security?.isHoneypot?.equals("yes", ignoreCase = true) == true

    val (verdictLabel, verdictColor) = when {
        isHoneypot -> "Honeypot" to VigilPalette.Danger
        audit.riskLevel == RiskLevel.LOW -> "Clear" to VigilPalette.Safe
        audit.riskLevel == RiskLevel.MODERATE -> "Caution" to VigilPalette.Caution
        else -> "Risky" to VigilPalette.Danger
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Header Row: Real Squircle Token Logo + Symbol + Price/Liq + Bespoke Metallic Safety Seal + Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(
                symbol = audit.symbol,
                imageUrl = audit.imageUrl,
                size = 40.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = audit.symbol,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = verdictLabel,
                        color = verdictColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "${PriceFormatter.formatUsdPrice(audit.priceUsd)} · ${PriceFormatter.formatSignedPct(audit.priceChange24h)} · Liq ${PriceFormatter.formatCompactUsd(audit.totalLiquidityUsd)}",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            VigilSafetySealImage(
                riskLevel = if (isHoneypot) RiskLevel.CRITICAL else audit.riskLevel,
                size = 42.dp,
            )
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = VigilPalette.SurfaceMid,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close overlay",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Scrollable compact body: Non-Truncated Exit Simulation + 4 Borderless Diff-Tinted Checks
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            audit.roundTripSim?.let { sim ->
                val simColor = when (sim.verdict) {
                    "CLEAN" -> VigilPalette.Safe
                    "ELEVATED_COST" -> VigilPalette.Caution
                    "HIGH_EXIT_LOSS", "HONEYPOT" -> VigilPalette.Danger
                    else -> VigilPalette.InkMuted
                }
                val simBg = when (sim.verdict) {
                    "CLEAN" -> VigilPalette.SafeDiffTint
                    "ELEVATED_COST" -> VigilPalette.CautionDiffTint
                    "HIGH_EXIT_LOSS", "HONEYPOT" -> VigilPalette.DangerDiffTint
                    else -> VigilPalette.SurfaceLow
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = simBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Exit simulation (0.1 SOL)",
                                color = VigilPalette.InkMuted,
                                fontSize = 11.sp,
                            )
                            val cleanSummary = sim.summary
                                .replace(Regex("\\s*\\([^)]*round-trip cost\\)\\.?"), "")
                                .trim()
                                .ifBlank { if (sim.canSell) "Exit route verified" else "Sell route blocked" }
                            Text(
                                text = cleanSummary,
                                color = VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                lineHeight = 17.sp,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = sim.roundTripLossPct?.let {
                                "${String.format(Locale.US, "%.2f", it)}% loss"
                            } ?: if (sim.canSell) "OK" else "Blocked",
                            color = simColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            val checksToDisplay = if (audit.roundTripSim != null) {
                audit.securityChecks.filterNot {
                    it.id.equals("route", ignoreCase = true) ||
                        it.title.contains("route", ignoreCase = true)
                }.take(3)
            } else {
                audit.securityChecks.take(4)
            }
            checksToDisplay.forEach { chk ->
                OverlayDiffCheckRow(chk)
            }
        }

        Spacer(Modifier.height(14.dp))

        // Sticky Action Bar: Quick buy | Open | Alert (or Inverted Safety Block & close on Honeypot)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isHoneypot) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Danger,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Block & close", fontWeight = FontWeight.Bold)
                }
                Surface(
                    onClick = onOpenFull,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Open details", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = onQuickSwap,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Quick buy 0.1 SOL", fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 13.sp)
                }
                Surface(
                    onClick = onOpenFull,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(0.75f)
                        .height(48.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_external),
                            contentDescription = null,
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Open", color = VigilPalette.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                Surface(
                    onClick = onOpenAlerts,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bell_ping),
                            contentDescription = "Alerts",
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Data by CoinGecko & Jupiter · Not financial advice",
            color = VigilPalette.InkMuted,
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun OverlayDiffCheckRow(check: SecurityCheckItem) {
    val (bg, tint, iconRes) = when (check.status) {
        SecurityCheckStatus.PASS -> Triple(VigilPalette.SafeDiffTint, VigilPalette.Safe, R.drawable.ic_check_circle)
        SecurityCheckStatus.WARN -> Triple(VigilPalette.CautionDiffTint, VigilPalette.Caution, R.drawable.ic_risk_warning)
        SecurityCheckStatus.FAIL -> Triple(VigilPalette.DangerDiffTint, VigilPalette.Danger, R.drawable.ic_risk_warning)
        SecurityCheckStatus.UNKNOWN -> Triple(VigilPalette.SurfaceLow, VigilPalette.InkMuted, R.drawable.ic_risk_warning)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = check.title,
                    color = VigilPalette.InkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = check.detail,
                    color = VigilPalette.InkSecondary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    lineHeight = 15.sp,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
