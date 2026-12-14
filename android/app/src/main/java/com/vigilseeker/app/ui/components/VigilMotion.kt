package com.vigilseeker.app.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import kotlin.math.roundToInt

/**
 * Physical motion & spatial navigation primitives for VIGIL:
 * - Immediate pointer-down spring compression (`vigilPressable`)
 * - Smooth spring-sliding Signal Vermilion editorial underline tabs (`VigilEditorialTabs`)
 * - Directional push/pop & tab-index shared-axis transitions
 * - Vertical numeric roll (`VigilAnimatedMetricText`) & damped error shake (`rememberShakeOffset`)
 * - System reduced-motion compliance (`ANIMATOR_DURATION_SCALE == 0f`)
 */
object VigilMotion {
    val FastEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    fun directionalTabTransition(
        forward: Boolean,
        reducedMotion: Boolean,
    ): ContentTransform {
        if (reducedMotion) {
            return fadeIn(tween(90)) togetherWith fadeOut(tween(90))
        }
        val sign = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = fadeIn(tween(170, easing = FastEaseOut)) +
                slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 520f),
                    initialOffsetX = { fullWidth -> sign * (fullWidth / 14).coerceAtLeast(24) },
                ),
            initialContentExit = fadeOut(tween(120, easing = FastEaseOut)) +
                slideOutHorizontally(
                    animationSpec = tween(140, easing = FastEaseOut),
                    targetOffsetX = { fullWidth -> -sign * (fullWidth / 18).coerceAtLeast(18) },
                ),
            sizeTransform = SizeTransform(clip = false),
        )
    }

    fun pushPopScreenTransition(
        isPush: Boolean,
        reducedMotion: Boolean,
    ): ContentTransform {
        if (reducedMotion) {
            return fadeIn(tween(110)) togetherWith fadeOut(tween(90))
        }
        return if (isPush) {
            (
                fadeIn(tween(190, easing = FastEaseOut)) +
                    slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                        initialOffsetX = { fullWidth -> (fullWidth * 0.24f).roundToInt() },
                    )
                ).togetherWith(
                fadeOut(tween(150, easing = FastEaseOut)) +
                    slideOutHorizontally(
                        animationSpec = tween(170, easing = FastEaseOut),
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.10f).roundToInt() },
                    ),
            )
        } else {
            (
                fadeIn(tween(170, easing = FastEaseOut)) +
                    slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 480f),
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.12f).roundToInt() },
                    )
                ).togetherWith(
                fadeOut(tween(150, easing = FastEaseOut)) +
                    slideOutHorizontally(
                        animationSpec = tween(170, easing = FastEaseOut),
                        targetOffsetX = { fullWidth -> (fullWidth * 0.24f).roundToInt() },
                    ),
            )
        }
    }
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Tactile press compression that responds immediately on pointer-down (`collectIsPressedAsState`),
 * with interruptible spring physics and optional mechanical tick haptic.
 */
fun Modifier.vigilPressable(
    enabled: Boolean = true,
    scaleDown: Float = 0.97f,
    haptic: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val ctx = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reducedMotion) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 620f,
        ),
        label = "vigil_press_scale",
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.45f
            pressed -> 0.88f
            else -> 1f
        },
        animationSpec = tween(90),
        label = "vigil_press_alpha",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
        ) {
            if (haptic) HapticEngine.pulseTick(ctx)
            onClick()
        }
}

/**
 * Editorial underlined tab strip with a spring-gliding Signal Vermilion indicator rail.
 * Eliminates abrupt teleporting underline bars across Markets, Alerts, Wallet, and Dossier.
 */
@Composable
fun VigilEditorialTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    showBottomHairline: Boolean = true,
    spacing: Dp = 22.dp,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val tabBoundsPx = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }

    val safeSelected = selectedIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val targetBounds = tabBoundsPx[safeSelected]
    val targetIndicatorWidthDp = with(density) {
        val rawWidth = targetBounds?.second ?: 0f
        if (rawWidth > 0f) (rawWidth * 0.72f).toDp().coerceIn(24.dp, 56.dp) else 32.dp
    }
    val targetIndicatorOffsetDp = with(density) {
        if (targetBounds != null) {
            val centerPx = targetBounds.first + (targetBounds.second / 2f)
            centerPx.toDp() - (targetIndicatorWidthDp / 2f)
        } else {
            0.dp
        }
    }

    val indicatorOffset by animateDpAsState(
        targetValue = targetIndicatorOffsetDp,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.82f, stiffness = 480f)
        },
        label = "editorial_tab_offset",
    )
    val indicatorWidth by animateDpAsState(
        targetValue = targetIndicatorWidthDp,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.84f, stiffness = 500f)
        },
        label = "editorial_tab_width",
    )

    val rowScrollModifier = if (scrollable) {
        Modifier.horizontalScroll(rememberScrollState())
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().then(rowScrollModifier)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, label ->
                    val selected = index == safeSelected
                    val inkColor by animateColorAsState(
                        targetValue = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                        animationSpec = tween(150),
                        label = "tab_ink_$index",
                    )
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                tabBoundsPx[index] = coords.positionInParent().x to coords.size.width.toFloat()
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (index != safeSelected) HapticEngine.pulseTick(ctx)
                                onSelect(index)
                            }
                            .padding(top = 6.dp, bottom = 11.dp),
                    ) {
                        Text(
                            text = label,
                            color = inkColor,
                            fontFamily = VigilFonts.Display,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (tabs.isNotEmpty() && targetBounds != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = indicatorOffset)
                        .width(indicatorWidth)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.Volt),
                )
            }
        }
        if (showBottomHairline) {
            HorizontalDivider(thickness = 0.5.dp, color = VigilPalette.Hairline)
        }
    }
}

/**
 * Unified spacious header for all full-screen sub-pages (`48dp` back touch target + title + optional trailing slot).
 */
@Composable
fun VigilSubScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val ctx = LocalContext.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .vigilPressable(scaleDown = 0.92f) { onBack() },
                contentAlignment = Alignment.CenterStart,
            ) {
                Surface(
                    shape = CircleShape,
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_back),
                            contentDescription = "Back",
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    letterSpacing = (-0.5).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = VigilPalette.InkMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * Smooth vertical roll for live financial values (`MCap <-> Price`, balance privacy `••••••`, currency changes).
 */
@Composable
fun VigilAnimatedMetricText(
    text: String,
    style: TextStyle,
    color: Color = VigilPalette.InkPrimary,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val reducedMotion = rememberReducedMotion()
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(90)) togetherWith fadeOut(tween(90))
            } else {
                (
                    fadeIn(tween(150, easing = VigilMotion.FastEaseOut)) +
                        slideInVertically(tween(150, easing = VigilMotion.FastEaseOut)) { it / 2 }
                    ).togetherWith(
                    fadeOut(tween(110)) +
                        slideOutVertically(tween(120)) { -it / 2 },
                ) using SizeTransform(clip = false)
            }
        },
        label = "animated_metric_text",
        modifier = modifier,
    ) { targetText ->
        Text(
            text = targetText,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Damped horizontal shake offset (`IntOffset`) triggered whenever [triggerCount] increments above 0.
 */
@Composable
fun rememberShakeOffset(triggerCount: Int): IntOffset {
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(triggerCount) {
        if (triggerCount > 0 && !reducedMotion) {
            val steps = floatArrayOf(-14f, 12f, -9f, 6f, -3f, 0f)
            for (dpVal in steps) {
                val px = with(density) { dpVal.dp.toPx() }
                offsetX.animateTo(
                    targetValue = px,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessHigh,
                    ),
                )
            }
        } else {
            offsetX.snapTo(0f)
        }
    }
    return IntOffset(offsetX.value.roundToInt(), 0)
}
