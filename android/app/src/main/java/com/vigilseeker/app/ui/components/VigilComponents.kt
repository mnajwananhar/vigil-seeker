package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.vigilseeker.app.R
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts
import java.util.Locale
import kotlin.math.abs

object Formatters {
    fun price(v: Double): String = when {
        v <= 0.0 -> "$0.00"
        v >= 1000.0 -> String.format(Locale.US, "$%,.2f", v)
        v >= 10.0 -> String.format(Locale.US, "$%.2f", v)
        v >= 1.0 -> String.format(Locale.US, "$%.3f", v)
        v >= 0.01 -> String.format(Locale.US, "$%.4f", v)
        v >= 0.0001 -> String.format(Locale.US, "$%.6f", v)
        else -> String.format(Locale.US, "$%.8f", v)
    }

    /** Exact comma-formatted USD balance (e.g. $101,210.92, $99,905.49, $1.84, $0.05). */
    fun usdBalance(v: Double): String = when {
        v <= 0.0 -> "$0.00"
        v >= 0.01 -> String.format(Locale.US, "$%,.2f", v)
        else -> String.format(Locale.US, "$%.4f", v)
    }

    fun compactUsd(v: Double): String = when {
        v >= 1_000_000_000.0 -> String.format(Locale.US, "$%.2fB", v / 1_000_000_000.0)
        v >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", v / 1_000_000.0)
        v >= 1_000.0 -> String.format(Locale.US, "$%.0fK", v / 1_000.0)
        else -> String.format(Locale.US, "$%.0f", v)
    }

    fun compactToken(v: Double): String = when {
        v >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", v / 1_000_000_000.0)
        v >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", v / 1_000_000.0)
        v >= 1_000.0 -> String.format(Locale.US, "%,.1fK", v / 1_000.0)
        v >= 1.0 -> String.format(Locale.US, "%,.2f", v)
        else -> String.format(Locale.US, "%.4f", v)
    }

    fun pct(v: Double): String {
        val sign = if (v >= 0) "+" else ""
        return if (abs(v) >= 10.0) String.format(Locale.US, "%s%.0f%%", sign, v)
        else String.format(Locale.US, "%s%.1f%%", sign, v)
    }

    fun shortAddress(addr: String): String =
        if (addr.length > 10) "${addr.take(4)}…${addr.takeLast(4)}" else addr
}

fun riskAccentColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilColors.Safe
    RiskLevel.MODERATE -> VigilColors.Caution
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilColors.Danger
}

fun riskContainerColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilColors.SafeContainer
    RiskLevel.MODERATE -> VigilColors.CautionContainer
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilColors.DangerContainer
}

fun safetyTierLabel(level: RiskLevel): String = when (level) {
    RiskLevel.LOW -> "Safe"
    RiskLevel.MODERATE -> "Caution"
    RiskLevel.HIGH -> "Risk"
    RiskLevel.CRITICAL -> "Critical"
}

@DrawableRes
fun bundledTokenLogoRes(symbol: String): Int? = when (symbol.trim().uppercase()) {
    "SOL", "WSOL" -> R.drawable.token_sol
    "SKR", "SEEKER" -> R.drawable.token_skr
    "JUP" -> R.drawable.token_jup
    "BONK" -> R.drawable.token_bonk
    "USDC" -> R.drawable.token_usdc
    else -> null
}

@DrawableRes
fun bundledDexBadgeRes(dexName: String?): Int? {
    val d = dexName?.lowercase().orEmpty()
    return when {
        "raydium" in d -> R.drawable.dex_raydium
        "orca" in d -> R.drawable.dex_orca
        "meteora" in d -> R.drawable.dex_meteora
        "pump" in d -> R.drawable.ic_dex_pumpswap
        else -> null
    }
}

private val FallbackAvatarPalette = listOf(
    Color(0xFF0052FF),
    Color(0xFF0D9488),
    Color(0xFFD97706),
    Color(0xFFE11D48),
    Color(0xFF2563EB),
    Color(0xFF059669),
    Color(0xFF475569),
)

/**
 * Resolves a fast, reliable logo URL:
 * prefers CoinGecko coin-images CDN, and automatically falls back to DexScreener's fast
 * Solana token CDN whenever GeckoTerminal's asset CDN stalls or returns empty.
 */
private fun effectiveLogoUrl(imageUrl: String?, tokenAddress: String?): String? {
    val clean = imageUrl?.trim().orEmpty()
    if (clean.startsWith("https://coin-images.coingecko.com/")) return clean
    val mint = tokenAddress?.trim().orEmpty()
    if (mint.length in 32..44 && !mint.contains(" ")) {
        return "https://dd.dexscreener.com/ds-data/tokens/solana/$mint.png"
    }
    if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
    return null
}

@Composable
fun TokenLogo(
    symbol: String,
    imageUrl: String? = null,
    tokenAddress: String? = null,
    dexName: String? = null,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier,
) {
    val bundled = bundledTokenLogoRes(symbol)
    val resolvedUrl = effectiveLogoUrl(imageUrl, tokenAddress)
    val dexBadge = bundledDexBadgeRes(dexName)
    val ctx = LocalContext.current

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(VigilColors.SurfaceSubtle)
                .border(0.75.dp, Color(0x140A0B0D), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (bundled != null) {
                Image(
                    painter = painterResource(bundled),
                    contentDescription = symbol,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (!resolvedUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(ctx)
                        .data(resolvedUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = symbol,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { TokenFallbackCircle(symbol, size) },
                    error = { TokenFallbackCircle(symbol, size) },
                )
            } else {
                TokenFallbackCircle(symbol, size)
            }
        }

        if (dexBadge != null && size >= 34.dp) {
            val badgeSize = (size.value * 0.40f).coerceIn(14f, 18f).dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(1.5.dp)
                    .clip(CircleShape),
            ) {
                Image(
                    painter = painterResource(dexBadge),
                    contentDescription = dexName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun TokenFallbackCircle(symbol: String, size: Dp) {
    val clean = symbol.trim().uppercase().filter { it.isLetterOrDigit() }
    val bg = FallbackAvatarPalette[abs(clean.hashCode()) % FallbackAvatarPalette.size]
    val initials = clean.take(2).ifEmpty { "TK" }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            color = Color.White,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.34f).sp,
            maxLines = 1,
        )
    }
}

/**
 * Unified Safety Score Badge (0–100, higher = safer — matches HealthRing 1:1 across every screen!).
 */
@Composable
fun SafetyBadge(
    level: RiskLevel,
    healthScore: Int,
    modifier: Modifier = Modifier,
) {
    val fg = riskAccentColor(level)
    val bg = riskContainerColor(level)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = "${safetyTierLabel(level)} $healthScore",
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = VigilFonts.Sans,
            maxLines = 1,
        )
    }
}

@Composable
fun AreaSparklineCanvas(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.2.dp,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: return@Canvas
        val maxVal = points.maxOrNull() ?: return@Canvas
        val range = if (abs(maxVal - minVal) < 1e-12) 1.0 else (maxVal - minVal)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = size.height * 0.12f
        val drawH = size.height - padY * 2f

        val coords = points.mapIndexed { idx, value ->
            val x = idx * stepX
            val norm = ((value - minVal) / range).toFloat()
            val y = size.height - padY - norm * drawH
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 1 until coords.size) {
                val prev = coords[i - 1]
                val curr = coords[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, size.height)
            lineTo(coords.first().x, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.16f), Color.Transparent),
                startY = 0f,
                endY = size.height,
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = strokeWidth.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/**
 * Smooth cubic-Bezier mini sparkline (no sharp right-angle polylines!).
 */
@Composable
fun MiniSparkline(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.8.dp,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: return@Canvas
        val maxVal = points.maxOrNull() ?: return@Canvas
        val range = if (abs(maxVal - minVal) < 1e-12) 1.0 else (maxVal - minVal)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = size.height * 0.18f
        val drawH = size.height - padY * 2f

        val coords = points.mapIndexed { idx, value ->
            val x = idx * stepX
            val norm = ((value - minVal) / range).toFloat()
            val y = size.height - padY - norm * drawH
            Offset(x, y)
        }

        val path = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 1 until coords.size) {
                val prev = coords[i - 1]
                val curr = coords[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = strokeWidth.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
fun HealthRing(
    healthScore: Int,
    riskLevel: RiskLevel,
    modifier: Modifier = Modifier.size(58.dp),
) {
    val color = riskAccentColor(riskLevel)
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = 4.5.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = VigilColors.SurfaceMuted,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * (healthScore.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$healthScore",
                color = VigilColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = VigilFonts.Display,
            )
            Text(
                text = "Safety",
                color = VigilColors.TextMuted,
                fontSize = 8.5.sp,
                fontFamily = VigilFonts.Sans,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun CoinGeckoAttributionFooter(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Data by",
            fontFamily = VigilFonts.Sans,
            fontSize = 12.sp,
            color = VigilColors.TextMuted,
        )
        Spacer(Modifier.size(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.coingecko.com/en/api")),
                        )
                    }
                }
                .padding(horizontal = 3.dp, vertical = 2.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.brand_coingecko),
                contentDescription = "CoinGecko",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape),
            )
            Text(
                text = "CoinGecko",
                fontFamily = VigilFonts.Sans,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = VigilColors.TextSecondary,
                textDecoration = TextDecoration.Underline,
            )
        }
        Text(
            text = "  ·  ",
            fontSize = 12.sp,
            color = VigilColors.TextMuted,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.geckoterminal.com")),
                        )
                    }
                }
                .padding(horizontal = 3.dp, vertical = 2.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.brand_geckoterminal),
                contentDescription = "GeckoTerminal",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape),
            )
            Text(
                text = "GeckoTerminal",
                fontFamily = VigilFonts.Sans,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = VigilColors.TextSecondary,
                textDecoration = TextDecoration.Underline,
            )
        }
    }
}

/**
 * Luminous pearl-glacier atmospheric backdrop rendered behind all 4 tabs
 * so frosted translucent glass plates & the floating glass dock catch genuine light depth.
 */
@Composable
fun VigilGlassBackdrop(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
    ) {
        val w = size.width
        val h = size.height
        // Top-left cool cobalt daylight wash
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(VigilColors.MeshCobalt.copy(alpha = 0.62f), Color.Transparent),
                center = Offset(w * 0.14f, h * 0.08f),
                radius = w * 0.88f,
            ),
            radius = w * 0.88f,
            center = Offset(w * 0.14f, h * 0.08f),
        )
        // Upper-right glacier mint highlight
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(VigilColors.MeshMint.copy(alpha = 0.52f), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.24f),
                radius = w * 0.72f,
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.92f, h * 0.24f),
        )
        // Mid-lower periwinkle ambient glow behind the floating frosted glass dock
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(VigilColors.MeshLavender.copy(alpha = 0.58f), Color.Transparent),
                center = Offset(w * 0.50f, h * 0.88f),
                radius = w * 0.85f,
            ),
            radius = w * 0.85f,
            center = Offset(w * 0.50f, h * 0.88f),
        )
    }
}

/**
 * Unified Apple Liquid-Glass surface modifier:
 * diagonal specular fill + bright top-left glass rim + whisper cool shadow.
 */
fun Modifier.vigilGlass(
    shape: Shape = RoundedCornerShape(22.dp),
    elevation: Dp = 10.dp,
    topAlpha: Float = 0.84f,
    bottomAlpha: Float = 0.66f,
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = Color(0x160F172A),
        spotColor = Color(0x180052FF),
    )
    .clip(shape)
    .background(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = topAlpha),
                Color(0xFFF6F9FF).copy(alpha = bottomAlpha),
            ),
        ),
    )
    .border(
        width = 1.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                VigilColors.GlassBorderLight,
                VigilColors.GlassBorderShade,
            ),
        ),
        shape = shape,
    )

fun Modifier.vigilGlassPill(elevation: Dp = 4.dp): Modifier =
    vigilGlass(
        shape = RoundedCornerShape(999.dp),
        elevation = elevation,
        topAlpha = 0.88f,
        bottomAlpha = 0.70f,
    )

@Composable
fun VigilBottomBar(
    activeTab: VigilTab,
    onSelect: (VigilTab) -> Unit,
    activeAlertsCount: Int,
) {
    val dockShape = RoundedCornerShape(30.dp)
    // Soft Apple-style scroll-edge frost veil so scrolled text melts cleanly behind the floating glass dock
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        VigilColors.Ground.copy(alpha = 0.86f),
                        VigilColors.Ground.copy(alpha = 0.96f),
                    ),
                ),
            )
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .vigilGlass(
                    shape = dockShape,
                    elevation = 16.dp,
                    topAlpha = 0.95f,
                    bottomAlpha = 0.88f,
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val fg = if (selected) VigilColors.Accent else VigilColors.TextSecondary
                val iconRes = when (tab) {
                    VigilTab.RADAR -> R.drawable.ic_nav_radar
                    VigilTab.PORTFOLIO -> R.drawable.ic_nav_wallet
                    VigilTab.GUARDS -> R.drawable.ic_nav_guards
                    VigilTab.SEEKER -> R.drawable.ic_nav_seeker
                }
                val itemShape = RoundedCornerShape(22.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(itemShape)
                        .then(
                            if (selected) {
                                Modifier
                                    .background(VigilColors.Accent.copy(alpha = 0.11f))
                                    .border(0.75.dp, VigilColors.Accent.copy(alpha = 0.22f), itemShape)
                            } else {
                                Modifier
                            },
                        )
                        .clickable { onSelect(tab) }
                        .padding(vertical = 4.dp),
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = tab.label,
                        tint = fg,
                        modifier = Modifier.size(21.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        color = fg,
                        fontFamily = VigilFonts.Sans,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
