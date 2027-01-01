package com.ferlagod.musika.ui.settings

import com.ferlagod.musika.data.backup.AutoBackup
import com.ferlagod.musika.data.backup.AutoBackupError
import com.ferlagod.musika.data.backup.AutoBackupFrequency
import com.ferlagod.musika.data.backup.AutoBackupState
import com.ferlagod.musika.domain.backup.AutoBackupFiles
import android.text.format.DateUtils
import androidx.compose.material.icons.filled.Schedule
import android.content.Intent
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Download
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.BuildConfig
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.AppSettings
import com.ferlagod.musika.domain.model.DislikeAction
import com.ferlagod.musika.domain.model.LibraryFilter
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.SwipeRight
import androidx.compose.material.icons.filled.Timer
import com.ferlagod.musika.domain.model.ThemeMode
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.repository.BackupRepository
import com.ferlagod.musika.domain.backup.RestoreReport
import com.ferlagod.musika.data.lyrics.BulkLyricsDownloader
import com.ferlagod.musika.domain.lyrics.BulkLyricsState
import com.ferlagod.musika.domain.tags.BulkTagsProgress
import com.ferlagod.musika.domain.tags.BulkTagsState
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.ui.graphics.vector.ImageVector
import com.ferlagod.musika.data.tags.BulkTagsDownloader
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.LinearProgressIndicator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.common.rememberFolderPicker
import com.ferlagod.musika.ui.library.BackTopBar
import com.ferlagod.musika.ui.library.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val library: LibraryRepository,
    private val messages: UiMessages,
    private val backup: BackupRepository,
    private val autoBackup: AutoBackup,
    private val bulkLyrics: BulkLyricsDownloader,
    private val bulkTags: BulkTagsDownloader,
    private val lyrics: com.ferlagod.musika.domain.repository.LyricsRepository,
    private val damagedScanner: com.ferlagod.musika.data.library.DamagedFileScanner,
) : ViewModel() {
    val bulkTagsState: StateFlow<BulkTagsState> =
        bulkTags.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BulkTagsState.Idle)
    val bulkTagsNotFoundCount: StateFlow<Int> = bulkTags.notFoundCount
    val damagedCount: StateFlow<Int> = com.ferlagod.musika.ui.damaged.damagedTracks(library, bulkTags, damagedScanner)
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun startBulkTags() = bulkTags.start()
    fun retryNotFoundBulkTags() = bulkTags.retryNotFound()
    fun stopBulkTags() = bulkTags.cancel()
    fun fixGenreCodes() = bulkTags.fixGenreCodes()

    /** Elige la carpeta de música y, en cuanto está guardada, empieza a completar etiquetas. */
    fun setFolderAndStartBulkTags(uri: String) = viewModelScope.launch {
        settingsRepository.setLyricsTreeUri(uri)
        bulkTags.start()
        moveCachedLyrics()
    }

    fun setFolderAndRetryNotFoundBulkTags(uri: String) = viewModelScope.launch {
        settingsRepository.setLyricsTreeUri(uri)
        bulkTags.retryNotFound()
        moveCachedLyrics()
    }

    fun setFolderAndFixGenreCodes(uri: String) = viewModelScope.launch {
        settingsRepository.setLyricsTreeUri(uri)
        bulkTags.fixGenreCodes()
        moveCachedLyrics()
    }

    /** Las letras que se guardaron dentro de la app pasan a `.lrc` en la carpeta recién elegida. */
    private suspend fun moveCachedLyrics() {
        val moved = lyrics.moveCachedToFiles(library.getAllTracks())
        if (moved > 0) messages.post(R.string.msg_lyrics_moved, moved)
    }

    val bulkLyricsState: StateFlow<BulkLyricsState> =
        bulkLyrics.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BulkLyricsState.Idle)

    fun startBulkLyrics() = bulkLyrics.start()
    fun stopBulkLyrics() = bulkLyrics.cancel()

    val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    fun setDynamic(enabled: Boolean) = viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    fun setPureBlack(enabled: Boolean) = viewModelScope.launch { settingsRepository.setPureBlack(enabled) }
    fun setArtworkAccent(enabled: Boolean) = viewModelScope.launch { settingsRepository.setArtworkAccent(enabled) }
    fun setLyricsFolder(uri: String?) = viewModelScope.launch {
        settingsRepository.setLyricsTreeUri(uri)
        if (uri != null) moveCachedLyrics()
    }
    fun setLastFmKey(key: String?) = viewModelScope.launch { settingsRepository.setLastFmApiKey(key) }
    fun setSwipeToQueue(enabled: Boolean) = viewModelScope.launch { settingsRepository.setSwipeToQueue(enabled) }
    fun setDislikeAction(action: DislikeAction) = viewModelScope.launch { settingsRepository.setDislikeAction(action) }
    fun setOnlyMusicFolder(onlyMusic: Boolean) = viewModelScope.launch { settingsRepository.setOnlyMusicFolder(onlyMusic) }
    fun setOnlineArtistPhotos(enabled: Boolean) = viewModelScope.launch { settingsRepository.setOnlineArtistPhotos(enabled) }
    fun setMinDuration(seconds: Int) = viewModelScope.launch { settingsRepository.setMinTrackDuration(seconds) }

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()
    private val _restoreReport = MutableStateFlow<RestoreReport?>(null)
    /** Resumen de la última restauración, para el diálogo final. */
    val restoreReport: StateFlow<RestoreReport?> = _restoreReport.asStateFlow()

    fun exportBackup(uri: String) = viewModelScope.launch {
        _backupBusy.value = true
        backup.export(uri)
            .onSuccess { messages.post(R.string.msg_backup_exported, it.playlists, it.favorites, it.history) }
            .onFailure { messages.post(R.string.msg_backup_failed) }
        _backupBusy.value = false
    }

    fun restoreBackup(uri: String) = viewModelScope.launch {
        _backupBusy.value = true
        backup.restore(uri)
            .onSuccess { _restoreReport.value = it }
            .onFailure { messages.post(R.string.msg_backup_invalid) }
        _backupBusy.value = false
    }

    val autoBackupState: StateFlow<AutoBackupState> =
        autoBackup.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AutoBackupState())

    fun setAutoBackup(frequency: AutoBackupFrequency, folderUri: String?) = viewModelScope.launch {
        autoBackup.configure(frequency, folderUri)
    }

    fun dismissRestoreReport() {
        _restoreReport.value = null
    }

    fun rescan() = viewModelScope.launch {
        library.refresh()
        val count = library.getAllTracks().size
        messages.post(R.string.msg_rescan_done, count)
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenDamagedFiles: () -> Unit,
    onOpenExcludedFolders: () -> Unit,
    onOpenStats: () -> Unit,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val backupBusy by vm.backupBusy.collectAsStateWithLifecycle()
    val bulkLyricsState by vm.bulkLyricsState.collectAsStateWithLifecycle()
    var confirmBulkLyrics by rememberSaveable { mutableStateOf(false) }
    val bulkTagsState by vm.bulkTagsState.collectAsStateWithLifecycle()
    val bulkTagsNotFoundCount by vm.bulkTagsNotFoundCount.collectAsStateWithLifecycle()
    val damagedCount by vm.damagedCount.collectAsStateWithLifecycle()
    var confirmBulkTags by rememberSaveable { mutableStateOf(false) }
    var pendingTagsAction by remember { mutableStateOf(TagsAction.START) }
    val restoreReport by vm.restoreReport.collectAsStateWithLifecycle()
    var confirmRestoreUri by rememberSaveable { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.exportBackup(it.toString()) }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { confirmRestoreUri = it.toString() }
    }
    val context = LocalContext.current
    val pickFolder = rememberFolderPicker { vm.setLyricsFolder(it) }
    val pickFolderForTags = rememberFolderPicker { uri ->
        when (pendingTagsAction) {
            TagsAction.START -> vm.setFolderAndStartBulkTags(uri)
            TagsAction.RETRY_NOT_FOUND -> vm.setFolderAndRetryNotFoundBulkTags(uri)
            TagsAction.FIX_GENRES -> vm.setFolderAndFixGenreCodes(uri)
        }
        pendingTagsAction = TagsAction.START
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(stringResource(R.string.settings_title), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsCard(stringResource(R.string.settings_appearance)) {
                val modes = listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.LIGHT to R.string.theme_light,
                    ThemeMode.DARK to R.string.theme_dark,
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    modes.forEachIndexed { i, (mode, label) ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { vm.setTheme(mode) },
                            shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                        ) { Text(stringResource(label)) }
                    }
                }
                val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                    supportingContent = {
                        Text(stringResource(if (dynamicAvailable) R.string.settings_dynamic_color_desc else R.string.settings_dynamic_color_unavailable))
                    },
                    trailingContent = {
                        Switch(checked = settings.dynamicColor && dynamicAvailable, onCheckedChange = vm::setDynamic, enabled = dynamicAvailable)
                    },
                    colors = transparentItemColors(),
                )
                val canBeDark = settings.themeMode != ThemeMode.LIGHT
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_pure_black)) },
                    supportingContent = { Text(stringResource(R.string.settings_pure_black_desc)) },
                    trailingContent = {
                        Switch(checked = settings.pureBlack && canBeDark, onCheckedChange = vm::setPureBlack, enabled = canBeDark)
                    },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_artwork_accent)) },
                    supportingContent = { Text(stringResource(R.string.settings_artwork_accent_desc)) },
                    trailingContent = { Switch(checked = settings.artworkAccent, onCheckedChange = vm::setArtworkAccent) },
                    colors = transparentItemColors(),
                )
            }

            SettingsCard(stringResource(R.string.settings_gestures)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_swipe_to_queue)) },
                    supportingContent = { Text(stringResource(R.string.settings_swipe_to_queue_desc)) },
                    leadingContent = { Icon(Icons.Default.SwipeRight, null) },
                    trailingContent = { Switch(checked = settings.swipeToQueue, onCheckedChange = vm::setSwipeToQueue) },
                    colors = transparentItemColors(),
                )
            }

            SettingsCard(stringResource(R.string.settings_sound)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.eq_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_sound_desc)) },
                    leadingContent = { Icon(Icons.Default.GraphicEq, null) },
                    modifier = Modifier.clickable(onClick = onOpenEqualizer),
                    colors = transparentItemColors(),
                )
            }

            SettingsCard(stringResource(R.string.settings_lyrics)) {
                val tree = settings.lyricsTreeUri
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_folder)) },
                    supportingContent = {
                        Text(tree?.let { describeTree(it) } ?: stringResource(R.string.settings_lyrics_folder_none))
                    },
                    trailingContent = {
                        if (tree == null) {
                            TextButton(onClick = pickFolder) { Text(stringResource(R.string.action_choose)) }
                        } else {
                            TextButton(onClick = {
                                runCatching {
                                    context.contentResolver.releasePersistableUriPermission(
                                        tree.toUri(),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                    )
                                }.recoverCatching {
                                    context.contentResolver.releasePersistableUriPermission(tree.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                vm.setLyricsFolder(null)
                            }) { Text(stringResource(R.string.action_remove)) }
                        }
                    },
                    colors = transparentItemColors(),
                )
                Text(
                    stringResource(R.string.settings_lyrics_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                )
                SettingsDivider()
                BulkRow(
                    state = bulkLyricsState,
                    texts = LyricsBulkTexts,
                    onStart = { confirmBulkLyrics = true },
                    onStop = vm::stopBulkLyrics,
                )
            }

            SettingsCard(stringResource(R.string.settings_tags)) {
                BulkTagsRow(
                    state = bulkTagsState,
                    onStart = {
                        pendingTagsAction = TagsAction.START
                        confirmBulkTags = true
                    },
                    onStop = vm::stopBulkTags,
                )
                if (bulkTagsState !is BulkTagsState.Running && bulkTagsNotFoundCount > 0) {
                    SettingsDivider()
                    ListItem(
                        colors = transparentItemColors(),
                        headlineContent = { Text(stringResource(R.string.tags_bulk_retry_not_found)) },
                        supportingContent = {
                            Text(
                                pluralStringResource(
                                    R.plurals.tags_bulk_retry_not_found_desc,
                                    bulkTagsNotFoundCount,
                                    bulkTagsNotFoundCount,
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Refresh, null) },
                        trailingContent = {
                            TextButton(
                                onClick = {
                                    if (settings.lyricsTreeUri != null) {
                                        vm.retryNotFoundBulkTags()
                                    } else {
                                        pendingTagsAction = TagsAction.RETRY_NOT_FOUND
                                        confirmBulkTags = true
                                    }
                                },
                            ) { Text(stringResource(R.string.action_retry)) }
                        },
                    )
                }
                // Siempre visible: desde aquí se busca a mano; con resultados, se ve cuántos hay
                SettingsDivider()
                ListItem(
                    colors = transparentItemColors(),
                    headlineContent = { Text(stringResource(R.string.damaged_title)) },
                    supportingContent = {
                        Text(
                            if (damagedCount > 0) pluralStringResource(R.plurals.tags_damaged_desc, damagedCount, damagedCount)
                            else stringResource(R.string.damaged_settings_desc),
                        )
                    },
                    leadingContent = {
                        if (damagedCount > 0) {
                            Icon(Icons.Default.BrokenImage, null, tint = MaterialTheme.colorScheme.error)
                        } else {
                            Icon(Icons.Default.BrokenImage, null)
                        }
                    },
                    trailingContent = {
                        TextButton(onClick = onOpenDamagedFiles) {
                            Text(stringResource(if (damagedCount > 0) R.string.damaged_review else R.string.damaged_search))
                        }
                    },
                    modifier = Modifier.clickable(onClick = onOpenDamagedFiles),
                )
                if (bulkTagsState !is BulkTagsState.Running) {
                    SettingsDivider()
                    ListItem(
                        colors = transparentItemColors(),
                        headlineContent = { Text(stringResource(R.string.tags_fix_genres_title)) },
                        supportingContent = { Text(stringResource(R.string.tags_fix_genres_desc)) },
                        leadingContent = { Icon(Icons.Default.Category, null) },
                        trailingContent = {
                            TextButton(
                                onClick = {
                                    if (settings.lyricsTreeUri != null) {
                                        vm.fixGenreCodes()
                                    } else {
                                        pendingTagsAction = TagsAction.FIX_GENRES
                                        confirmBulkTags = true
                                    }
                                },
                            ) { Text(stringResource(R.string.tags_fix_genres_action)) }
                        },
                    )
                }
}

            SettingsCard(stringResource(R.string.settings_discover)) {
                var editingKey by remember { mutableStateOf(false) }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lastfm_key)) },
                    supportingContent = {
                        Text(stringResource(if (settings.lastFmApiKey != null) R.string.settings_lastfm_key_set else R.string.settings_lastfm_key_none))
                    },
                    leadingContent = { Icon(Icons.Default.Key, null) },
                    modifier = Modifier.clickable { editingKey = true },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.downloads_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_downloads_desc)) },
                    leadingContent = { Icon(Icons.Default.Download, null) },
                    modifier = Modifier.clickable(onClick = onOpenDownloads),
                    colors = transparentItemColors(),
                )
                if (editingKey) {
                    LastFmKeyDialog(
                        current = settings.lastFmApiKey,
                        onSave = { vm.setLastFmKey(it); editingKey = false },
                        onDismiss = { editingKey = false },
                    )
                }
            }

            SettingsCard(stringResource(R.string.settings_privacy)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_artist_photos)) },
                    supportingContent = { Text(stringResource(R.string.settings_artist_photos_desc)) },
                    leadingContent = { Icon(Icons.Default.Person, null) },
                    trailingContent = { Switch(checked = settings.onlineArtistPhotos, onCheckedChange = vm::setOnlineArtistPhotos) },
                    colors = transparentItemColors(),
                )
            }

            SettingsCard(stringResource(R.string.settings_library)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_rescan)) },
                    supportingContent = { Text(stringResource(R.string.settings_rescan_desc)) },
                    trailingContent = { TextButton(onClick = vm::rescan) { Text(stringResource(R.string.action_rescan)) } },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_min_duration)) },
                    supportingContent = { Text(stringResource(R.string.settings_min_duration_desc)) },
                    leadingContent = { Icon(Icons.Default.Timer, null) },
                    colors = transparentItemColors(),
                )
                val durations = LibraryFilter.MIN_DURATION_OPTIONS_SEC
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                    durations.forEachIndexed { i, sec ->
                        SegmentedButton(
                            selected = settings.minTrackDurationSec == sec,
                            onClick = { vm.setMinDuration(sec) },
                            shape = SegmentedButtonDefaults.itemShape(i, durations.size),
                        ) {
                            Text(if (sec == 0) stringResource(R.string.settings_min_duration_off) else stringResource(R.string.duration_seconds_short, sec))
                        }
                    }
                }
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_only_music_folder)) },
                    supportingContent = { Text(stringResource(R.string.settings_only_music_folder_desc)) },
                    leadingContent = { Icon(Icons.Default.Folder, null) },
                    trailingContent = { Switch(checked = settings.onlyMusicFolder, onCheckedChange = vm::setOnlyMusicFolder) },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                val excluded = settings.excludedFolders.size
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_excluded_folders)) },
                    supportingContent = {
                        Text(
                            if (excluded == 0) stringResource(R.string.settings_excluded_folders_none)
                            else pluralStringResource(R.plurals.excluded_folders_count, excluded, excluded),
                        )
                    },
                    leadingContent = { Icon(Icons.Default.FolderOff, null) },
                    modifier = Modifier.clickable(onClick = onOpenExcludedFolders),
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dislike_action)) },
                    supportingContent = { Text(stringResource(R.string.settings_dislike_action_desc)) },
                    leadingContent = { Icon(Icons.Outlined.ThumbDown, null) },
                    colors = transparentItemColors(),
                )
                val dislikeOptions = listOf(
                    DislikeAction.DELETE to R.string.settings_dislike_trash,
                    DislikeAction.SKIP_ONLY to R.string.settings_dislike_skip,
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                    dislikeOptions.forEachIndexed { i, (action, label) ->
                        SegmentedButton(
                            selected = settings.dislikeAction == action,
                            onClick = { vm.setDislikeAction(action) },
                            shape = SegmentedButtonDefaults.itemShape(i, dislikeOptions.size),
                        ) { Text(stringResource(label)) }
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && settings.dislikeAction == DislikeAction.DELETE) {
                    SettingsDivider()
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    var canManage by remember { mutableStateOf(android.provider.MediaStore.canManageMedia(ctx)) }
                    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                        canManage = android.provider.MediaStore.canManageMedia(ctx)
                        onPauseOrDispose {}
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_manage_media)) },
                        supportingContent = {
                            Text(stringResource(if (canManage) R.string.settings_manage_media_on else R.string.settings_manage_media_off))
                        },
                        leadingContent = { Icon(Icons.Outlined.ThumbDown, null) },
                        modifier = Modifier.clickable {
                            ctx.startActivity(
                                Intent(android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA)
                                    .setData(android.net.Uri.fromParts("package", ctx.packageName, null)),
                            )
                        },
                        colors = transparentItemColors(),
                    )
                }
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.stats_title)) },
                    supportingContent = { Text(stringResource(R.string.stats_subtitle)) },
                    leadingContent = { Icon(Icons.Default.Insights, null) },
                    modifier = Modifier.clickable(onClick = onOpenStats),
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.duplicates_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_duplicates_desc)) },
                    leadingContent = { Icon(Icons.Default.ContentCopy, null) },
                    modifier = Modifier.clickable(onClick = onOpenDuplicates),
                    colors = transparentItemColors(),
                )
            }

            SettingsCard(stringResource(R.string.settings_backup)) {
                if (backupBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.backup_export)) },
                    supportingContent = { Text(stringResource(R.string.backup_export_desc)) },
                    leadingContent = { Icon(Icons.Default.Backup, null) },
                    modifier = Modifier.clickable(enabled = !backupBusy) {
                        exportLauncher.launch("musika-copia-" + java.time.LocalDate.now() + ".json")
                    },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.backup_restore)) },
                    supportingContent = { Text(stringResource(R.string.backup_restore_desc)) },
                    leadingContent = { Icon(Icons.Default.SettingsBackupRestore, null) },
                    modifier = Modifier.clickable(enabled = !backupBusy) {
                        restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/*"))
                    },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                val autoBackup by vm.autoBackupState.collectAsStateWithLifecycle()
                AutoBackupSettings(autoBackup, vm::setAutoBackup)
            }

            SettingsCard(stringResource(R.string.settings_about)) {
                val uriHandler = LocalUriHandler.current
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_name)) },
                    supportingContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_stat_musika), null) },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                ListItem(
                    overlineContent = { Text(stringResource(R.string.developer_title)) },
                    headlineContent = { Text(stringResource(R.string.developer_name)) },
                    leadingContent = { Icon(Icons.Default.Person, null) },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                val web = stringResource(R.string.developer_web)
                ListItem(
                    headlineContent = { Text(web.removePrefix("https://")) },
                    leadingContent = { Icon(Icons.Default.Language, null) },
                    modifier = Modifier.clickable { runCatching { uriHandler.openUri(web) } },
                    colors = transparentItemColors(),
                )
                SettingsDivider()
                val email = stringResource(R.string.developer_email)
                ListItem(
                    headlineContent = { Text(email) },
                    leadingContent = { Icon(Icons.Default.Email, null) },
                    modifier = Modifier.clickable { runCatching { uriHandler.openUri("mailto:$email") } },
                    colors = transparentItemColors(),
                )
            }
        }
    }

    confirmRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmRestoreUri = null },
            icon = { Icon(Icons.Default.SettingsBackupRestore, null) },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = { Text(stringResource(R.string.backup_restore_confirm_text)) },
            confirmButton = {
                TextButton(onClick = { confirmRestoreUri = null; vm.restoreBackup(uri) }) { Text(stringResource(R.string.action_restore)) }
            },
            dismissButton = { TextButton(onClick = { confirmRestoreUri = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    restoreReport?.let { RestoreReportDialog(it, vm::dismissRestoreReport) }
    if (confirmBulkTags) {
        val hasFolder = settings.lyricsTreeUri != null
        AlertDialog(
            onDismissRequest = { confirmBulkTags = false },
            icon = { Icon(Icons.Default.AutoFixHigh, null) },
            title = {
                Text(
                    stringResource(
                        if (pendingTagsAction == TagsAction.FIX_GENRES) R.string.tags_fix_genres_title else R.string.tags_bulk_confirm_title,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (pendingTagsAction == TagsAction.FIX_GENRES) R.string.tags_fix_genres_desc else R.string.tags_bulk_confirm_text,
                    ) + "\n\n" +
                        stringResource(if (hasFolder) R.string.tags_bulk_confirm_folder else R.string.tags_bulk_confirm_need_folder),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBulkTags = false
                    if (hasFolder) {
                        when (pendingTagsAction) {
                            TagsAction.START -> vm.startBulkTags()
                            TagsAction.RETRY_NOT_FOUND -> vm.retryNotFoundBulkTags()
                            TagsAction.FIX_GENRES -> vm.fixGenreCodes()
                        }
                        pendingTagsAction = TagsAction.START
                    } else {
                        pickFolderForTags()
                    }
                }) { Text(stringResource(if (hasFolder) R.string.action_start else R.string.action_choose_folder)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkTags = false; pendingTagsAction = TagsAction.START }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    if (confirmBulkLyrics) {
        AlertDialog(
            onDismissRequest = { confirmBulkLyrics = false },
            icon = { Icon(Icons.Default.Lyrics, null) },
            title = { Text(stringResource(R.string.lyrics_bulk_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        if (settings.lyricsTreeUri != null) R.string.lyrics_bulk_confirm_folder else R.string.lyrics_bulk_confirm_cache,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBulkLyrics = false
                    vm.startBulkLyrics()
                }) { Text(stringResource(R.string.action_download)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulkLyrics = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/** Textos de una tarea masiva (letras, etiquetas...) para [BulkRow]. */
private class BulkTexts(
    val icon: ImageVector,
    val title: Int,
    val desc: Int,
    val progress: Int,
    val last: Int,
    val offline: Int,
    val cancelled: Int,
    val action: Int,
)

private val LyricsBulkTexts = BulkTexts(
    Icons.Default.Lyrics, R.string.lyrics_bulk_title, R.string.lyrics_bulk_desc, R.string.lyrics_bulk_progress,
    R.string.lyrics_bulk_last, R.string.lyrics_bulk_offline, R.string.lyrics_bulk_cancelled, R.string.action_download,
)

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

@Composable
private fun transparentItemColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun BulkTagsRow(state: BulkTagsState, onStart: () -> Unit, onStop: () -> Unit) {
    val running = state as? BulkTagsState.Running
    val progress = when (state) {
        BulkTagsState.Idle -> null
        is BulkTagsState.Running -> state.progress
        is BulkTagsState.Finished -> state.progress
    }
    val breakdown = progress?.let { formatTagsBreakdown(it) }
    ListItem(
        colors = transparentItemColors(),
        headlineContent = { Text(stringResource(R.string.tags_bulk_title)) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when (state) {
                        BulkTagsState.Idle -> stringResource(R.string.tags_bulk_desc)
                        is BulkTagsState.Running -> state.progress.let {
                            when {
                                state.waiting -> stringResource(R.string.tags_bulk_waiting)
                                it.total == 0 -> stringResource(R.string.lyrics_bulk_preparing)
                                it.fixingGenres -> stringResource(R.string.tags_fix_genres_progress, it.done, it.total, it.found)
                                else -> stringResource(R.string.tags_bulk_progress, it.done, it.total, it.found)
                            }
                        }
                        is BulkTagsState.Finished -> state.progress.let { p ->
                            when {
                                p.fixingGenres && !state.cancelled -> stringResource(R.string.tags_fix_genres_last, p.found, p.total)
                                state.cancelled && p.total > 0 ->
                                    stringResource(R.string.tags_bulk_cancelled_after, p.done, p.total, p.found)
                                state.cancelled -> stringResource(R.string.tags_bulk_cancelled)
                                state.offline -> stringResource(R.string.tags_bulk_offline, p.done, p.total, p.found)
                                p.found == 0 && p.notFound == 0 && p.rateLimited == 0 && p.errors == 0 &&
                                    p.noAccess == 0 && p.unreadable == 0 ->
                                    stringResource(R.string.tags_bulk_up_to_date, p.total)
                                else -> pluralStringResource(R.plurals.tags_bulk_last, p.found, p.found, p.notFound)
                            }
                        }
                    },
                )
                if (!breakdown.isNullOrEmpty()) {
                    Text(
                        breakdown,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                val issues = progress?.let { formatTagsIssues(it) }
                if (!issues.isNullOrEmpty() && running == null) {
                    Text(
                        issues,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                running?.let { r ->
                    val p = r.progress
                    when {
                        r.waiting -> Unit
                        p.total == 0 -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        else -> LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        leadingContent = { Icon(Icons.Default.AutoFixHigh, null) },
        trailingContent = {
            if (running != null) {
                TextButton(onClick = onStop) { Text(stringResource(R.string.action_stop)) }
            } else {
                TextButton(onClick = onStart) { Text(stringResource(R.string.action_start)) }
            }
        },
    )
}

/** Lo que quedó pendiente o falló, aparte de «sin encontrar», para que no se confunda con ello. */
@Composable
private fun formatTagsIssues(p: BulkTagsProgress): String {
    val parts = buildList {
        if (p.rateLimited > 0) add(stringResource(R.string.tags_bulk_issue_rate_limited, p.rateLimited))
        if (p.noAccess > 0) add(stringResource(R.string.tags_bulk_issue_no_access, p.noAccess))
        if (p.unreadable > 0) add(stringResource(R.string.tags_bulk_issue_unreadable, p.unreadable))
        if (p.errors > 0) add(stringResource(R.string.tags_bulk_issue_errors, p.errors))
    }
    return parts.joinToString(" · ")
}

@Composable
private fun formatTagsBreakdown(p: BulkTagsProgress): String {
    val parts = buildList {
        if (p.coversFilled > 0) add(pluralStringResource(R.plurals.tags_breakdown_covers, p.coversFilled, p.coversFilled))
        if (p.genresFilled > 0) add(pluralStringResource(R.plurals.tags_breakdown_genres, p.genresFilled, p.genresFilled))
        if (p.albumsFilled > 0) add(pluralStringResource(R.plurals.tags_breakdown_albums, p.albumsFilled, p.albumsFilled))
        if (p.yearsFilled > 0) add(pluralStringResource(R.plurals.tags_breakdown_years, p.yearsFilled, p.yearsFilled))
    }
    return parts.joinToString(" · ")
}

@Composable
private fun BulkRow(state: BulkLyricsState, texts: BulkTexts, onStart: () -> Unit, onStop: () -> Unit) {
    val running = state as? BulkLyricsState.Running
    ListItem(
        colors = transparentItemColors(),
        headlineContent = { Text(stringResource(texts.title)) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when (state) {
                        BulkLyricsState.Idle -> stringResource(texts.desc)
                        is BulkLyricsState.Running -> state.progress.let {
                            if (it.total == 0) stringResource(R.string.lyrics_bulk_preparing)
                            else stringResource(texts.progress, it.done, it.total, it.found)
                        }
                        is BulkLyricsState.Finished -> state.progress.let {
                            when {
                                state.cancelled -> stringResource(texts.cancelled)
                                state.offline -> stringResource(texts.offline, it.done, it.total, it.found)
                                else -> stringResource(texts.last, it.found, it.notFound + it.errors)
                            }
                        }
                    },
                )
                running?.progress?.let { p ->
                    if (p.total == 0) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        leadingContent = { Icon(texts.icon, null) },
        trailingContent = {
            if (running != null) {
                TextButton(onClick = onStop) { Text(stringResource(R.string.action_stop)) }
            } else {
                TextButton(onClick = onStart) { Text(stringResource(texts.action)) }
            }
        },
    )
}

@Composable
private fun RestoreReportDialog(report: RestoreReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.SettingsBackupRestore, null) },
        title = { Text(stringResource(R.string.backup_restored_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        R.string.backup_restored_text,
                        report.favorites, report.playlists, report.queues, report.eqProfiles, report.history,
                    ),
                )
                if (report.unresolvedTracks > 0) {
                    Text(
                        stringResource(R.string.backup_unresolved, report.unresolvedTracks, report.totalTracks),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

@Composable
private fun LastFmKeyDialog(current: String?, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_lastfm_key)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_lastfm_key_explain), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isLetterOrDigit() } },
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_lastfm_key_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text.ifBlank { null }) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.action_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/** Frecuencia, carpeta y resultado de la copia automática. La carpeta se pide al activarla. */
@Composable
private fun AutoBackupSettings(state: AutoBackupState, onChange: (AutoBackupFrequency, String?) -> Unit) {
    var wanted by rememberSaveable { mutableStateOf(AutoBackupFrequency.WEEKLY) }
    val pickFolder = rememberFolderPicker(startIn = "Documents") { onChange(wanted, it) }
    val active = state.frequency != AutoBackupFrequency.OFF
    val error = when (state.error.takeIf { active }) {
        AutoBackupError.FOLDER -> R.string.auto_backup_error_folder
        AutoBackupError.LIBRARY -> R.string.auto_backup_error_library
        AutoBackupError.OTHER -> R.string.msg_backup_failed
        null -> null
    }
    ListItem(
        headlineContent = { Text(stringResource(R.string.auto_backup)) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.auto_backup_desc, AutoBackupFiles.KEEP))
                state.lastAtEpochMs?.let { at ->
                    val date = DateUtils.formatDateTime(LocalContext.current, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
                    Text(stringResource(R.string.auto_backup_last, date))
                }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        leadingContent = { Icon(Icons.Default.Schedule, null) },
        colors = transparentItemColors(),
    )
    val options = listOf(
        AutoBackupFrequency.OFF to R.string.auto_backup_off,
        AutoBackupFrequency.DAILY to R.string.auto_backup_daily,
        AutoBackupFrequency.WEEKLY to R.string.auto_backup_weekly,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
        options.forEachIndexed { i, (frequency, label) ->
            SegmentedButton(
                selected = state.frequency == frequency,
                onClick = {
                    when {
                        frequency == state.frequency -> Unit
                        frequency != AutoBackupFrequency.OFF && state.folderUri == null -> {
                            wanted = frequency
                            pickFolder()
                        }
                        else -> onChange(frequency, state.folderUri)
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(stringResource(label)) }
        }
    }
    if (active && state.folderUri != null) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.auto_backup_folder)) },
            supportingContent = { Text(describeTree(state.folderUri)) },
            leadingContent = { Icon(Icons.Default.Folder, null) },
            modifier = Modifier.clickable {
                wanted = state.frequency
                pickFolder()
            },
            colors = transparentItemColors(),
        )
    }
}

/** `primary:Music/Rock` → `Almacenamiento interno/Music/Rock`. */
@Composable
private fun describeTree(uri: String): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)) }.getOrNull() ?: return uri
    val (root, path) = docId.substringBefore(':') to docId.substringAfter(':', "")
    val rootName = if (root == "primary") stringResource(R.string.volume_internal) else root
    return if (path.isEmpty()) rootName else "$rootName/$path"
}

/** Qué lanzar tras elegir la carpeta de música en el diálogo de confirmación. */
private enum class TagsAction { START, RETRY_NOT_FOUND, FIX_GENRES }
