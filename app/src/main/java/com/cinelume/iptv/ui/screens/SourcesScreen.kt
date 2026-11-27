package com.cinelume.iptv.ui.screens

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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cinelume.iptv.R
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.data.remote.CredentialRedactor
import com.cinelume.iptv.domain.model.IptvSource
import com.cinelume.iptv.domain.model.SourceType
import com.cinelume.iptv.domain.model.SyncBannerState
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

private enum class AddSourceFormMode {
    NONE,
    M3U,
    XTREAM
}

@Composable
fun SourcesScreen(
    sources: List<IptvSource>,
    activeSourceId: String?,
    syncBanner: SyncBannerState,
    isTv: Boolean,
    onSelectSource: (String) -> Unit,
    onAddM3u: (name: String, url: String, inlineM3u: String, epgUrl: String) -> Unit,
    onAddXtream: (name: String, serverUrl: String, user: String, pass: String, epgUrl: String) -> Unit,
    onRefreshSource: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onUpdateAutoSync: (sourceId: String, enabled: Boolean, intervalHours: Int) -> Unit = { _, _, _ -> },
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var formMode by remember { mutableStateOf(AddSourceFormMode.NONE) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var inlineM3u by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val m3uErrorText = stringResource(R.string.sources_validation_error)
    val xtreamErrorText = stringResource(R.string.sources_xtream_validation_error)

    fun resetForm() {
        name = ""
        url = ""
        inlineM3u = ""
        username = ""
        password = ""
        epgUrl = ""
        validationError = null
        formMode = AddSourceFormMode.NONE
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = if (isTv) 48.dp else 18.dp, vertical = 16.dp)
            .testTag("sources_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sources_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sources_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.sources_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Add Source Action Buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = {
                    validationError = null
                    formMode = AddSourceFormMode.M3U
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = LumeAmber,
                    contentColor = OnLumeAmber
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sources_add_m3u_button")
            ) {
                Icon(imageVector = Icons.Rounded.PlaylistPlay, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.sources_add_m3u))
            }

            OutlinedButton(
                onClick = {
                    validationError = null
                    formMode = AddSourceFormMode.XTREAM
                },
                border = BorderStroke(1.dp, LumeAmber.copy(alpha = 0.7f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("sources_add_xtream_button")
            ) {
                Icon(imageVector = Icons.Rounded.Dns, contentDescription = null, tint = LumeAmber, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.sources_add_xtream), color = TextPrimary)
            }
        }

        if (syncBanner is SyncBannerState.Syncing || syncBanner is SyncBannerState.PreservedCache || syncBanner is SyncBannerState.Updated) {
            Spacer(modifier = Modifier.height(10.dp))
            val bannerText = when (syncBanner) {
                SyncBannerState.Syncing -> stringResource(R.string.sync_refreshing)
                is SyncBannerState.PreservedCache -> syncBanner.reason
                is SyncBannerState.Updated -> "${stringResource(R.string.sync_updated_now)} (${syncBanner.itemCount} títulos)"
                SyncBannerState.Idle -> ""
            }
            Text(
                text = bannerText,
                style = MaterialTheme.typography.bodySmall,
                color = if (syncBanner is SyncBannerState.PreservedCache) LumeAmber else LumeTeal,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CinemaSurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("sources_sync_status")
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (formMode != AddSourceFormMode.NONE) {
                item(key = "add_source_form") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CinemaSurface,
                        border = BorderStroke(1.dp, LumeAmber.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sources_form_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (formMode == AddSourceFormMode.M3U) R.string.sources_add_m3u
                                    else R.string.sources_add_xtream
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                color = LumeAmber
                            )

                            SourceTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = stringResource(R.string.sources_field_name),
                                testTag = "source_input_name"
                            )

                            if (formMode == AddSourceFormMode.M3U) {
                                SourceTextField(
                                    value = url,
                                    onValueChange = { url = it },
                                    label = stringResource(R.string.sources_field_m3u_url),
                                    testTag = "source_input_m3u_url"
                                )
                                SourceTextField(
                                    value = inlineM3u,
                                    onValueChange = { inlineM3u = it },
                                    label = stringResource(R.string.sources_field_m3u_inline),
                                    singleLine = false,
                                    testTag = "source_input_m3u_inline"
                                )
                            } else {
                                SourceTextField(
                                    value = url,
                                    onValueChange = { url = it },
                                    label = stringResource(R.string.sources_field_xtream_server),
                                    testTag = "source_input_xtream_server"
                                )
                                SourceTextField(
                                    value = username,
                                    onValueChange = { username = it },
                                    label = stringResource(R.string.sources_field_xtream_user),
                                    testTag = "source_input_xtream_user"
                                )
                                SourceTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = stringResource(R.string.sources_field_xtream_pass),
                                    isPassword = true,
                                    testTag = "source_input_xtream_pass"
                                )
                            }

                            SourceTextField(
                                value = epgUrl,
                                onValueChange = { epgUrl = it },
                                label = stringResource(R.string.sources_field_epg_url),
                                testTag = "source_input_epg_url"
                            )

                            validationError?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LiveCrimson,
                                    modifier = Modifier.testTag("source_form_error")
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        val epgEndpoint = CredentialRedactor.parseStreamEndpoint(epgUrl)
                                        val cleanEpg = epgUrl.trim().takeIf { CredentialRedactor.isValidHttpUrl(epgEndpoint.url) }.orEmpty()
                                        if (formMode == AddSourceFormMode.M3U) {
                                            val urlEndpoint = CredentialRedactor.parseStreamEndpoint(url)
                                            val hasValidUrl = CredentialRedactor.isValidHttpUrl(urlEndpoint.url)
                                            val hasInline = inlineM3u.contains("#EXTINF", ignoreCase = true)
                                            if (name.isBlank() || (!hasValidUrl && !hasInline)) {
                                                validationError = m3uErrorText
                                            } else {
                                                onAddM3u(name, url, inlineM3u, cleanEpg)
                                                resetForm()
                                            }
                                        } else {
                                            val normalizedServer = CredentialRedactor.normalizeServerBaseUrl(url)
                                            val embeddedCreds = CredentialRedactor.extractUserInfo(url)
                                            val effectiveUser = username.trim().ifBlank { embeddedCreds?.first.orEmpty() }
                                            val effectivePass = password.ifBlank { embeddedCreds?.second.orEmpty() }
                                            if (name.isBlank() || !CredentialRedactor.isValidHttpUrl(normalizedServer) ||
                                                effectiveUser.isBlank() || effectivePass.isBlank()
                                            ) {
                                                validationError = xtreamErrorText
                                            } else {
                                                onAddXtream(name, url, effectiveUser, effectivePass, cleanEpg)
                                                resetForm()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LumeAmber,
                                        contentColor = OnLumeAmber
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("source_save_button")
                                ) {
                                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = stringResource(R.string.sources_save_and_sync))
                                }

                                OutlinedButton(
                                    onClick = { resetForm() },
                                    border = BorderStroke(1.dp, CinemaOutline),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(text = stringResource(R.string.sources_cancel), color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            items(sources, key = { it.id }) { source ->
                val isActive = source.id == activeSourceId
                SourceItemCard(
                    source = source,
                    isActive = isActive,
                    onSelect = { onSelectSource(source.id) },
                    onRefresh = { onRefreshSource(source.id) },
                    onUpdateAutoSync = { enabled, intervalHours ->
                        onUpdateAutoSync(source.id, enabled, intervalHours)
                    },
                    onDelete = if (source.id != DefaultIds.DEMO_SOURCE_ID) {
                        { onDeleteSource(source.id) }
                    } else null
                )
            }
        }
    }
}

@Composable
private fun SourceItemCard(
    source: IptvSource,
    isActive: Boolean,
    onSelect: () -> Unit,
    onRefresh: () -> Unit,
    onUpdateAutoSync: (enabled: Boolean, intervalHours: Int) -> Unit,
    onDelete: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CinemaCardSurface,
        border = BorderStroke(
            width = if (isActive) 2.dp else 1.dp,
            color = if (isActive) LumeAmber else CinemaOutline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("source_card_${source.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    QualityBadge(label = source.type.name, highlighted = isActive)
                    if (isActive) {
                        QualityBadge(label = stringResource(R.string.sources_active_badge), highlighted = true)
                    }
                }
            }

            if (source.type != SourceType.DEMO && source.serverUrl.isNotBlank()) {
                // Only display sanitized host — never show credentials or query tokens
                Text(
                    text = CredentialRedactor.safeHostDisplay(source.serverUrl),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
            }

            if (source.lastSyncStatus.isNotBlank()) {
                Text(
                    text = source.lastSyncStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            if (source.type != SourceType.DEMO) {
                if (source.lastSyncMs > 0L) {
                    val formattedTime = remember(source.lastSyncMs) {
                        SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(source.lastSyncMs))
                    }
                    Text(
                        text = stringResource(R.string.sources_last_sync, formattedTime),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.sources_auto_sync),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    val intervalOptions = listOf(
                        0 to stringResource(R.string.sources_auto_sync_manual),
                        6 to stringResource(R.string.sources_auto_sync_6h),
                        12 to stringResource(R.string.sources_auto_sync_12h),
                        24 to stringResource(R.string.sources_auto_sync_24h)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(intervalOptions, key = { it.first }) { (hours, label) ->
                            val selected = if (hours == 0) {
                                !source.autoSyncEnabled
                            } else {
                                source.autoSyncEnabled && source.syncIntervalHours == hours
                            }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (hours == 0) {
                                        onUpdateAutoSync(false, source.syncIntervalHours)
                                    } else {
                                        onUpdateAutoSync(true, hours)
                                    }
                                },
                                label = { Text(text = label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = LumeAmber.copy(alpha = 0.22f),
                                    selectedLabelColor = LumeAmber,
                                    containerColor = CinemaSurfaceElevated,
                                    labelColor = TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = CinemaOutline,
                                    selectedBorderColor = LumeAmber
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag(
                                        if (hours == 0) "source_sync_manual_${source.id}"
                                        else "source_sync_interval_${source.id}_$hours"
                                    )
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isActive) {
                    Button(
                        onClick = onSelect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LumeAmber,
                            contentColor = OnLumeAmber
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("source_activate_${source.id}")
                    ) {
                        Icon(imageVector = Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.sources_use))
                    }
                }

                OutlinedButton(
                    onClick = onRefresh,
                    border = BorderStroke(1.dp, CinemaOutline),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("source_refresh_${source.id}")
                ) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, tint = LumeTeal, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_refresh_now), color = TextPrimary)
                }

                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("source_delete_${source.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.sources_delete),
                            tint = LiveCrimson
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    singleLine: Boolean = true,
    isPassword: Boolean = false,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 4,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        label = { Text(text = label, color = TextSecondary) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = LumeAmber,
            unfocusedBorderColor = CinemaOutline,
            focusedContainerColor = ObsidianBase,
            unfocusedContainerColor = ObsidianBase,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            cursorColor = LumeAmber
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}
