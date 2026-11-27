package com.cinelume.iptv.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.domain.model.QualityBadgeInfo
import com.cinelume.iptv.ui.theme.LiveCrimson
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeSky
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.TextPrimary

@Composable
fun CineLumeBrandMark(
    modifier: Modifier = Modifier,
    iconSize: Dp = 32.dp,
    showDemoBadge: Boolean = true,
    compact: Boolean = false
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_cinelume_icon),
            contentDescription = stringResource(R.string.cd_brand_logo),
            modifier = Modifier
                .size(iconSize)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, LumeAmber.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp)
        ) {
            Text(
                text = stringResource(R.string.brand_title),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(LumeAmber)
                    .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.brand_tag),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = OnLumeAmber,
                    maxLines = 1
                )
            }
            if (showDemoBadge) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(LumeTeal.copy(alpha = 0.16f))
                        .border(1.dp, LumeTeal.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                        .padding(horizontal = if (compact) 6.dp else 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (compact) R.string.demo_mode_badge_short else R.string.demo_mode_badge
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = LumeTeal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun CineLumeArtworkSurface(
    item: MediaItem,
    preferBackdrop: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment? = null,
    targetWidthDp: Dp? = null,
    targetHeightDp: Dp? = null
) {
    @DrawableRes val resId = if (preferBackdrop) {
        item.backdropRes ?: item.posterRes
    } else {
        item.posterRes ?: item.backdropRes
    }
    val remoteUrl = if (preferBackdrop) {
        item.backdropUrl ?: item.posterUrl
    } else {
        item.posterUrl ?: item.backdropUrl
    }
    val remoteAlignment = alignment ?: if (preferBackdrop) {
        BiasAlignment(horizontalBias = 0f, verticalBias = -0.20f)
    } else {
        BiasAlignment(horizontalBias = 0f, verticalBias = -0.10f)
    }

    when {
        !remoteUrl.isNullOrBlank() -> {
            val context = LocalContext.current
            val density = LocalDensity.current
            val resolvedW = targetWidthDp ?: if (preferBackdrop) 480.dp else 160.dp
            val resolvedH = targetHeightDp ?: if (preferBackdrop) 270.dp else 240.dp
            val widthPx = with(density) { resolvedW.roundToPx().coerceIn(96, 1280) }
            val heightPx = with(density) { resolvedH.roundToPx().coerceIn(96, 960) }

            val request = remember(context, remoteUrl, widthPx, heightPx) {
                ImageRequest.Builder(context)
                    .data(remoteUrl)
                    .size(widthPx, heightPx)
                    .scale(Scale.FILL)
                    .precision(Precision.INEXACT)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(180)
                    .build()
            }

            SubcomposeAsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = remoteAlignment,
                modifier = modifier,
                loading = {
                    ProgressiveArtworkPlaceholder(
                        palette = item.artPalette,
                        isWide = preferBackdrop,
                        modifier = Modifier.fillMaxSize()
                    )
                },
                error = {
                    if (resId != null) {
                        val fallbackPainter = painterResource(id = resId)
                        Image(
                            painter = fallbackPainter,
                            contentDescription = contentDescription,
                            contentScale = ContentScale.Crop,
                            alignment = alignment ?: resolveDrawableAlignment(fallbackPainter, preferBackdrop),
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        ProceduralCinemaArtwork(
                            palette = item.artPalette,
                            isWide = preferBackdrop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            )
        }
        resId != null -> {
            val painter = painterResource(id = resId)
            Image(
                painter = painter,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = alignment ?: resolveDrawableAlignment(painter, preferBackdrop),
                modifier = modifier
            )
        }
        else -> {
            ProceduralCinemaArtwork(
                palette = item.artPalette,
                isWide = preferBackdrop,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun ProgressiveArtworkPlaceholder(
    palette: ArtPalette,
    isWide: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "artwork_shimmer")
    val progress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "artwork_shimmer_progress"
    )
    Box(modifier = modifier) {
        ProceduralCinemaArtwork(
            palette = palette,
            isWide = isWide,
            modifier = Modifier.fillMaxSize()
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val startX = w * progress
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        TextPrimary.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    start = Offset(startX - w * 0.35f, 0f),
                    end = Offset(startX + w * 0.35f, h)
                )
            )
        }
    }
}

private fun resolveDrawableAlignment(painter: Painter, preferBackdrop: Boolean): Alignment {
    val size = painter.intrinsicSize
    if (!size.isSpecified || size.width <= 0f || size.height <= 0f) {
        return Alignment.Center
    }
    val isPortraitSource = size.height > size.width * 1.05f
    val isLandscapeSource = size.width > size.height * 1.05f
    return when {
        // Keep upper-middle subject (marquee/character/horizon) intact when framing portrait art in 16:9
        preferBackdrop && isPortraitSource -> BiasAlignment(horizontalBias = 0f, verticalBias = -0.22f)
        // Center architectural/focal left-third subject when framing landscape art in 2:3 posters
        !preferBackdrop && isLandscapeSource -> BiasAlignment(horizontalBias = -0.18f, verticalBias = 0f)
        else -> Alignment.Center
    }
}

@Composable
private fun ProceduralCinemaArtwork(
    palette: ArtPalette,
    isWide: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(palette.primary, palette.secondary, ObsidianBase)
            )
        )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val seed = palette.motifSeed

            // Ambient radial cinema lamp glow
            val glowCenter = Offset(
                x = if (seed % 2 == 0) w * 0.70f else w * 0.30f,
                y = if (isWide) h * 0.34f else h * 0.28f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = 0.44f),
                        palette.primary.copy(alpha = 0.20f),
                        Color.Transparent
                    ),
                    center = glowCenter,
                    radius = maxOf(w, h) * 0.65f
                ),
                radius = maxOf(w, h) * 0.65f,
                center = glowCenter
            )

            // Projector beam cone
            val beamPath = Path().apply {
                if (seed % 3 == 0) {
                    moveTo(w * 0.12f, 0f)
                    lineTo(w * 0.96f, h * 0.62f)
                    lineTo(w * 0.56f, h)
                    lineTo(0f, h * 0.35f)
                    close()
                } else {
                    moveTo(w * 0.85f, 0f)
                    lineTo(w * 0.10f, h * 0.75f)
                    lineTo(w * 0.48f, h)
                    lineTo(w, h * 0.42f)
                    close()
                }
            }
            drawPath(
                path = beamPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = 0.18f),
                        Color.Transparent
                    )
                )
            )

            // Crisp architectural horizon / lens arcs
            drawCircle(
                color = palette.accent.copy(alpha = 0.24f),
                radius = minOf(w, h) * 0.34f,
                center = glowCenter,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = TextPrimary.copy(alpha = 0.09f),
                radius = minOf(w, h) * 0.54f,
                center = glowCenter,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )

            // Subtle cinema depth vignette
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to TextPrimary.copy(alpha = 0.05f),
                    0.45f to Color.Transparent,
                    1.0f to ObsidianBase.copy(alpha = 0.48f)
                )
            )
        }
    }
}

@Composable
fun QualityBadge(
    label: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    if (label.isBlank()) return
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (highlighted) Color(0xE61B1408)
                else ObsidianBase.copy(alpha = 0.86f)
            )
            .border(
                width = 1.dp,
                color = if (highlighted) LumeAmber.copy(alpha = 0.72f)
                else TextPrimary.copy(alpha = 0.24f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) LumeAmber else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MediaQualityBadge(
    info: QualityBadgeInfo,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showOriginHint: Boolean = false,
    badgeTag: String? = null
) {
    val originTag = when {
        !showOriginHint -> null
        info.isVerified -> stringResource(R.string.quality_verified_tag)
        info.isDeclared -> stringResource(R.string.quality_declared_tag)
        else -> null
    }
    val baseText = if (compact && !showOriginHint) info.compactLabel else info.label
    val displayText = if (originTag != null) "$baseText • $originTag" else baseText
    if (displayText.isBlank()) return

    val bgColor = if (info.isVerified) Color(0xE6081E1D) else Color(0xE61B1408)
    val borderColor = if (info.isVerified) LumeTeal.copy(alpha = 0.82f) else LumeAmber.copy(alpha = 0.72f)
    val contentColor = if (info.isVerified) LumeTeal else LumeAmber

    val tagModifier = if (badgeTag != null) modifier.testTag(badgeTag) else modifier
    Row(
        modifier = tagModifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (info.isVerified) {
            Icon(
                imageVector = Icons.Rounded.Verified,
                contentDescription = stringResource(R.string.quality_verified_tag),
                tint = LumeTeal,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = displayText,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (info.isVerified) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
fun HdrBadge(
    hdrFormat: String,
    isVerified: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (hdrFormat.isBlank()) return
    val accent = if (isVerified) LumeTeal else LumeSky
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ObsidianBase.copy(alpha = 0.88f))
            .border(1.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = hdrFormat,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
fun LiveBadge(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(LiveCrimson)
            .border(1.dp, TextPrimary.copy(alpha = 0.24f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(TextPrimary)
        )
        Text(
            text = stringResource(R.string.player_live_badge),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun CineLumeTitleLogoOrText(
    item: MediaItem,
    logosEnabled: Boolean,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    maxLogoWidth: Dp = 320.dp,
    maxLogoHeight: Dp = 84.dp,
    maxTextLines: Int = 2
) {
    val logoUrl = if (logosEnabled) item.logoUrl?.takeIf { it.isNotBlank() } else null
    if (logoUrl != null) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val widthPx = with(density) { maxLogoWidth.roundToPx().coerceIn(120, 960) }
        val heightPx = with(density) { maxLogoHeight.roundToPx().coerceIn(48, 360) }
        val request = remember(context, logoUrl, widthPx, heightPx) {
            ImageRequest.Builder(context)
                .data(logoUrl)
                .size(widthPx, heightPx)
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(180)
                .build()
        }
        SubcomposeAsyncImage(
            model = request,
            contentDescription = item.cinemaTitle,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = modifier
                .widthIn(max = maxLogoWidth)
                .heightIn(max = maxLogoHeight),
            loading = {
                Text(
                    text = item.cinemaTitle,
                    style = textStyle,
                    color = TextPrimary,
                    maxLines = maxTextLines,
                    overflow = TextOverflow.Ellipsis
                )
            },
            error = {
                Text(
                    text = item.cinemaTitle,
                    style = textStyle,
                    color = TextPrimary,
                    maxLines = maxTextLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
    } else {
        Text(
            text = item.cinemaTitle,
            style = textStyle,
            color = TextPrimary,
            maxLines = maxTextLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
    }
}

@Composable
fun CineLumeCastAvatar(
    name: String,
    profileUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp
) {
    val initials = remember(name) {
        name.trim().split(' ')
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifBlank { "?" }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(LumeAmber.copy(alpha = 0.14f))
            .border(1.dp, LumeAmber.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!profileUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val density = LocalDensity.current
            val px = with(density) { size.roundToPx().coerceIn(64, 320) }
            val request = remember(context, profileUrl, px) {
                ImageRequest.Builder(context)
                    .data(profileUrl)
                    .size(px, px)
                    .scale(Scale.FILL)
                    .precision(Precision.INEXACT)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .crossfade(160)
                    .build()
            }
            SubcomposeAsyncImage(
                model = request,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleSmall,
                        color = LumeAmber
                    )
                },
                error = {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleSmall,
                        color = LumeAmber
                    )
                }
            )
        } else {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleSmall,
                color = LumeAmber
            )
        }
    }
}

@Composable
fun CineLumeEpisodeStill(
    stillUrl: String?,
    fallbackItem: MediaItem,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    if (!stillUrl.isNullOrBlank()) {
        val context = LocalContext.current
        val request = remember(context, stillUrl) {
            ImageRequest.Builder(context)
                .data(stillUrl)
                .size(480, 270)
                .scale(Scale.FILL)
                .precision(Precision.INEXACT)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(180)
                .build()
        }
        SubcomposeAsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            loading = {
                ProgressiveArtworkPlaceholder(
                    palette = fallbackItem.artPalette,
                    isWide = true,
                    modifier = Modifier.fillMaxSize()
                )
            },
            error = {
                CineLumeArtworkSurface(
                    item = fallbackItem,
                    preferBackdrop = true,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize()
                )
            }
        )
    } else {
        CineLumeArtworkSurface(
            item = fallbackItem,
            preferBackdrop = true,
            contentDescription = contentDescription,
            modifier = modifier
        )
    }
}

