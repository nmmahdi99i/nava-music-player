package com.nava.music.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.music.domain.model.AppLanguage
import com.nava.music.domain.model.AudioFolder
import com.nava.music.domain.model.EqualizerUiState
import com.nava.music.domain.model.FolderFilterMode
import com.nava.music.domain.model.SearchPlaybackMode
import com.nava.music.domain.model.ThemeMode
import com.nava.music.ui.theme.LocalStrings
import com.nava.music.ui.theme.bidiSafeText
import com.nava.music.ui.theme.navaGlassCard
import com.nava.music.ui.viewmodel.MainViewModel
import java.util.Locale
import kotlin.math.roundToInt

private fun isBatteryUnrestricted(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openBatteryUnrestrictedSettings(context: Context) {
    try {
        val appInfoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(appInfoIntent)
    } catch (_: Throwable) {
        try {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Throwable) {
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allDeviceFolders by viewModel.allDeviceFolders.collectAsStateWithLifecycle()
    val eqState by viewModel.equalizerState.collectAsStateWithLifecycle()

    var showFolderFilterDialog by remember { mutableStateOf(false) }
    var showCustomDurationDialog by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var batteryUnrestricted by remember { mutableStateOf(isBatteryUnrestricted(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryUnrestricted = isBatteryUnrestricted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
            title = {
                Text(
                    text = strings.settings,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.back,
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ==================== Appearance & Language ====================
            SettingsSectionHeader(title = strings.settingsAppearance)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.themeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val themes = listOf(
                        Triple(ThemeMode.DARK, strings.themeDark, Color(0xFFA78BFA)),
                        Triple(ThemeMode.AMOLED, strings.themeAmoled, Color(0xFF000000)),
                        Triple(ThemeMode.LIGHT, strings.themeLight, Color(0xFFE2E8F5)),
                        Triple(ThemeMode.SYSTEM, strings.themeSystem, Color(0xFF64748B)),
                        Triple(ThemeMode.OCEAN, strings.themeOcean, Color(0xFF38BDF8)),
                        Triple(ThemeMode.EMERALD, strings.themeEmerald, Color(0xFF34D399)),
                        Triple(ThemeMode.CRIMSON, strings.themeCrimson, Color(0xFFFB7185)),
                        Triple(ThemeMode.ROSE, strings.themeRose, Color(0xFFF472B6)),
                        Triple(ThemeMode.AMBER, strings.themeAmber, Color(0xFFFBBF24))
                    )
                    themes.forEach { (mode, label, swatch) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = 0.8.dp,
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                                            shape = CircleShape
                                        )
                                )
                            },
                            label = { Text(label) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                Text(
                    text = strings.languageTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.FA,
                        onClick = { viewModel.setLanguage(AppLanguage.FA) },
                        label = { Text(strings.languagePersian) }
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.EN,
                        onClick = { viewModel.setLanguage(AppLanguage.EN) },
                        label = { Text(strings.languageEnglish) }
                    )
                }
            }

            // ==================== Audio, Driving & Background ====================
            SettingsSectionHeader(title = strings.settingsAudioDrive)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(vertical = 6.dp)
            ) {
                SettingsActionRow(
                    icon = Icons.Rounded.Equalizer,
                    title = strings.openEqualizerTitle,
                    subtitle = strings.openEqualizerSubtitle,
                    onClick = { showEqualizerSheet = true }
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.setAutoPlayOnBluetooth(!settings.autoPlayOnBluetooth) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothAudio,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.bluetoothAutoPlayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.bluetoothAutoPlaySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = settings.autoPlayOnBluetooth,
                        onCheckedChange = { viewModel.setAutoPlayOnBluetooth(it) }
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openBatteryUnrestrictedSettings(context) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (batteryUnrestricted) Icons.Rounded.CheckCircle else Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (batteryUnrestricted) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.unrestrictedBackgroundTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.unrestrictedBackgroundSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (batteryUnrestricted) {
                            Color(0xFF10B981).copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        }
                    ) {
                        Text(
                            text = if (batteryUnrestricted) {
                                strings.unrestrictedBackgroundActive
                            } else {
                                strings.unrestrictedBackgroundAction
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (batteryUnrestricted) {
                                Color(0xFF10B981)
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // ==================== Smart Search Playback ====================
            SettingsSectionHeader(title = strings.settingsSearchPlayback)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                        Text(
                            text = strings.searchBehaviorSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = settings.searchPlaybackEnabled,
                        onCheckedChange = { viewModel.setSearchPlaybackEnabled(it) }
                    )
                }

                if (settings.searchPlaybackEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    val searchModes = listOf(
                        SearchPlaybackMode.REPEAT_TRACK to strings.searchBehaviorRepeat,
                        SearchPlaybackMode.STOP_AFTER_TRACK to strings.searchBehaviorStop,
                        SearchPlaybackMode.NORMAL to strings.searchBehaviorNormal
                    )
                    searchModes.forEach { (mode, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.setSearchPlaybackMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.searchPlaybackMode == mode,
                                onClick = { viewModel.setSearchPlaybackMode(mode) }
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // ==================== Library Filters ====================
            SettingsSectionHeader(title = strings.settingsLibraryFilters)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showFolderFilterDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.folderFilterTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (settings.selectedFolderPaths.isEmpty()) {
                                strings.folderFilterSubtitle
                            } else {
                                strings.folderFilterCountSummary(settings.selectedFolderPaths.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Text(
                    text = strings.shortFilesTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val presetDurations = listOf(0, 15, 30, 60)
                val isCustomDuration = settings.minDurationSeconds !in presetDurations

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = settings.minDurationSeconds == 0,
                        onClick = { viewModel.setMinDurationSeconds(0) },
                        label = { Text(strings.shortFilesOff) }
                    )
                    listOf(15, 30, 60).forEach { sec ->
                        FilterChip(
                            selected = settings.minDurationSeconds == sec,
                            onClick = { viewModel.setMinDurationSeconds(sec) },
                            label = { Text(strings.shortFilesSeconds(sec)) }
                        )
                    }
                    FilterChip(
                        selected = isCustomDuration,
                        onClick = { showCustomDurationDialog = true },
                        label = {
                            Text(
                                if (isCustomDuration) {
                                    "${strings.shortFilesCustom} (${settings.minDurationSeconds}s)"
                                } else {
                                    strings.shortFilesCustom
                                }
                            )
                        }
                    )
                }
            }

            // ==================== Backup & Restore ====================
            SettingsSectionHeader(title = strings.settingsBackup)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(vertical = 6.dp)
            ) {
                SettingsActionRow(
                    icon = Icons.Rounded.Upload,
                    title = strings.exportBackupTitle,
                    subtitle = strings.exportBackupSubtitle,
                    onClick = {
                        exportBackupLauncher.launch("nava_backup_${System.currentTimeMillis()}.json")
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
                SettingsActionRow(
                    icon = Icons.Rounded.Download,
                    title = strings.importBackupTitle,
                    subtitle = strings.importBackupSubtitle,
                    onClick = {
                        importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                    }
                )
            }

            // ==================== App Guide ====================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navaGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(vertical = 6.dp)
            ) {
                SettingsActionRow(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    title = strings.openAppGuideTitle,
                    subtitle = strings.openAppGuideSubtitle,
                    onClick = { viewModel.openAppGuide() }
                )
            }
        }
    }

    if (showFolderFilterDialog) {
        FolderFilterDialog(
            folders = allDeviceFolders,
            mode = settings.folderFilterMode,
            onModeChange = { viewModel.setFolderFilterMode(it) },
            onToggleFolder = { viewModel.toggleFolderPath(it) },
            onClearAll = { viewModel.clearSelectedFolders() },
            onDismiss = { showFolderFilterDialog = false }
        )
    }

    if (showCustomDurationDialog) {
        CustomDurationDialog(
            currentSeconds = settings.minDurationSeconds,
            onDismiss = { showCustomDurationDialog = false },
            onConfirm = { sec ->
                viewModel.setMinDurationSeconds(sec)
                showCustomDurationDialog = false
            }
        )
    }

    if (showEqualizerSheet) {
        SettingsEqualizerBottomSheet(
            eqState = eqState,
            onToggleEnabled = { viewModel.setEqEnabled(it) },
            onSelectPreset = { viewModel.applyEqPreset(it) },
            onBandChange = { idx, level -> viewModel.setEqBandLevel(idx, level) },
            onBassBoostChange = { viewModel.setBassBoost(it) },
            onDismiss = { showEqualizerSheet = false }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FolderFilterDialog(
    folders: List<AudioFolder>,
    mode: FolderFilterMode,
    onModeChange: (FolderFilterMode) -> Unit,
    onToggleFolder: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.folderFilterTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == FolderFilterMode.BLACKLIST,
                        onClick = { onModeChange(FolderFilterMode.BLACKLIST) },
                        label = { Text(strings.folderModeBlacklist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = mode == FolderFilterMode.WHITELIST,
                        onClick = { onModeChange(FolderFilterMode.WHITELIST) },
                        label = { Text(strings.folderModeWhitelist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (folders.isEmpty()) {
                    Text(
                        text = strings.noFoldersFound,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(folders, key = { it.relativePath }) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onToggleFolder(folder.relativePath) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = folder.isSelectedInFilter,
                                    onCheckedChange = { onToggleFolder(folder.relativePath) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bidiSafeText(folder.displayName),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bidiSafeText(folder.relativePath.ifBlank { strings.internalStorage })} • ${strings.tracksCount(folder.trackCount)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onClearAll) {
                Text(strings.clearFolderSelection)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.close)
            }
        }
    )
}

@Composable
private fun CustomDurationDialog(
    currentSeconds: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val strings = LocalStrings.current
    var text by remember(currentSeconds) { mutableStateOf(currentSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.shortFilesTitle) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter { it.isDigit() }.take(4) },
                label = { Text(strings.customSecondsHint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.toIntOrNull() ?: 0) }) {
                Text(strings.save)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsEqualizerBottomSheet(
    eqState: EqualizerUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.equalizer,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.equalizerEnable,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = eqState.isEnabled,
                        onCheckedChange = onToggleEnabled
                    )
                }
            }

            if (!eqState.isSupported) {
                Text(
                    text = strings.equalizerNotSupported,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val presetNames = strings.eqPresetNames()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetNames.forEachIndexed { idx, name ->
                        FilterChip(
                            selected = eqState.isEnabled && eqState.selectedPresetIndex == idx,
                            onClick = { onSelectPreset(idx) },
                            label = { Text(name) }
                        )
                    }
                    if (eqState.isEnabled && eqState.selectedPresetIndex >= presetNames.size) {
                        FilterChip(
                            selected = true,
                            onClick = {},
                            label = { Text(strings.eqPresetCustom) }
                        )
                    }
                }

                eqState.bands.forEach { band ->
                    val freqLabel = if (band.centerFreqHz >= 1000) {
                        "${band.centerFreqHz / 1000} kHz"
                    } else {
                        "${band.centerFreqHz} Hz"
                    }
                    val dbLabel = String.format(Locale.US, "%+.1f dB", band.levelMb / 100f)

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = freqLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = dbLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = band.levelMb.toFloat(),
                            onValueChange = { onBandChange(band.index, it.roundToInt()) },
                            valueRange = eqState.minLevelMb.toFloat()..eqState.maxLevelMb.toFloat(),
                            enabled = eqState.isEnabled
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = strings.bassBoost,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${(eqState.bassBoostStrength / 10)}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = eqState.bassBoostStrength.toFloat(),
                        onValueChange = { onBassBoostChange(it.roundToInt()) },
                        valueRange = 0f..1000f,
                        enabled = eqState.isEnabled
                    )
                }
            }
        }
    }
}
