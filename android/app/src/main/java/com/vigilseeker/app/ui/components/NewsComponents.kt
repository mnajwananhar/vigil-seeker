package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vigilseeker.app.data.CryptoNewsArticle
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Editorial Lead Story — full-width 16:9 cover image + clean headline + spatial left/right meta.
 * Zero middots, zero border cages, zero generic badge soup.
 */
@Composable
fun NewsLeadArticle(
    article: CryptoNewsArticle,
    onInspectTokenMint: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                HapticEngine.pulseTick(ctx)
                openArticleUrl(ctx, article.url)
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        var imageFailed by remember(article.imageUrl) { mutableStateOf(false) }
        if (!article.imageUrl.isNullOrBlank() && !imageFailed) {
            AsyncImage(
                model = article.imageUrl,
                contentDescription = article.title,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(184.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(VigilPalette.SurfaceMid),
            )
        }

        Text(
            text = article.title,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = 21.sp,
            lineHeight = 27.sp,
            letterSpacing = (-0.35).sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        if (article.relatedTokens.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                article.relatedTokens.forEach { tok ->
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onInspectTokenMint(tok.mint)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = VigilPalette.SurfaceMid,
                    ) {
                        Text(
                            text = tok.symbol,
                            color = VigilPalette.Volt,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = article.sourceName,
                color = VigilPalette.InkSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = formatNewsRelativeTime(article.publishedAtMs),
                color = VigilPalette.InkMuted,
                fontSize = 11.5.sp,
                maxLines = 1,
            )
        }
    }
}

/**
 * Compact Editorial News Row — borderless horizontal rhythm with right thumbnail and spatial meta.
 */
@Composable
fun NewsCompactArticle(
    article: CryptoNewsArticle,
    showRelatedChips: Boolean,
    horizontalPadding: Dp = 16.dp,
    onInspectTokenMint: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                HapticEngine.pulseTick(ctx)
                openArticleUrl(ctx, article.url)
            }
            .padding(horizontal = horizontalPadding, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = article.title,
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Body,
                fontWeight = FontWeight.Bold,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                letterSpacing = (-0.15).sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (showRelatedChips && article.relatedTokens.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    article.relatedTokens.forEach { tok ->
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                onInspectTokenMint(tok.mint)
                            },
                            shape = RoundedCornerShape(7.dp),
                            color = VigilPalette.SurfaceMid,
                        ) {
                            Text(
                                text = tok.symbol,
                                color = VigilPalette.Volt,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = article.sourceName,
                    color = VigilPalette.InkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = formatNewsRelativeTime(article.publishedAtMs),
                    color = VigilPalette.InkMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                )
            }
        }

        var imageFailed by remember(article.imageUrl) { mutableStateOf(false) }
        if (!article.imageUrl.isNullOrBlank() && !imageFailed) {
            Spacer(Modifier.width(14.dp))
            AsyncImage(
                model = article.imageUrl,
                contentDescription = article.title,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VigilPalette.SurfaceMid),
            )
        }
    }
}

@Composable
fun NewsSkeletonRow(horizontalPadding: Dp = 16.dp) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VigilSkeletonBox(
                    modifier = Modifier.fillMaxWidth(0.92f).height(15.dp),
                    shape = RoundedCornerShape(4.dp),
                )
                VigilSkeletonBox(
                    modifier = Modifier.fillMaxWidth(0.72f).height(15.dp),
                    shape = RoundedCornerShape(4.dp),
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    VigilSkeletonBox(
                        modifier = Modifier.width(78.dp).height(11.dp),
                        shape = RoundedCornerShape(4.dp),
                    )
                    VigilSkeletonBox(
                        modifier = Modifier.width(44.dp).height(11.dp),
                        shape = RoundedCornerShape(4.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            VigilSkeletonBox(
                modifier = Modifier.size(76.dp),
                shape = RoundedCornerShape(VigilRadius.sm),
            )
        }
        VigilHairline(modifier = Modifier.padding(horizontal = horizontalPadding))
    }
}

private fun openArticleUrl(ctx: android.content.Context, rawUrl: String) {
    val clean = rawUrl.trim()
    if (!clean.startsWith("http://") && !clean.startsWith("https://")) return
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(clean)))
    }
}

fun formatNewsRelativeTime(publishedAtMs: Long): String {
    if (publishedAtMs <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() - publishedAtMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3_600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3_600L}h ago"
        diffSec < 172_800L -> "Yesterday"
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(publishedAtMs))
    }
}
