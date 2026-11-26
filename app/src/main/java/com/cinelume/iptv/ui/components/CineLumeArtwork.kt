package com.cinelume.iptv.ui.components

import androidx.annotation.DrawableRes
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.ui.theme.LiveCrimson
import com.cinelume.iptv.ui.theme.LumeAmber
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
    alignment: Alignment? = null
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
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(remoteUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                alignment = remoteAlignment,
                modifier = modifier,
                loading = {
                    ProceduralCinemaArtwork(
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
