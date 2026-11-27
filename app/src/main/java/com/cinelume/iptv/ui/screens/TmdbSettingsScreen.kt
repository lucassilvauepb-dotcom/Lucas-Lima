package com.cinelume.iptv.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.TmdbCacheStats
import com.cinelume.iptv.domain.model.TmdbConnectionDiagnostic
import com.cinelume.iptv.domain.model.TmdbImageQuality
import com.cinelume.iptv.domain.model.TmdbSettings
import com.cinelume.iptv.ui.components.QualityBadge
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.CinemaSurface
import com.cinelume.iptv.ui.theme.CinemaSurfaceElevated
import com.cinelume.iptv.ui.theme.LiveCrimson
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.LumeTeal
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.TextMuted
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

@Composable
fun TmdbSettingsScreen(
    settings: TmdbSettings,
    cacheStats: TmdbCacheStats,
    diagnostic: TmdbConnectionDiagnostic?,
    isSyncing: Boolean,
    isTestingConnection: Boolean,
    statusMessage: String?,
    isTv: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onSaveCredential: (String) -> Unit,
    onClearCredential: () -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectQuality: (TmdbImageQuality) -> Unit,
    onSetLogosEnabled: (Boolean) -> Unit,
    onSetTrailersEnabled: (Boolean) -> Unit,
    onSetCastEnabled: (Boolean) -> Unit,
    onRefreshMetadata: () -> Unit,
    onClearTmdbCache: () -> Unit,
    onTestConnection: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var credentialInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    var setupLinkUnavailable by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .safeDrawingPadding()
            .imePadding()
            .testTag("tmdb_settings_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 44.dp else 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tmdb_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.tmdb_settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.tmdb_settings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = if (isTv) 44.dp else 16.dp,
                vertical = 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Enable / Disable TMDB
            item {
                TmdbToggleCard(
                    title = stringResource(R.string.tmdb_enable_title),
                    description = stringResource(R.string.tmdb_enable_desc),
                    checked = settings.tmdbEnabled,
                    testTag = "tmdb_enable_switch",
                    onCheckedChange = onSetEnabled
                )
            }

            // API Credential Configuration
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CinemaSurface)
                        .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = LumeAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.tmdb_credential_heading),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        QualityBadge(
                            label = if (settings.hasCredential) {
                                if (settings.hasPersonalCredential) "Pessoal" else "Integrada"
                            } else {
                                "Opcional"
                            },
                            highlighted = settings.hasCredential
                        )
                    }

                    Text(
                        text = if (settings.hasCredential) {
                            stringResource(
                                R.string.tmdb_credential_configured,
                                settings.credentialMaskedPreview.ifBlank { "••••" }
                            )
                        } else {
                            stringResource(R.string.tmdb_credential_not_configured)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (settings.hasCredential) LumeTeal else TextSecondary
                    )

                    Text(
                        text = stringResource(if (settings.hasBuiltInCredential) R.string.tmdb_native_ready else R.string.tmdb_native_setup),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (!settings.hasCredential) {
                        OutlinedButton(onClick = {
                            setupLinkUnavailable = runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.themoviedb.org/settings/api")))
                            }.isFailure
                        }) { Text(stringResource(R.string.tmdb_open_api_settings)) }
                        if (setupLinkUnavailable) {
                            Text(stringResource(R.string.tmdb_open_api_fallback), color = TextSecondary)
                        }
                    }

                    OutlinedTextField(
                        value = credentialInput,
                        onValueChange = { credentialInput = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text(text = stringResource(R.string.tmdb_credential_hint)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LumeAmber,
                            unfocusedBorderColor = CinemaOutline,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = CinemaSurfaceElevated,
                            unfocusedContainerColor = CinemaSurfaceElevated,
                            cursorColor = LumeAmber
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tmdb_credential_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (credentialInput.isNotBlank()) {
                                    onSaveCredential(credentialInput)
                                    credentialInput = ""
                                }
                            },
                            enabled = credentialInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LumeAmber,
                                contentColor = OnLumeAmber
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tmdb_credential_save_button")
                        ) {
                            Text(text = stringResource(R.string.tmdb_credential_save))
                        }

                        if (settings.hasPersonalCredential) {
                            OutlinedButton(
                                onClick = {
                                    credentialInput = ""
                                    onClearCredential()
                                },
                                border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tmdb_credential_clear_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.tmdb_credential_clear),
                                    color = LiveCrimson
                                )
                            }
                        }
                    }
                }
            }

            // Preferred Language & Image Quality
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CinemaSurface)
                        .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tmdb_language_heading),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    val languages = listOf(
                        "pt-BR" to "Português (BR)",
                        "en-US" to "English (US)",
                        "es-ES" to "Español"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(languages, key = { it.first }) { (code, label) ->
                            val selected = settings.preferredLanguage.equals(code, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectLanguage(code) },
                                label = { Text(text = label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = LumeAmber,
                                    selectedLabelColor = OnLumeAmber,
                                    containerColor = CinemaSurfaceElevated,
                                    labelColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tmdb_lang_${code.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.tmdb_quality_heading),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    val qualities = listOf(
                        TmdbImageQuality.ECONOMY to R.string.tmdb_quality_economy,
                        TmdbImageQuality.BALANCED to R.string.tmdb_quality_balanced,
                        TmdbImageQuality.HIGH to R.string.tmdb_quality_high
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(qualities, key = { it.first.name }) { (quality, labelRes) ->
                            val selected = settings.imageQuality == quality
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectQuality(quality) },
                                label = { Text(text = stringResource(labelRes)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = LumeTeal.copy(alpha = 0.24f),
                                    selectedLabelColor = LumeTeal,
                                    containerColor = CinemaSurfaceElevated,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = CinemaOutline,
                                    selectedBorderColor = LumeTeal
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tmdb_quality_${quality.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Feature toggles: Logos, Trailers, Cast
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TmdbToggleCard(
                        title = stringResource(R.string.tmdb_logos_title),
                        description = stringResource(R.string.tmdb_logos_desc),
                        checked = settings.logosEnabled,
                        testTag = "tmdb_logos_switch",
                        onCheckedChange = onSetLogosEnabled
                    )
                    TmdbToggleCard(
                        title = stringResource(R.string.tmdb_trailers_title),
                        description = stringResource(R.string.tmdb_trailers_desc),
                        checked = settings.trailersEnabled,
                        testTag = "tmdb_trailers_switch",
                        onCheckedChange = onSetTrailersEnabled
                    )
                    TmdbToggleCard(
                        title = stringResource(R.string.tmdb_cast_title),
                        description = stringResource(R.string.tmdb_cast_desc),
                        checked = settings.castEnabled,
                        testTag = "tmdb_cast_switch",
                        onCheckedChange = onSetCastEnabled
                    )
                }
            }

            // Cache Actions & Connection Diagnostics
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CinemaSurface)
                        .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.tmdb_actions_heading),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(
                                R.string.tmdb_cache_stats,
                                cacheStats.totalCachedEntries,
                                cacheStats.enrichedEntries
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            modifier = Modifier.testTag("tmdb_cache_stats_label")
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Button(
                                onClick = onRefreshMetadata,
                                enabled = !isSyncing,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LumeAmber,
                                    contentColor = OnLumeAmber
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tmdb_refresh_button")
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        color = OnLumeAmber,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.tmdb_refresh_metadata))
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = onTestConnection,
                                enabled = !isTestingConnection,
                                border = BorderStroke(1.dp, LumeTeal),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tmdb_test_connection_button")
                            ) {
                                if (isTestingConnection) {
                                    CircularProgressIndicator(
                                        color = LumeTeal,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.NetworkCheck,
                                        contentDescription = null,
                                        tint = LumeTeal,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.tmdb_test_connection),
                                    color = LumeTeal
                                )
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = onClearTmdbCache,
                                border = BorderStroke(1.dp, CinemaOutline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tmdb_clear_cache_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.tmdb_clear_cache),
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    if (diagnostic != null || !statusMessage.isNullOrBlank()) {
                        val isSuccess = diagnostic?.isSuccess == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CinemaCardSurface)
                                .border(
                                    1.dp,
                                    if (isSuccess) LumeTeal.copy(alpha = 0.6f) else LumeAmber.copy(alpha = 0.5f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(12.dp)
                                .testTag("tmdb_diagnostic_card"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (isSuccess) LumeTeal else LumeAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = diagnostic?.message ?: statusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            // Required TMDB API Attribution Notice
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaSurfaceElevated)
                        .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                        .testTag("tmdb_attribution_notice"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = LumeTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.tmdb_attribution_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TmdbToggleCard(
    title: String,
    description: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CinemaSurface)
            .border(1.dp, CinemaOutline, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnLumeAmber,
                checkedTrackColor = LumeAmber,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianBase
            )
        )
    }
}
