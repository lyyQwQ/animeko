package me.him188.ani.app.ui.subject.episode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.path
import kotlinx.io.files.Path
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.domain.media.DroppedFileMedia
import me.him188.ani.app.domain.media.LocalEpisodeMatcher
import me.him188.ani.app.domain.media.LocalVideoBinding
import me.him188.ani.app.domain.media.LocalVideoMatches
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.local_video_align
import me.him188.ani.app.ui.lang.local_video_apply
import me.him188.ani.app.ui.lang.local_video_auto
import me.him188.ani.app.ui.lang.local_video_choose
import me.him188.ani.app.ui.lang.local_video_conflict
import me.him188.ani.app.ui.lang.local_video_count
import me.him188.ani.app.ui.lang.local_video_empty
import me.him188.ani.app.ui.lang.local_video_folder
import me.him188.ani.app.ui.lang.local_video_hint
import me.him188.ani.app.ui.lang.local_video_missing
import me.him188.ani.app.ui.lang.local_video_rescan
import me.him188.ani.app.ui.lang.local_video_reset
import me.him188.ani.app.ui.lang.local_video_title
import me.him188.ani.app.ui.lang.local_video_unlink
import me.him188.ani.app.ui.lang.subject_episode_close
import me.him188.ani.app.ui.lang.video_player_cancel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LocalVideoDialog(
    draft: LocalVideoMatches,
    currentId: Int,
    linked: Boolean,
    saving: Boolean,
    onChange: (LocalVideoMatches) -> Unit,
    onFolder: () -> Unit,
    onRescan: (LocalVideoBinding) -> Unit,
    onApply: (LocalVideoMatches?) -> Unit,
    onAutoSelect: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val binding = draft.binding
    var picking by remember { mutableStateOf<EpisodeInfo?>(null) }
    fun assign(id: Int, path: String) {
        val overrides = binding.overrides.filterValues { it != path } + (id to path)
        val files = if (path in draft.files) draft.files else draft.files + path
        onChange(draft.withBinding(binding.copy(overrides = overrides), files))
    }
    val picker = rememberFilePickerLauncher(type = FileKitType.File(extensions = DroppedFileMedia.VIDEO_EXTENSIONS)) { file ->
        val episode = picking
        if (file != null && episode != null) assign(episode.episodeId, file.path)
        picking = null
    }
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Lang.local_video_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(Lang.local_video_count, draft.count, draft.episodes.size),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
                )
                binding.folder?.let { Text(it, maxLines = 1, overflow = TextOverflow.StartEllipsis, style = MaterialTheme.typography.bodySmall) }
                Row {
                    TextButton(onFolder) { Text(stringResource(Lang.local_video_folder)) }
                    TextButton({ onRescan(binding) }) { Text(stringResource(Lang.local_video_rescan)) }
                    if (linked) {
                        TextButton({ onApply(null) }, enabled = !saving) { Text(stringResource(Lang.local_video_unlink)) }
                    }
                }
                if (draft.files.isEmpty()) {
                    Text(stringResource(Lang.local_video_empty), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(Lang.local_video_hint), style = MaterialTheme.typography.bodySmall)
                }
                if (binding.offset != null || binding.overrides.isNotEmpty()) {
                    TextButton({ onRescan(binding.copy(offset = null, overrides = emptyMap())) }) {
                        Text(stringResource(Lang.local_video_reset))
                    }
                }
                val rows = remember(draft, currentId) { draft.episodes.sortedBy { it.episodeId != currentId } }
                LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 390.dp)) {
                    items(rows, key = { it.episodeId }) { episode ->
                        val id = episode.episodeId
                        val choices = draft.choices(id)
                        val path = choices.singleOrNull()
                        val ep = episode.ep ?: episode.sort
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(ep.toString(), color = if (id == currentId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(
                                when {
                                    path != null -> Path(path).name
                                    choices.isEmpty() -> stringResource(Lang.local_video_missing)
                                    else -> stringResource(Lang.local_video_conflict, choices.size)
                                },
                                Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (path == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton({ picking = episode; picker.launch() }) { Text(stringResource(Lang.local_video_choose)) }
                        }
                        if (choices.size > 1) {
                            choices.forEach { candidate ->
                                TextButton({ assign(id, candidate) }) {
                                    Text(candidate.removePrefix(binding.folder.orEmpty()), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        // 用一对已知集号校准整季，不要求用户计算偏移量。
                        val number = path?.let(LocalEpisodeMatcher::number)
                        val index = ep.number?.takeIf { it % 1f == 0f }?.toInt()
                        if (id in binding.overrides && number != null && index != null && number - index != binding.offset) {
                            TextButton({
                                val aligned = binding.copy(offset = number - index)
                                onChange(draft.withBinding(aligned))
                            }, Modifier.testTag("local-align-$id")) {
                                Text(stringResource(Lang.local_video_align, number, index))
                            }
                        }
                    }
                }
                if (linked && draft.path(currentId) == null && onAutoSelect != null) {
                    TextButton(onAutoSelect, Modifier.testTag("local-auto"), enabled = !saving) {
                        Text(stringResource(Lang.local_video_auto))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onDismiss, enabled = !saving) { Text(stringResource(Lang.video_player_cancel)) }
                    Button({ onApply(draft) }, enabled = draft.count > 0 && !saving, modifier = Modifier.testTag("local-apply")) {
                        Text(stringResource(Lang.local_video_apply))
                    }
                }
            }
        }
    }
}

@Composable
internal fun LocalVideoErrorDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(onDismiss, text = { Text(message) }, confirmButton = {
        TextButton(onDismiss) { Text(stringResource(Lang.subject_episode_close)) }
    })
}
