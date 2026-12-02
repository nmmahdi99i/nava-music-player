package com.nava.music.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.AudioFolder
import com.nava.music.domain.model.FolderFilterMode
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.ThemeMode
import com.nava.music.ui.components.EqualizerSheet
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.navaGlassCard
import com.nava.music.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SHORT_DURATION_PRESETS = listOf(0, 15, 30, 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allDeviceFolders by viewModel.allDeviceFolders.collectAsStateWithLifecycle()
    val eqState by viewModel.equalizerState.collectAsStateWithLifecycle()

    var showEqualizerSheet by remember { mutableStateOf(false) }

    var isCustomDurationSelected by remember {
        mutableStateOf(settings.minDurationSeconds !in SHORT_DURATION_PRESETS)
    }
    var customDurationText by remember {
        mutableStateOf(
            if (settings.minDurationSeconds !in SHORT_DURATION_PRESETS) {
                settings.minDurationSeconds.toString()
            } else {
                ""
            }
        )
    }

    LaunchedEffect(settings.minDurationSeconds) {
        if (settings.minDurationSeconds !in SHORT_DURATION_PRESETS) {
            isCustomDurationSelected = true
            customDurationText = settings.minDurationSeconds.toString()
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(strings.settings, style = MaterialTheme.typography.headlineMedium) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.back
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // ۱. ظاهر و زبان
            item(key = "section_appearance") {
                SettingsSectionCard(title = strings.settingsAppearance) {
                    Text(
                        text = strings.themeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val themeOptions = listOf(
                            ThemeMode.DARK to strings.themeDark,
                            ThemeMode.AMOLED to strings.themeAmoled,
                            ThemeMode.LIGHT to strings.themeLight,
                            ThemeMode.SYSTEM to strings.themeSystem
                        )
                        themeOptions.forEach { (mode, label) ->
                            val selected = settings.themeMode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(label) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 14.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Text(
                        text = strings.languageTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val languages = listOf(
                            AppLanguage.EN to strings.languageEnglish,
                            AppLanguage.FA to strings.languagePersian
                        )
                        languages.forEach { (lang, label) ->
                            SelectableChoiceCard(
                                label = label,
                                selected = settings.language == lang,
                                onClick = { viewModel.setLanguage(lang) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // ۲. صدا، اکولایزر و رانندگی (بلوتوث)
            item(key = "section_audio_drive") {
                SettingsSectionCard(title = strings.settingsAudioDrive) {
                    BackupActionRow(
                        title = strings.openEqualizerTitle,
                        subtitle = strings.openEqualizerSubtitle,
                        icon = Icons.Rounded.Equalizer,
                        onClick = { showEqualizerSheet = true }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.setAutoPlayOnBluetooth(!settings.autoPlayOnBluetooth) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BluetoothAudio,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.bluetoothAutoPlayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = strings.bluetoothAutoPlaySubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.autoPlayOnBluetooth,
                            onCheckedChange = { viewModel.setAutoPlayOnBluetooth(it) }
                        )
                    }
                }
            }

            // ۳. پخش هوشمند جستجو
            item(key = "section_search_playback") {
                SettingsSectionCard(title = strings.settingsSearchPlayback) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.searchBehaviorTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = strings.searchBehaviorSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.searchPlaybackEnabled,
                            onCheckedChange = { viewModel.setSearchPlaybackEnabled(it) }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val searchModes = listOf(
                        SearchPlaybackMode.REPEAT_TRACK to strings.searchBehaviorRepeat,
                        SearchPlaybackMode.STOP_AFTER_TRACK to strings.searchBehaviorStop,
                        SearchPlaybackMode.NORMAL to strings.searchBehaviorNormal
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (settings.searchPlaybackEnabled) 1f else 0.45f)
                    ) {
                        searchModes.forEach { (mode, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = settings.searchPlaybackEnabled) {
                                        viewModel.setSearchPlaybackMode(mode)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.searchPlaybackMode == mode,
                                    onClick = { viewModel.setSearchPlaybackMode(mode) },
                                    enabled = settings.searchPlaybackEnabled
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // ۴. فیلتر فایل‌های کوتاه
            item(key = "section_short_files") {
                SettingsSectionCard(title = strings.settingsLibraryFilters) {
                    Text(
                        text = strings.shortFilesTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SHORT_DURATION_PRESETS.forEach { seconds ->
                            val selected = !isCustomDurationSelected && settings.minDurationSeconds == seconds
                            val label = if (seconds == 0) strings.shortFilesOff else strings.shortFilesSeconds(seconds)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    isCustomDurationSelected = false
                                    viewModel.setMinDurationSeconds(seconds)
                                },
                                label = { Text(label) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                        }

                        FilterChip(
                            selected = isCustomDurationSelected,
                            onClick = {
                                isCustomDurationSelected = true
                                if (customDurationText.isBlank()) {
                                    customDurationText = settings.minDurationSeconds.toString()
                                }
                            },
                            label = { Text(strings.shortFilesCustom) },
                            leadingIcon = if (isCustomDurationSelected) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }

                    if (isCustomDurationSelected) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = customDurationText,
                                onValueChange = { input ->
                                    customDurationText = input.filter { it.isDigit() }.take(5)
                                },
                                label = { Text(strings.customSecondsHint) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val parsed = customDurationText.toIntOrNull() ?: 0
                                    viewModel.setMinDurationSeconds(parsed.coerceAtLeast(0))
                                },
                                enabled = customDurationText.isNotBlank(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(strings.confirm)
                            }
                        }
                    }
                }
            }

            // ۵. مدیریت پوشه‌ها
            item(key = "section_folder_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navaGlassCard(shape = RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = strings.folderFilterTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.folderFilterSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val nextMode = if (settings.folderFilterMode == FolderFilterMode.BLACKLIST) {
                                    FolderFilterMode.WHITELIST
                                } else {
                                    FolderFilterMode.BLACKLIST
                                }
                                viewModel.setFolderFilterMode(nextMode)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (settings.folderFilterMode == FolderFilterMode.BLACKLIST) {
                                    strings.folderModeBlacklist
                                } else {
                                    strings.folderModeWhitelist
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = strings.folderFilterCountSummary(settings.selectedFolderPaths.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.folderFilterMode == FolderFilterMode.WHITELIST,
                            onCheckedChange = { isWhitelist ->
                                viewModel.setFolderFilterMode(
                                    if (isWhitelist) FolderFilterMode.WHITELIST else FolderFilterMode.BLACKLIST
                                )
                            }
                        )
                    }

                    if (settings.selectedFolderPaths.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { viewModel.clearSelectedFolders() }) {
                                Text(strings.clearFolderSelection)
                            }
                        }
                    }
                }
            }

            if (allDeviceFolders.isEmpty()) {
                item(key = "folders_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navaGlassCard(shape = RoundedCornerShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Text(
                            text = strings.noFoldersFound,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(
                    items = allDeviceFolders,
                    key = { "filter_folder_${it.relativePath.ifBlank { it.bucketId }}" }
                ) { folder ->
                    FolderFilterItemRow(
                        folder = folder,
                        onToggle = { viewModel.toggleFolderPath(folder.relativePath) }
                    )
                }
            }

            // ۶. بکاپ و بازیابی
            item(key = "section_backup") {
                SettingsSectionCard(title = strings.settingsBackup) {
                    BackupActionRow(
                        title = strings.exportBackupTitle,
                        subtitle = strings.exportBackupSubtitle,
                        icon = Icons.Rounded.CloudUpload,
                        onClick = {
                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            exportBackupLauncher.launch("nava_backup_$timestamp.json")
                        }
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    BackupActionRow(
                        title = strings.importBackupTitle,
                        subtitle = strings.importBackupSubtitle,
                        icon = Icons.Rounded.CloudDownload,
                        onClick = {
                            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }
                    )
                }
            }

            item(key = "settings_bottom_spacer") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showEqualizerSheet) {
        EqualizerSheet(
            eqState = eqState,
            onToggleEnabled = { viewModel.setEqEnabled(it) },
            onSelectPreset = { viewModel.applyEqPreset(it) },
            onBandLevelChange = { idx, level -> viewModel.setEqBandLevel(idx, level) },
            onBassBoostChange = { viewModel.setBassBoost(it) },
            onDismiss = { showEqualizerSheet = false }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navaGlassCard(shape = RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SelectableChoiceCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun FolderFilterItemRow(
    folder: AudioFolder,
    onToggle: () -> Unit
) {
    val strings = LocalStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navaGlassCard(shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bidiSafeText(folder.displayName),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${bidiSafeText(folder.relativePath.trimEnd('/').ifBlank { strings.internalStorage })} • ${strings.tracksCount(folder.trackCount)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Checkbox(
            checked = folder.isSelectedInFilter,
            onCheckedChange = { onToggle() }
        )
    }
}

@Composable
private fun BackupActionRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier.size(42.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
