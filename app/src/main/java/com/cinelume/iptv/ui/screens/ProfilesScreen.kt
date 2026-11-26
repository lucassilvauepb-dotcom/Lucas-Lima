package com.cinelume.iptv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cinelume.iptv.R
import com.cinelume.iptv.data.DefaultIds
import com.cinelume.iptv.domain.model.UserProfile
import com.cinelume.iptv.ui.components.QualityBadge
import com.cinelume.iptv.ui.theme.CinemaCardSurface
import com.cinelume.iptv.ui.theme.CinemaOutline
import com.cinelume.iptv.ui.theme.CinemaSurface
import com.cinelume.iptv.ui.theme.LiveCrimson
import com.cinelume.iptv.ui.theme.LumeAmber
import com.cinelume.iptv.ui.theme.ObsidianBase
import com.cinelume.iptv.ui.theme.OnLumeAmber
import com.cinelume.iptv.ui.theme.TextPrimary
import com.cinelume.iptv.ui.theme.TextSecondary

@Composable
fun ProfilesScreen(
    profiles: List<UserProfile>,
    activeProfileId: String,
    isTv: Boolean,
    onSelectProfile: (String) -> Unit,
    onCreateProfile: (name: String, colorArgb: Long, isKids: Boolean) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var newName by remember { mutableStateOf("") }
    var isKids by remember { mutableStateOf(false) }
    val avatarColors = listOf(0xFFF5A623L, 0xFF2DD4BFL, 0xFF38BDF8L, 0xFFA78BFAL, 0xFFFB7185L)
    var selectedColor by remember { mutableLongStateOf(avatarColors[1]) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = if (isTv) 48.dp else 18.dp, vertical = 16.dp)
            .testTag("profiles_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("profiles_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.profiles_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.profiles_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(profiles, key = { it.id }) { profile ->
                val isActive = profile.id == activeProfileId
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CinemaCardSurface,
                    border = BorderStroke(
                        width = if (isActive) 2.dp else 1.dp,
                        color = if (isActive) LumeAmber else CinemaOutline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectProfile(profile.id) }
                        .testTag("profile_card_${profile.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(profile.avatarColorArgb)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = profile.name.take(1).uppercase(),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianBase
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                if (profile.isKids) {
                                    QualityBadge(label = stringResource(R.string.profiles_kids_badge))
                                }
                                if (isActive) {
                                    QualityBadge(
                                        label = stringResource(R.string.profiles_active_badge),
                                        highlighted = true
                                    )
                                }
                            }
                        }

                        if (profile.id != DefaultIds.DEFAULT_PROFILE_ID) {
                            IconButton(
                                onClick = { onDeleteProfile(profile.id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("profile_delete_${profile.id}")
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

            // Create New Profile Card
            item(key = "create_profile_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CinemaSurface,
                    border = BorderStroke(1.dp, CinemaOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.profiles_add),
                            style = MaterialTheme.typography.titleLarge,
                            color = LumeAmber
                        )

                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            singleLine = true,
                            label = { Text(text = stringResource(R.string.profiles_name_hint), color = TextSecondary) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = LumeAmber,
                                unfocusedBorderColor = CinemaOutline,
                                focusedContainerColor = ObsidianBase,
                                unfocusedContainerColor = ObsidianBase,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_name_input")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            avatarColors.forEach { colorHex ->
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorHex))
                                        .border(
                                            width = if (selectedColor == colorHex) 3.dp else 1.dp,
                                            color = if (selectedColor == colorHex) TextPrimary else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { selectedColor = colorHex }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.profiles_kids_toggle),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Switch(
                                checked = isKids,
                                onCheckedChange = { isKids = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = OnLumeAmber,
                                    checkedTrackColor = LumeAmber
                                ),
                                modifier = Modifier.testTag("profile_kids_switch")
                            )
                        }

                        Button(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    onCreateProfile(newName, selectedColor, isKids)
                                    newName = ""
                                    isKids = false
                                }
                            },
                            enabled = newName.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LumeAmber,
                                contentColor = OnLumeAmber
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("profile_create_button")
                        ) {
                            Icon(imageVector = Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.profiles_create))
                        }
                    }
                }
            }
        }
    }
}
