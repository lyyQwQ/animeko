/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.ui.subject.episode

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.io.files.Path
import me.him188.ani.app.domain.media.DroppedFileMedia
import me.him188.ani.app.ui.foundation.DragAndDropContent
import me.him188.ani.app.ui.foundation.WindowDropCardContent
import me.him188.ani.app.ui.foundation.WindowDropHandler
import me.him188.ani.app.ui.foundation.WindowDropPreview
import me.him188.ani.app.ui.lang.Lang
import me.him188.ani.app.ui.lang.episode_drop_video_description
import me.him188.ani.app.ui.lang.episode_drop_video_supported_hint
import me.him188.ani.app.ui.lang.episode_drop_video_title
import me.him188.ani.app.ui.lang.episode_drop_video_unknown_name
import me.him188.ani.app.ui.lang.local_video_drop
import me.him188.ani.app.ui.lang.local_video_title
import me.him188.ani.utils.io.inSystem
import me.him188.ani.utils.io.isDirectory
import org.jetbrains.compose.resources.stringResource

/** 单个视频只播放一次；整目录或多个视频交给本地剧集匹配。 */
class EpisodeVideoDropHandler(
    private val onVideos: (List<Path>) -> Unit,
) : WindowDropHandler {
    private fun videos(content: DragAndDropContent): List<Path>? {
        if (content !is DragAndDropContent.FileList) return null
        val files = content.files
        if (files.singleOrNull()?.inSystem?.isDirectory() == true) return files
        return files.filter(DroppedFileMedia::isVideoFile).ifEmpty { null }
    }

    override fun onDragStarted(content: DragAndDropContent?): WindowDropPreview? {
        val files = if (content == null) null else videos(content) ?: return null
        val file = files?.singleOrNull()
        val batch = files != null && (file == null || file.inSystem.isDirectory())
        return WindowDropPreview { EpisodeVideoDropCard(file, batch) }
    }

    override fun onDrop(content: DragAndDropContent): Boolean {
        onVideos(videos(content) ?: return false)
        return true
    }

    @Composable
    override fun supportedHint(): String = stringResource(Lang.episode_drop_video_supported_hint)
}

@Composable
fun rememberEpisodeVideoDropHandler(onVideos: (List<Path>) -> Unit): EpisodeVideoDropHandler {
    val updated by rememberUpdatedState(onVideos)
    return remember { EpisodeVideoDropHandler { updated(it) } }
}

@Composable
private fun EpisodeVideoDropCard(file: Path?, batch: Boolean) {
    WindowDropCardContent(
        icon = Icons.Rounded.PlayCircle,
        title = stringResource(if (batch) Lang.local_video_title else Lang.episode_drop_video_title),
        subtitle = file?.name ?: stringResource(Lang.episode_drop_video_unknown_name),
        description = stringResource(if (batch) Lang.local_video_drop else Lang.episode_drop_video_description),
    )
}
