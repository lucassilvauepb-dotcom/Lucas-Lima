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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.ArtPalette
import com.cinelume.iptv.domain.model.MediaItem
import com.cinelume.iptv.ui.theme.CinemaCardSurface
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
    showDemoBadge: Boolean = true
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_cinelume_icon),
            contentDescription = stringResource(R.string.cd_brand_logo),
            modifier = Modifier
                .size(iconSize)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, LumeAmber.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.brand_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(LumeAmber)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.brand_tag),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = OnLumeAmber
                )
            }
            if (showDemoBadge) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(LumeTeal.copy(alpha = 0.16f))
                        .border(1.dp, LumeTeal.copy(alpha = 0.4f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.demo_mode_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = LumeTeal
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
    modifier: Modifier = Modifier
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

    when {
        !remoteUrl.isNullOrBlank() -> {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(remoteUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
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
                        Image(
                            painter = painterResource(id = resId),
                            contentDescription = contentDescription,
                            contentScale = ContentScale.Crop,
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
            Image(
                painter = painterResource(id = resId),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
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
                x = if (seed % 2 == 0) w * 0.72f else w * 0.28f,
                y = if (isWide) h * 0.34f else h * 0.30f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = 0.42f),
                        palette.primary.copy(alpha = 0.18f),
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
                        palette.accent.copy(alpha = 0.16f),
                        Color.Transparent
                    )
                )
            )

            // Crisp architectural horizon / lens arcs
            drawCircle(
                color = palette.accent.copy(alpha = 0.22f),
                radius = minOf(w, h) * 0.34f,
                center = glowCenter,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = TextPrimary.copy(alpha = 0.08f),
                radius = minOf(w, h) * 0.54f,
                center = glowCenter,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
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
                if (highlighted) LumeAmber.copy(alpha = 0.18f)
                else CinemaCardSurface.copy(alpha = 0.88f)
            )
            .border(
                width = 1.dp,
                color = if (highlighted) LumeAmber.copy(alpha = 0.65f)
                else TextPrimary.copy(alpha = 0.22f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) LumeAmber else TextPrimary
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
            color = TextPrimary
        )
    }
}
