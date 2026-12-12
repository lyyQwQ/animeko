package me.him188.ani.app.ui.subject.episode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import me.him188.ani.app.domain.episode.EpisodeSession
import me.him188.ani.app.domain.media.LocalVideoBinding
import me.him188.ani.app.domain.media.LocalVideoMatches
import me.him188.ani.app.domain.media.LocalVideoStore
import me.him188.ani.app.domain.media.selector.SelectTrigger
import me.him188.ani.app.ui.foundation.LocalPlatform
import me.him188.ani.app.ui.foundation.WindowDropHandlerEffect
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.local_video_count
import me.him188.ani.app.ui.lang.local_video_folder
import me.him188.ani.app.ui.lang.local_video_link
import me.him188.ani.app.ui.lang.local_video_manage
import me.him188.ani.app.ui.lang.local_video_save_error
import me.him188.ani.app.ui.lang.local_video_suggest
import me.him188.ani.app.ui.lang.local_video_undo
import me.him188.ani.app.ui.lang.media_selector_summary_dropped_file
import me.him188.ani.utils.io.inSystem
import me.him188.ani.utils.io.isDirectory
import me.him188.ani.utils.platform.isDesktop
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private class VideoEntry(val matches: LocalVideoMatches?, val open: () -> Unit)
private val LocalEntry = compositionLocalOf<VideoEntry?> { null }

@Composable
internal fun LocalVideoSourceRow(close: () -> Unit) {
    val entry = LocalEntry.current ?: return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Lang.media_selector_summary_dropped_file), style = MaterialTheme.typography.titleSmall)
            entry.matches?.let {
                Text(stringResource(Lang.local_video_count, it.count, it.episodes.size), style = MaterialTheme.typography.bodySmall)
            }
        }
        FilledTonalButton(onClick = { close(); entry.open() }) {
            Text(stringResource(if (entry.matches == null) Lang.local_video_folder else Lang.local_video_manage))
        }
    }
}

@Composable
internal fun LocalVideoHost(vm: EpisodeViewModel, content: @Composable () -> Unit) {
    if (!LocalPlatform.current.isDesktop()) {
        content()
        return
    }
    val session by vm.localVideoSessions.collectAsState()
    val messages = remember(session) { SnackbarHostState() }
    // 只有选择文件和扫描任务随剧集销毁，不能重建播放页本身。
    val entry = key(session) { localVideoControls(vm, session, messages) }
    CompositionLocalProvider(LocalEntry provides entry) {
        Box(Modifier.fillMaxSize()) {
            content()
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).padding(16.dp))
        }
    }
}

@Composable
private fun localVideoControls(vm: EpisodeViewModel, session: EpisodeSession, messages: SnackbarHostState): VideoEntry {
    val scope = rememberCoroutineScope()
    val bundle by session.fetchSelectFlow.collectAsState(null)
    val saved = bundle?.localVideos?.collectAsState()?.value
    val selected = bundle?.mediaSelector?.selected?.collectAsState()?.value
    var preview by remember { mutableStateOf<LocalVideoMatches?>(null) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    val id = session.episodeId

    fun apply(matches: LocalVideoMatches?, undoable: Boolean = false) {
        if (saving) return
        saving = true
        scanJob?.cancel()
        val previous = saved
        scope.launch {
            try {
                val target = session.fetchSelectFlow.filterNotNull().first()
                LocalVideoStore.save(vm.subjectId, matches?.binding)
                target.localVideos.value = matches
                preview = null
                matches?.media(id)?.let { target.mediaSelector.selectTemporarily(it, SelectTrigger.DROPPED_FILE) }
                if (matches == null && target.mediaSelector.selected.value == null) {
                    launch { vm.selectForThisEpisode(target.mediaFetchSession, target.mediaSelector) }
                }
            } catch (_: IOException) {
                saveError = true
                return@launch
            } finally {
                saving = false
            }
            if (undoable && matches != null) {
                messages.currentSnackbarData?.dismiss()
                val result = messages.showSnackbar(
                    getString(Lang.local_video_count, matches.count, matches.episodes.size),
                    getString(Lang.local_video_undo),
                )
                if (result == SnackbarResult.ActionPerformed && bundle?.localVideos?.value === matches) apply(previous)
            }
        }
    }

    fun scan(binding: LocalVideoBinding, suggest: Boolean = false, review: Boolean = false) {
        if (saving) return
        scanJob?.cancel()
        messages.currentSnackbarData?.dismiss()
        scanJob = scope.launch {
            val info = session.infoBundleFlow.filterNotNull().first()
            val result = LocalVideoMatches.scan(binding, info)
            if (suggest) {
                if (result.path(id) == null || result.count < 2) return@launch
                val answer = messages.showSnackbar(getString(Lang.local_video_suggest, result.count), getString(Lang.local_video_link))
                if (answer != SnackbarResult.ActionPerformed) return@launch
            }
            if (!review && result.path(id) != null && result.episodes.none { result.choices(it.episodeId).size > 1 }) {
                apply(result, undoable = true)
            } else {
                preview = result
            }
        }
    }
    val folder = rememberDirectoryPickerLauncher { file ->
        if (file != null) scan(LocalVideoBinding(folder = file.path), review = preview != null || saved != null)
    }
    WindowDropHandlerEffect(rememberEpisodeVideoDropHandler { files ->
        val single = files.singleOrNull()
        when {
            single == null -> scan(LocalVideoBinding(files = files.map { it.toString() }))
            single.inSystem.isDirectory() -> scan(LocalVideoBinding(folder = single.toString()))
            else -> {
                vm.playDroppedFile(single.inSystem)
                preview = null
                scanJob?.cancel()
                if (saved == null) single.parent?.let { parent ->
                    scan(LocalVideoBinding(folder = parent.toString(), overrides = mapOf(id to single.toString())), suggest = true)
                }
            }
        }
    })
    LaunchedEffect(saved) {
        if (saved != null && saved.path(id) == null && selected == null) preview = saved
    }
    if (saveError) {
        LocalVideoErrorDialog(stringResource(Lang.local_video_save_error)) { saveError = false }
    }
    preview?.let { draft ->
        LocalVideoDialog(
            draft, id, linked = saved != null, saving = saving,
            onChange = { preview = it },
            onFolder = { folder.launch() },
            onRescan = { scan(it, review = true) },
            onApply = { apply(it) },
            onAutoSelect = if (selected != null) null else {
                {
                    preview = null
                    scanJob?.cancel()
                    bundle?.let { target ->
                        scope.launch { vm.selectForThisEpisode(target.mediaFetchSession, target.mediaSelector) }
                    }
                }
            },
            onDismiss = { scanJob?.cancel(); preview = null },
        )
    }
    return VideoEntry(saved) { if (saved == null) folder.launch() else scan(saved.binding, review = true) }
}
