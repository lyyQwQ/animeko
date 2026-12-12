/*
 * Copyright (C) 2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.media.resolver

import kotlinx.coroutines.test.runTest
import me.him188.ani.app.domain.media.DroppedFileMedia
import me.him188.ani.datasources.api.CachedMedia
import me.him188.ani.datasources.api.DefaultMedia
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.MediaExtraFiles
import me.him188.ani.datasources.api.Subtitle
import me.him188.ani.utils.io.inSystem
import me.him188.ani.utils.io.toKtPath
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalFileMediaResolverTest {
    @TempDir
    lateinit var dir: File

    private val episode = EpisodeMetadata("第1集", EpisodeSort(1), EpisodeSort(1))

    @Test
    fun `loads only matching sidecars and preserves special characters in paths`() = runTest {
        val stem = "动画 #1%20.01"
        val video = dir.resolve("$stem.mkv").apply { createNewFile() }
        val expected = mapOf("$stem.SRT" to null, "$stem.CHS.ass" to "chs", "$stem.zh-Hant.vtt" to "zh-hant")
        val unrelated = listOf("${stem}0.ass", "$stem.5.ass", "$stem.SP01.srt", "$stem.OP.ass", "$stem.txt", "02.ass")
        for (name in expected.keys + unrelated) {
            dir.resolve(name).createNewFile()
        }
        dir.resolve("$stem.en.ssa").mkdir()

        val media = DroppedFileMedia.create(video.toKtPath().inSystem)
        val subtitles = LocalFileMediaResolver().resolve(media, episode).extraFiles.subtitles
        assertEquals(expected, subtitles.associate { File(URI(it.uri)).name to it.language })
    }

    @Test
    fun `other local sources keep only their explicit subtitles`() = runTest {
        val video = dir.resolve("01.mkv").apply { createNewFile() }
        dir.resolve("01.ass").createNewFile()
        val origin = (DroppedFileMedia.create(video.toKtPath().inSystem) as DefaultMedia).copy(
            extraFiles = MediaExtraFiles(listOf(Subtitle("https://example.org/01.vtt"))),
        )
        val media = CachedMedia(origin, "local-cache", origin.download)
        val subtitles = LocalFileMediaResolver().resolve(media, episode).extraFiles.subtitles
        assertEquals("https://example.org/01.vtt", subtitles.single().uri)
    }
}
