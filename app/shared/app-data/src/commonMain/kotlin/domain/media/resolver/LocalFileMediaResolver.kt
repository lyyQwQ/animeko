/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.media.resolver

import io.ktor.http.encodeURLPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.files.Path
import me.him188.ani.app.domain.media.DroppedFileMedia
import me.him188.ani.app.domain.media.player.data.MediaDataProvider
import me.him188.ani.app.domain.media.player.data.SystemFileMediaDataProvider
import me.him188.ani.datasources.api.Media
import me.him188.ani.datasources.api.MediaExtraFiles
import me.him188.ani.datasources.api.Subtitle
import me.him188.ani.datasources.api.topic.ResourceLocation
import me.him188.ani.utils.coroutines.IO_
import me.him188.ani.utils.io.extension
import me.him188.ani.utils.io.inSystem
import me.him188.ani.utils.io.isRegularFile
import me.him188.ani.utils.io.list
import me.him188.ani.utils.io.nameWithoutExtension
import me.him188.ani.utils.platform.Platform
import me.him188.ani.utils.platform.currentPlatform

class LocalFileMediaResolver : MediaResolver {
    override fun supports(media: Media): Boolean {
        return media.download is ResourceLocation.LocalFile
    }

    override suspend fun resolve(media: Media, episode: EpisodeMetadata): MediaDataProvider<*> {
        when (val download = media.download) {
            is ResourceLocation.LocalFile -> {
                val path = Path(download.filePath)
                val extraFiles = if (DroppedFileMedia.isDroppedFile(media) && currentPlatform() is Platform.Desktop) {
                    withContext(Dispatchers.IO_) { findSidecars(path, media.extraFiles) }
                } else {
                    media.extraFiles
                }
                return SystemFileMediaDataProvider(
                    path,
                    extraFiles.toMediampMediaExtraFiles(),
                    fileType = download.fileType,
                )
            }

            else -> throw UnsupportedMediaException(media)
        }
    }
}

// 只接受语言后缀，避免把 01.5 或 01.SP01 当作 01 的字幕。
private val languageSuffix = Regex("""[a-z]{2,3}(?:[-_][a-z]{2,4})*""")

private fun findSidecars(video: Path, existing: MediaExtraFiles): MediaExtraFiles {
    val directory = video.parent ?: return existing
    val siblings = try {
        directory.inSystem.list()
    } catch (_: IOException) {
        // 仅有文件读取权限时仍可播放视频。
        return existing
    }
    val stem = video.nameWithoutExtension
    val subtitles = siblings.mapNotNull { file ->
        if (!file.name.startsWith(stem, ignoreCase = true)) return@mapNotNull null
        val mimeType = when (file.extension.lowercase()) {
            "ass", "ssa" -> "text/x-ssa"
            "srt" -> "application/x-subrip"
            "vtt", "webvtt" -> "text/vtt"
            else -> return@mapNotNull null
        }
        val suffix = file.nameWithoutExtension.drop(stem.length)
        val language = if (suffix.isEmpty()) {
            null
        } else {
            if (suffix.first() !in "._- ") return@mapNotNull null
            when (val tag = suffix.drop(1).lowercase()) {
                "简中", "简体", "简体中文", "gb" -> "chs"
                "繁中", "繁体", "繁體", "繁体中文", "繁體中文", "big5" -> "cht"
                "日语" -> "jpn"
                "英语" -> "eng"
                "op", "ed", "sp", "ova", "oad", "pv" -> return@mapNotNull null
                else -> {
                    if (!languageSuffix.matches(tag)) return@mapNotNull null
                    tag.replace('_', '-')
                }
            }
        }
        if (!file.inSystem.isRegularFile()) return@mapNotNull null
        val path = if (currentPlatform() is Platform.Windows) file.toString().replace('\\', '/') else file.toString()
        val uri = "file:///${path.removePrefix("/").encodeURLPath(encodeEncoded = true)}"
        Subtitle(uri, mimeType, language, label = file.name)
    }
    if (subtitles.isEmpty()) return existing
    return MediaExtraFiles(existing.subtitles + subtitles.sortedBy { it.label })
}