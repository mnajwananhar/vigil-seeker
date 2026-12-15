package com.vigilseeker.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SecurityCheckItem
import com.vigilseeker.app.data.SecurityCheckStatus
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.VigilClipboard

/**
 * Modular Single-Source-of-Truth UI Primitives for VIGIL.
 *
 * Every shared visual element (cards, dividers, sheet drag handles, circular icon/close buttons,
 * primary/secondary/danger CTAs, empty states, search inputs, safety seal rings, and security
 * check rows) lives here once so changing a token or geometry updates every screen uniformly.
 */

@Composable
fun VigilHairline(
    modifier: Modifier = Modifier,
    color: Color = VigilPalette.Hairline,
    thickness: Dp = 0.5.dp,
) {
    HorizontalDivider(
        modifier = modifier,
        color = color,
        thickness = thickness,
    )
}

@Composable
fun VigilSheetHandle(
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    Box(
        modifier = modifier
            .width(36.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(if (accent) VigilPalette.Volt.copy(alpha = 0.75f) else VigilPalette.BorderSubtle),
    )
}

@Composable
fun VigilCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(VigilRadius.lg),
    color: Color = VigilPalette.SurfaceLow,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalSpacing: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = shape,
        color = color,
        border = border,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

@Composable
fun VigilIconCircleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 15.dp,
    containerColor: Color = VigilPalette.SurfaceMid,
    iconTint: Color = VigilPalette.InkSecondary,
    border: BorderStroke? = null,
    haptic: Boolean = true,
) {
    val ctx = LocalContext.current
    Surface(
        onClick = {
            if (haptic) HapticEngine.pulseTick(ctx)
            onClick()
        },
        shape = CircleShape,
        color = containerColor,
        border = border,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun VigilCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 15.dp,
    containerColor: Color = VigilPalette.SurfaceMid,
    iconTint: Color = VigilPalette.InkSecondary,
    contentDescription: String = "Close",
) {
    VigilIconCircleButton(
        iconRes = R.drawable.ic_close,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        containerColor = containerColor,
        iconTint = iconTint,
    )
}

@Composable
fun VigilPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes leadingIconRes: Int? = null,
    height: Dp = 48.dp,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(VigilRadius.md),
        colors = ButtonDefaults.buttonColors(
            containerColor = VigilPalette.Volt,
            contentColor = VigilPalette.OnVolt,
            disabledContainerColor = VigilPalette.SurfaceHigh,
            disabledContentColor = VigilPalette.InkMuted,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = VigilPalette.OnVolt,
            )
            Spacer(Modifier.width(8.dp))
        } else if (leadingIconRes != null) {
            Icon(
                painter = painterResource(leadingIconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VigilSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes leadingIconRes: Int? = null,
    iconTint: Color = VigilPalette.InkPrimary,
    containerColor: Color = VigilPalette.SurfaceMid,
    contentColor: Color = VigilPalette.InkPrimary,
    border: BorderStroke? = null,
    height: Dp = 48.dp,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(VigilRadius.md),
        color = containerColor,
        border = border,
        modifier = modifier.height(height),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIconRes != null) {
                Icon(
                    painter = painterResource(leadingIconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = if (enabled) contentColor else VigilPalette.InkMuted,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun VigilDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes leadingIconRes: Int? = null,
    height: Dp = 48.dp,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(VigilRadius.md),
        border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
        colors = ButtonDefaults.buttonColors(
            containerColor = VigilPalette.DangerSurface,
            contentColor = VigilPalette.Danger,
            disabledContainerColor = VigilPalette.SurfaceHigh,
            disabledContentColor = VigilPalette.InkMuted,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        if (leadingIconRes != null) {
            Icon(
                painter = painterResource(leadingIconRes),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun VigilEmptyStateCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    mood: VexMood = VexMood.CALM,
    mascotSize: Dp = 84.dp,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    linkActionLabel: String? = null,
    onLinkAction: (() -> Unit)? = null,
    containerColor: Color = VigilPalette.SurfaceLow,
    border: BorderStroke? = null,
) {
    VigilCard(
        modifier = modifier,
        color = containerColor,
        border = border,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VexMascot(mood = mood, size = mascotSize)
            Text(
                text = title,
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Spacer(Modifier.height(4.dp))
                VigilPrimaryButton(
                    text = primaryActionLabel,
                    onClick = onPrimaryAction,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (linkActionLabel != null && onLinkAction != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = linkActionLabel,
                    color = VigilPalette.Volt,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onLinkAction() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
fun VigilSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    showSearchIcon: Boolean = true,
    showPasteButton: Boolean = false,
    onPasteSubmit: ((String) -> Unit)? = null,
    isLoading: Boolean = false,
    imeAction: ImeAction = ImeAction.Search,
    onSubmit: (() -> Unit)? = null,
    containerColor: Color = VigilPalette.SurfaceMid,
    border: BorderStroke? = null,
    height: Dp = 44.dp,
) {
    val ctx = LocalContext.current
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = containerColor,
        border = border,
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showSearchIcon) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = VigilPalette.InkMuted,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Body,
                        fontSize = 13.5.sp,
                    ),
                    cursorBrush = SolidColor(VigilPalette.Volt),
                    keyboardOptions = KeyboardOptions(imeAction = imeAction),
                    keyboardActions = KeyboardActions(
                        onSearch = { onSubmit?.invoke() },
                        onDone = { onSubmit?.invoke() },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp,
                    color = VigilPalette.Volt,
                )
            } else if (value.isNotEmpty()) {
                IconButton(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onValueChange("")
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Clear",
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            } else if (showPasteButton) {
                IconButton(
                    onClick = {
                        val clip = VigilClipboard.readText(ctx)
                        if (clip.isNotBlank()) {
                            HapticEngine.pulseTick(ctx)
                            onValueChange(clip)
                            onPasteSubmit?.invoke(clip)
                        }
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_paste),
                        contentDescription = "Paste",
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

/**
 * Single precision 280-degree animated ring wrapping VIGIL's bespoke Safety Seal mascot.
 * Shared 1:1 between Token Dossier and Wallet Portfolio Health so both surfaces stay identical.
 */
@Composable
fun VigilSafetySealRing(
    riskLevel: RiskLevel,
    score0To100: Int,
    modifier: Modifier = Modifier,
    ringSize: Dp = 84.dp,
    sealSize: Dp = 60.dp,
) {
    val clamped = score0To100.coerceIn(0, 100)
    val safetyTone = riskToneColor(riskLevel)
    var armed by remember(clamped) { mutableStateOf(false) }
    LaunchedEffect(clamped) { armed = true }
    val targetSweep = ((clamped / 100f) * 280f).coerceIn(22f, 280f)
    val ringSweep by animateFloatAsState(
        targetValue = if (armed) targetSweep else 22f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "vigil_safety_ring_sweep",
    )

    Box(
        modifier = modifier.size(ringSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sw = 4.dp.toPx()
            val inset = sw / 2f + 1.dp.toPx()
            val sz = Size(size.width - inset * 2f, size.height - inset * 2f)
            drawArc(
                color = VigilPalette.SurfaceHigh,
                startAngle = 130f,
                sweepAngle = 280f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = sz,
                style = Stroke(width = sw, cap = StrokeCap.Round),
            )
            drawArc(
                color = safetyTone,
                startAngle = 130f,
                sweepAngle = ringSweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = sz,
                style = Stroke(width = sw, cap = StrokeCap.Round),
            )
        }
        VigilSafetySealImage(riskLevel = riskLevel, size = sealSize)
    }
}

enum class VigilCheckRowStyle {
    WHOOP_EXPANDABLE,
    DIFF_TINTED,
}

fun securityCheckTone(status: SecurityCheckStatus): Color = when (status) {
    SecurityCheckStatus.PASS -> VigilPalette.Safe
    SecurityCheckStatus.WARN -> VigilPalette.Caution
    SecurityCheckStatus.FAIL -> VigilPalette.Danger
    SecurityCheckStatus.UNKNOWN -> VigilPalette.InkMuted
}

fun securityCheckDiffTint(status: SecurityCheckStatus): Color = when (status) {
    SecurityCheckStatus.PASS -> VigilPalette.SafeDiffTint
    SecurityCheckStatus.WARN -> VigilPalette.CautionDiffTint
    SecurityCheckStatus.FAIL -> VigilPalette.DangerDiffTint
    SecurityCheckStatus.UNKNOWN -> VigilPalette.SurfaceLow
}

@DrawableRes
fun securityCheckIconRes(status: SecurityCheckStatus): Int = when (status) {
    SecurityCheckStatus.PASS -> R.drawable.ic_check_circle
    SecurityCheckStatus.WARN, SecurityCheckStatus.FAIL, SecurityCheckStatus.UNKNOWN -> R.drawable.ic_risk_warning
}

/**
 * Unified Security Check Row powering Token Dossier, Link Firewall, and Floating Quick Audit.
 */
@Composable
fun VigilSecurityCheckRow(
    check: SecurityCheckItem,
    style: VigilCheckRowStyle = VigilCheckRowStyle.WHOOP_EXPANDABLE,
    modifier: Modifier = Modifier,
) {
    val tone = securityCheckTone(check.status)
    when (style) {
        VigilCheckRowStyle.WHOOP_EXPANDABLE -> {
            var expanded by remember(check.id) { mutableStateOf(check.status != SecurityCheckStatus.PASS) }
            val activeBarIndex = when (check.status) {
                SecurityCheckStatus.FAIL -> 0
                SecurityCheckStatus.WARN -> 1
                SecurityCheckStatus.PASS -> 2
                SecurityCheckStatus.UNKNOWN -> -1
            }
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = check.title,
                        color = VigilPalette.InkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (barIdx in 0..2) {
                            val lit = barIdx == activeBarIndex
                            Box(
                                modifier = Modifier
                                    .width(12.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(if (lit) tone else VigilPalette.SurfaceHigh),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_v_chevron_down),
                            contentDescription = null,
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier
                                .size(14.dp)
                                .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                        )
                    }
                }
                AnimatedVisibility(visible = expanded) {
                    Text(
                        text = check.detail,
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        VigilCheckRowStyle.DIFF_TINTED -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = securityCheckDiffTint(check.status),
                modifier = modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(securityCheckIconRes(check.status)),
                        contentDescription = null,
                        tint = tone,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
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
    }
}
