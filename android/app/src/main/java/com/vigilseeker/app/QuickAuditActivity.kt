package com.vigilseeker.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.DomainTrustStatus
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.LinkInspectionReport
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SecurityCheckItem
import com.vigilseeker.app.data.SecurityCheckStatus
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Android OS-Exclusive Cross-App Safety Overlay ("VIGIL Quick Audit").
 * Triggered from ANY app (Telegram, X, WhatsApp, Discord, Chrome) via native Android
 * Share Sheet ("Check with VIGIL") or text selection ("Check with VIGIL").
 * - Stage 1 (Shazam): Translucent Warm Carbon resolving pill.
 * - Stage 2 (<= 62% viewport): Compact dark bottom sheet with bespoke CNC metallic Safety Seal,
 *   Jupiter Round-Trip Exit simulation, borderless diff-tinted checks, and sticky Quick buy | Open | Alert bar.
 */
class QuickAuditActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DEMO_TEXT = "vigil_extra_demo_text"
    }

    private val activeRawTextState = mutableStateOf("")
    private val requestNonceState = mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        consumeIntent(intent)

        val apiClient = VigilApiClient()
        val store = GuardAlertStore(this)

        setContent {
            VigilTheme {
                QuickAuditOverlayScreen(
                    rawText = activeRawTextState.value,
                    requestNonce = requestNonceState.value,
                    proxyUrl = store.loadProxyUrl(),
                    connectedWalletAddress = store.loadConnectedWalletAddress(),
                    apiClient = apiClient,
                    onManualSubmit = { manual ->
                        activeRawTextState.value = manual.trim()
                        requestNonceState.value = SystemClock.elapsedRealtime()
                    },
                    onDismiss = { finish() },
                    onOpenFullDossier = { mint ->
                        openMainDeepLink(openMint = mint)
                    },
                    onQuickSwap = { mint ->
                        openMainDeepLink(openSwapMint = mint)
                    },
                    onOpenWalletXray = { addressOrSkr ->
                        openMainDeepLink(openWallet = addressOrSkr)
                    },
                    onOpenLinkFirewall = { url ->
                        openMainDeepLink(openLinkUrl = url)
                    },
                    onOpenScanner = {
                        openMainDeepLink(openTab = "SCAN")
                    },
                    onOpenAlerts = { mint ->
                        openMainDeepLink(openTab = "ALERTS", openMint = mint)
                    },
                    onOpenSolanaPayUri = { rawUri ->
                        val payIntent = Intent(this, MainActivity::class.java).apply {
                            action = Intent.ACTION_VIEW
                            data = Uri.parse(rawUri)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(payIntent)
                        finish()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(incoming: Intent?) {
        val explicit = when (incoming?.action) {
            Intent.ACTION_PROCESS_TEXT -> incoming.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> incoming.getStringExtra(Intent.EXTRA_TEXT)
            else -> incoming?.getStringExtra(EXTRA_DEMO_TEXT)
        }.orEmpty().trim()

        activeRawTextState.value = explicit
        requestNonceState.value = SystemClock.elapsedRealtime()
    }

    private fun openMainDeepLink(
        openTab: String? = null,
        openMint: String? = null,
        openSwapMint: String? = null,
        openWallet: String? = null,
        openLinkUrl: String? = null,
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            openTab?.let { putExtra(NotificationHelper.EXTRA_OPEN_TAB, it) }
            openMint?.let { putExtra(NotificationHelper.EXTRA_OPEN_MINT, it) }
            openSwapMint?.let { putExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT, it) }
            openWallet?.let { putExtra(NotificationHelper.EXTRA_OPEN_WALLET, it) }
            openLinkUrl?.let { putExtra(NotificationHelper.EXTRA_OPEN_LINK_URL, it) }
        }
        startActivity(intent)
        finish()
    }
}

@Composable
private fun QuickAuditOverlayScreen(
    rawText: String,
    requestNonce: Long,
    proxyUrl: String,
    connectedWalletAddress: String?,
    apiClient: VigilApiClient,
    onManualSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenFullDossier: (String) -> Unit,
    onQuickSwap: (String) -> Unit,
    onOpenWalletXray: (String) -> Unit,
    onOpenLinkFirewall: (String) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAlerts: (String?) -> Unit,
    onOpenSolanaPayUri: (String) -> Unit,
) {
    BackHandler { onDismiss() }

    val parsed = remember(rawText) { SolanaInputParser.parse(rawText) }
    val targetPayUri = remember(parsed) {
        (parsed as? ParsedSolanaTarget.SolanaPayUri)?.rawUri
    }
    LaunchedEffect(targetPayUri) {
        val pay = targetPayUri ?: return@LaunchedEffect
        onOpenSolanaPayUri(pay)
    }

    val targetMint = remember(parsed) {
        when (parsed) {
            is ParsedSolanaTarget.Address -> parsed.base58
            else -> null
        }
    }
    val targetSkrDomain = remember(parsed) {
        (parsed as? ParsedSolanaTarget.SkrDomain)?.domain
    }
    val targetLinkUrl = remember(parsed) {
        (parsed as? ParsedSolanaTarget.WebOrBlinkUrl)?.url
    }

    var isLoading by remember(targetMint, requestNonce) { mutableStateOf(targetMint != null) }
    var audit by remember(targetMint, requestNonce) { mutableStateOf<TokenAuditResult?>(null) }
    var isInspectingLink by remember(targetLinkUrl, requestNonce) { mutableStateOf(targetLinkUrl != null) }
    var linkReport by remember(targetLinkUrl, requestNonce) { mutableStateOf<LinkInspectionReport?>(null) }
    var errorMsg by remember(targetMint, targetLinkUrl, requestNonce) { mutableStateOf<String?>(null) }
    var detectedAsWallet by remember(targetMint, requestNonce) { mutableStateOf(false) }
    var manualInput by remember(requestNonce) { mutableStateOf("") }

    val ctx = LocalContext.current
    LaunchedEffect(targetMint, requestNonce) {
        val mint = targetMint ?: return@LaunchedEffect
        isLoading = true
        errorMsg = null
        detectedAsWallet = false
        val res = withContext(Dispatchers.IO) {
            runCatching { apiClient.auditToken(proxyUrl, mint, ChartTimeframe.H24) }
                .onFailure { if (it is CancellationException) throw it }
        }
        res.onSuccess { loaded ->
            HapticEngine.pulseForRisk(ctx, loaded.riskLevel)
            audit = loaded
            isLoading = false
        }.onFailure { err ->
            val notPool = err.message.orEmpty().contains("404")
            detectedAsWallet = notPool
            errorMsg = if (notPool) {
                "Not an active Solana token pool. This address may be a wallet."
            } else {
                "Could not reach VIGIL right now."
            }
            isLoading = false
        }
    }

    LaunchedEffect(targetLinkUrl, requestNonce) {
        val url = targetLinkUrl ?: return@LaunchedEffect
        isInspectingLink = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching { apiClient.inspectSolanaLink(proxyUrl, url, connectedWalletAddress) }
                .onFailure { if (it is CancellationException) throw it }
        }
        res.onSuccess { loaded ->
            HapticEngine.pulseForRisk(ctx, loaded.riskLevel)
            linkReport = loaded
            isInspectingLink = false
        }.onFailure {
            errorMsg = "Could not inspect this link right now. Check your connection."
            isInspectingLink = false
        }
    }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp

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
        if ((isLoading && targetMint != null) || (isInspectingLink && targetLinkUrl != null)) {
            // Stage 1 (Shazam): Translucent Warm Carbon resolving pill floating over Telegram / X / Chrome
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .navigationBarsPadding()
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(999.dp),
                color = VigilPalette.SurfaceLow.copy(alpha = 0.96f),
                shadowElevation = 14.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VexMascot(
                        mood = VexMood.SCAN,
                        size = 34.dp,
                        interactive = false,
                        showShadow = false,
                    )
                    Text(
                        text = if (targetMint != null) {
                            "Scanning ${PriceFormatter.shortAddress(targetMint, 6, 4)}..."
                        } else {
                            "Inspecting link & dry-running..."
                        },
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else {
            // Stage 2: Compact Warm Carbon Safety Sheet (<= 62% viewport, zero outer border cage)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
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
                    val inspectedLink = linkReport
                    when {
                        data != null -> {
                            OverlayAuditContent(
                                audit = data,
                                onDismiss = onDismiss,
                                onQuickSwap = { onQuickSwap(data.tokenAddress) },
                                onOpenAlerts = { onOpenAlerts(data.tokenAddress) },
                                onOpenFull = { onOpenFullDossier(data.tokenAddress) },
                                onOpenOfficialMint = onOpenFullDossier,
                            )
                        }
                        inspectedLink != null -> {
                            OverlayLinkFirewallContent(
                                report = inspectedLink,
                                onDismiss = onDismiss,
                                onOpenInVigil = { onOpenLinkFirewall(inspectedLink.targetUrl) },
                            )
                        }
                        targetSkrDomain != null -> {
                            OverlayHeaderRow(
                                title = targetSkrDomain,
                                onDismiss = onDismiss,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Seeker domain detected. Inspect wallet holdings, 24h change, and safety in VIGIL.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onOpenWalletXray(targetSkrDomain) },
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    Text("Inspect wallet", fontWeight = FontWeight.Bold)
                                }
                                Surface(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(14.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(0.8f)
                                        .height(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Close", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        detectedAsWallet && targetMint != null -> {
                            OverlayHeaderRow(
                                title = PriceFormatter.shortAddress(targetMint, 6, 6),
                                onDismiss = onDismiss,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = errorMsg ?: "Not an active token pool. Check it as a Solana wallet instead?",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onOpenWalletXray(targetMint) },
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    Text("Check as wallet", fontWeight = FontWeight.Bold)
                                }
                                Surface(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(14.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(0.75f)
                                        .height(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Close", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        else -> {
                            // Zero dead-end fallback: Quick Paste & Audit bar right over Telegram / X / Chrome
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                            OverlayHeaderRow(
                                title = "VIGIL Quick Audit",
                                onDismiss = onDismiss,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = errorMsg ?: "No Solana token or link found in that selection. Paste a CA, Blink / dApp URL, or .skr below.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 14.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (manualInput.isEmpty()) {
                                            Text(
                                                text = "Paste Solana CA, link, or .skr",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        BasicTextField(
                                            value = manualInput,
                                            onValueChange = { manualInput = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Body,
                                                fontSize = 14.sp,
                                            ),
                                            cursorBrush = SolidColor(VigilPalette.Volt),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(
                                                onSearch = {
                                                    if (manualInput.isNotBlank()) onManualSubmit(manualInput)
                                                },
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                            if (clip.isNotBlank()) {
                                                manualInput = clip
                                                onManualSubmit(clip)
                                            }
                                        },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_v_paste),
                                            contentDescription = "Paste",
                                            tint = VigilPalette.Volt,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (manualInput.isNotBlank()) {
                                            onManualSubmit(manualInput)
                                        } else {
                                            onOpenScanner()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    Text(
                                        text = if (manualInput.isNotBlank()) "Audit token" else "Scan QR",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Surface(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(14.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(0.75f)
                                        .height(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Close", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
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
}

@Composable
private fun OverlayHeaderRow(
    title: String,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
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
}

@Composable
private fun OverlayAuditContent(
    audit: TokenAuditResult,
    onDismiss: () -> Unit,
    onQuickSwap: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenFull: () -> Unit,
    onOpenOfficialMint: (String) -> Unit,
) {
    val isHoneypot = audit.roundTripSim?.honeypotSuspected == true ||
        audit.roundTripSim?.verdict == "HONEYPOT" ||
        audit.roundTripSim?.verdict == "HIGH_EXIT_LOSS" ||
        (audit.roundTripSim?.roundTripLossPct ?: 0.0) >= 25.0 ||
        audit.security?.isHoneypot?.equals("yes", ignoreCase = true) == true

    val (verdictLabel, verdictColor) = when {
        audit.roundTripSim?.honeypotSuspected == true ||
            audit.roundTripSim?.verdict == "HONEYPOT" ||
            audit.security?.isHoneypot?.equals("yes", ignoreCase = true) == true -> "Honeypot" to VigilPalette.Danger
        isHoneypot -> "High Exit Tax" to VigilPalette.Danger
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = PriceFormatter.formatUsdPrice(audit.priceUsd),
                        color = VigilPalette.InkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = PriceFormatter.formatSignedPct(audit.priceChange24h),
                        color = if (audit.priceChange24h >= 0) VigilPalette.Safe else VigilPalette.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Liq ${PriceFormatter.formatCompactUsd(audit.totalLiquidityUsd)}",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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

        // Scrollable compact body: Non-Truncated Exit Simulation + Borderless Diff-Tinted Checks
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            audit.impersonatorOf?.let { imp ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VigilPalette.DangerDiffTint,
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
                                text = "Fake ${imp.symbol} clone detected",
                                color = VigilPalette.Danger,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Official ${imp.symbol} has ${PriceFormatter.formatCompactUsd(imp.liquidityUsd)} liquidity vs ${PriceFormatter.formatCompactUsd(audit.totalLiquidityUsd)} here.",
                                color = VigilPalette.InkPrimary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = { onOpenOfficialMint(imp.officialMint) },
                            shape = RoundedCornerShape(9.dp),
                            color = VigilPalette.Volt,
                        ) {
                            Text(
                                text = "Official",
                                color = VigilPalette.OnVolt,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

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
                    border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.DangerSurface,
                        contentColor = VigilPalette.Danger,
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
            text = "Data by CoinGecko and Jupiter",
            color = VigilPalette.InkMuted,
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun OverlayLinkFirewallContent(
    report: LinkInspectionReport,
    onDismiss: () -> Unit,
    onOpenInVigil: () -> Unit,
) {
    val ctx = LocalContext.current
    val isDangerous = report.riskLevel == RiskLevel.HIGH ||
        report.riskLevel == RiskLevel.CRITICAL ||
        report.domainStatus == DomainTrustStatus.LOOKALIKE_PHISHING ||
        report.domainStatus == DomainTrustStatus.INSECURE ||
        report.txInspection?.hasSetAuthority == true ||
        report.txInspection?.hasTokenApprove == true

    val mood = when {
        isDangerous -> VexMood.ALERT
        report.domainStatus == DomainTrustStatus.VERIFIED_OFFICIAL -> VexMood.SAFE
        else -> VexMood.CALM
    }
    val statusColor = when {
        isDangerous -> VigilPalette.Danger
        report.domainStatus == DomainTrustStatus.VERIFIED_OFFICIAL -> VigilPalette.Safe
        else -> VigilPalette.Caution
    }
    val statusLabel = when (report.domainStatus) {
        DomainTrustStatus.VERIFIED_OFFICIAL -> "Official ${report.matchedOfficialBrand ?: "Solana"}"
        DomainTrustStatus.LOOKALIKE_PHISHING -> "Phishing Clone"
        DomainTrustStatus.INSECURE -> "Insecure Host"
        DomainTrustStatus.UNVERIFIED_EXTERNAL -> "Unverified Site"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VexMascot(mood = mood, size = 44.dp, interactive = false, showShadow = false)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = report.hostname.ifBlank { "Solana Link" },
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = report.verdictTitle,
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = report.verdictSummary,
                color = VigilPalette.InkPrimary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
            report.checks.take(3).forEach { chk ->
                OverlayDiffCheckRow(chk)
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isDangerous) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.DangerSurface,
                        contentColor = VigilPalette.Danger,
                    ),
                ) {
                    Text("Block & close", fontWeight = FontWeight.Bold)
                }
                Surface(
                    onClick = onOpenInVigil,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Full report", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(report.targetUrl))) }
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text("Continue to site", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Surface(
                    onClick = onOpenInVigil,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(0.95f)
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Full report", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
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
