package com.vigilseeker.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.DomainTrustStatus
import com.vigilseeker.app.data.LinkInspectionReport
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SecurityCheckStatus
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSectionOverline
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius

/**
 * Full-Screen Solana Link, Blink & Phishing Drainer Firewall:
 * Dry-runs Solana Actions / Blinks on Mainnet RPC without connecting private keys
 * and catches lookalike typosquatting domains before a wallet popup ever opens.
 */
@Composable
fun LinkInspectionScreen(
    state: VigilUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    val ctx = LocalContext.current
    val report = state.linkInspectionReport

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                VigilSubScreenHeader(
                    title = "Link & Blink Firewall",
                    subtitle = "Pre-connect domain & transaction dry-run",
                    onBack = onBack,
                )
            }

            when {
                state.isInspectingLink -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        VexMascot(mood = VexMood.SCAN, size = 96.dp)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Inspecting link & dry-running payload...",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.activeLinkInspectionUrl,
                            color = VigilPalette.InkMuted,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                state.linkInspectionError != null -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        VexMascot(mood = VexMood.OFFLINE, size = 88.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = state.linkInspectionError,
                            color = VigilPalette.InkSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Retry inspection", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                report != null -> {
                    LinkInspectionReportBody(
                        report = report,
                        onBlockAndClose = onBack,
                        onOpenExternal = { url ->
                            val clean = url.trim()
                            if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean))) }
                            }
                        },
                    )
                }

                else -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            VexMascot(mood = VexMood.SCAN, size = 84.dp)
                            Text(
                                text = "Preparing link check...",
                                color = VigilPalette.InkSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkInspectionReportBody(
    report: LinkInspectionReport,
    onBlockAndClose: () -> Unit,
    onOpenExternal: (String) -> Unit,
) {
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
    val accentColor = when {
        isDangerous -> VigilPalette.Danger
        report.domainStatus == DomainTrustStatus.VERIFIED_OFFICIAL -> VigilPalette.Safe
        else -> VigilPalette.Caution
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Verdict Hero Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VigilPalette.SurfaceLow,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VexMascot(mood = mood, size = 82.dp)
                    Text(
                        text = when (report.domainStatus) {
                            DomainTrustStatus.VERIFIED_OFFICIAL -> "OFFICIAL ${(report.matchedOfficialBrand ?: "SOLANA").uppercase()} DOMAIN"
                            DomainTrustStatus.LOOKALIKE_PHISHING -> "PHISHING CLONE DETECTED"
                            DomainTrustStatus.INSECURE -> "INSECURE HOST BLOCKED"
                            DomainTrustStatus.UNVERIFIED_EXTERNAL -> "UNVERIFIED EXTERNAL DOMAIN"
                        },
                        color = accentColor,
                        fontFamily = VigilFonts.Mono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp,
                    )
                    Text(
                        text = report.verdictTitle,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        letterSpacing = (-0.45).sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = report.verdictSummary,
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = report.targetUrl,
                            color = VigilPalette.InkMuted,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            // Solana Blink Action Metadata Card (if Blink detected)
            report.actionMeta?.let { meta ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VigilSectionOverline(
                            text = "Solana Blink Action Payload",
                            color = VigilPalette.Volt,
                        )
                        Text(
                            text = meta.title,
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            letterSpacing = (-0.2).sp,
                        )
                        if (meta.description.isNotBlank()) {
                            Text(
                                text = meta.description,
                                color = VigilPalette.InkSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }
            }

            // Security Check Breakdown
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VigilSectionOverline(text = "Firewall Checks")
                    report.checks.forEachIndexed { idx, chk ->
                        val statusColor = when (chk.status) {
                            SecurityCheckStatus.PASS -> VigilPalette.Safe
                            SecurityCheckStatus.WARN -> VigilPalette.Caution
                            SecurityCheckStatus.FAIL -> VigilPalette.Danger
                            SecurityCheckStatus.UNKNOWN -> VigilPalette.InkMuted
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (chk.status == SecurityCheckStatus.PASS) R.drawable.ic_risk_verified else R.drawable.ic_risk_warning,
                                ),
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(17.dp).padding(top = 2.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = chk.title,
                                    color = VigilPalette.InkPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                )
                                Text(
                                    text = chk.detail,
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                        if (idx < report.checks.lastIndex) {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        }
                    }
                }
            }
        }

        // Bottom Safety-Calibrated Actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isDangerous) {
                Button(
                    onClick = onBlockAndClose,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.DangerSurface,
                        contentColor = VigilPalette.Danger,
                    ),
                ) {
                    Text("Block & close link", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else {
                Button(
                    onClick = { onOpenExternal(report.targetUrl) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text(
                        text = if (report.domainStatus == DomainTrustStatus.VERIFIED_OFFICIAL) {
                            "Open verified ${report.matchedOfficialBrand ?: "site"}"
                        } else {
                            "Open in browser (caution)"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }
                OutlinedButton(
                    onClick = onBlockAndClose,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(VigilRadius.sm),
                    border = BorderStroke(1.dp, VigilPalette.Hairline),
                ) {
                    Text("Close", color = VigilPalette.InkSecondary, fontSize = 13.5.sp)
                }
            }
        }
    }
}
