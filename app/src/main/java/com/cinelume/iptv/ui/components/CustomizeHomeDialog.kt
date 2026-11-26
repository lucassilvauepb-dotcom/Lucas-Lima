package com.cinelume.iptv.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cinelume.iptv.R
import com.cinelume.iptv.domain.model.CatalogSectionId
import com.cinelume.iptv.domain.model.SectionPreference
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.CinemaSurface
import com.cinelume.iptv.ui.theme.CinemaSurfaceElevated
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.TextMuted
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

@Composable
fun CustomizeHomeDialog(
    postersOnlyMode: Boolean,
    heroVideoPreviewEnabled: Boolean = false,
    sectionPreferences: List<SectionPreference>,
    onTogglePostersOnly: (Boolean) -> Unit,
    onToggleHeroVideoPreview: (Boolean) -> Unit = {},
    onToggleSectionVisibility: (CatalogSectionId) -> Unit,
    onMoveSection: (CatalogSectionId, Int) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val closeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { closeFocusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .testTag("customize_home_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = CinemaSurface,
            border = BorderStroke(1.dp, CinemaOutline)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.customize_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.customize_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .focusRequester(closeFocusRequester)
                            .testTag("customize_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = TextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Posters-only toggle row
                var postersFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaSurfaceElevated)
                        .border(
                            width = if (postersFocused) 2.dp else 1.dp,
                            color = if (postersFocused) LumeAmber else CinemaOutline,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.action_posters_only),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.customize_posters_only_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = postersOnlyMode,
                        onCheckedChange = onTogglePostersOnly,
                        modifier = Modifier
                            .onFocusChanged { postersFocused = it.isFocused }
                            .testTag("customize_posters_only_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = OnLumeAmber,
                            checkedTrackColor = LumeAmber,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = ObsidianBase
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Hero video preview toggle row (off by default)
                var heroPreviewFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaSurfaceElevated)
                        .border(
                            width = if (heroPreviewFocused) 2.dp else 1.dp,
                            color = if (heroPreviewFocused) LumeAmber else CinemaOutline,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.customize_hero_preview_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.customize_hero_preview_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = heroVideoPreviewEnabled,
                        onCheckedChange = onToggleHeroVideoPreview,
                        modifier = Modifier
                            .onFocusChanged { heroPreviewFocused = it.isFocused }
                            .testTag("customize_hero_preview_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = OnLumeAmber,
                            checkedTrackColor = LumeAmber,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = ObsidianBase
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = sectionPreferences,
                        key = { _, pref -> pref.id.name }
                    ) { index, pref ->
                        SectionPreferenceRow(
                            preference = pref,
                            canMoveUp = index > 0,
                            canMoveDown = index < sectionPreferences.lastIndex,
                            onToggleVisibility = { onToggleSectionVisibility(pref.id) },
                            onMoveUp = { onMoveSection(pref.id, -1) },
                            onMoveDown = { onMoveSection(pref.id, 1) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onResetDefaults,
                        border = BorderStroke(1.dp, CinemaOutline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("customize_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = TextSecondary
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        Text(
                            text = stringResource(R.string.action_reset_order),
                            color = TextSecondary
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LumeAmber,
                            contentColor = OnLumeAmber
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("customize_done_button")
                    ) {
                        Text(text = stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionPreferenceRow(
    preference: SectionPreference,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleVisibility: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaCardSurface.copy(alpha = if (preference.isVisible) 1f else 0.45f))
            .border(1.dp, CinemaOutline.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(preference.id.titleRes),
            style = MaterialTheme.typography.titleSmall,
            color = if (preference.isVisible) TextPrimary else TextMuted,
            modifier = Modifier.weight(1f)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("section_up_${preference.id.name.lowercase()}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = stringResource(R.string.customize_move_up),
                    tint = if (canMoveUp) TextPrimary else TextMuted.copy(alpha = 0.35f)
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("section_down_${preference.id.name.lowercase()}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = stringResource(R.string.customize_move_down),
                    tint = if (canMoveDown) TextPrimary else TextMuted.copy(alpha = 0.35f)
                )
            }
            IconButton(
                onClick = onToggleVisibility,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("section_toggle_${preference.id.name.lowercase()}")
            ) {
                Icon(
                    imageVector = if (preference.isVisible) {
                        Icons.Rounded.Visibility
                    } else {
                        Icons.Rounded.VisibilityOff
                    },
                    contentDescription = stringResource(R.string.customize_toggle_visibility),
                    tint = if (preference.isVisible) LumeAmber else TextMuted
                )
            }
        }
    }
}
