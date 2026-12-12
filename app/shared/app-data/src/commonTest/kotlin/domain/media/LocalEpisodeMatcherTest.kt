/*
 * Copyright (C) 2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.media

import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.subject.SplitSeason
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalEpisodeMatcherTest {
    private val first = EpisodeInfo(101, EpisodeType.MainStory, sort = EpisodeSort(13), ep = EpisodeSort(1))
    private val second = EpisodeInfo(102, EpisodeType.MainStory, sort = EpisodeSort(14), ep = EpisodeSort(2))
    private val split = listOf(first, second)

    @Test
    fun `read only the file name`() {
        for (file in listOf(
            "[Group] Project K [01] [Ma10p_2160p][x265_flac_ass].mkv",
            "S01E01-[1080p][BDRIP][AV1.OPUS].mkv",
            "Series.S02E01.1080p.WEB-DL.mkv",
            "EP01.mp4", "第01话.mkv", "第01話.mkv", "Project - 01.mkv", "01.mkv",
            "[2024] Project [01v2].mkv", "[01] EP01.mkv",
        )) {
            assertEquals(1, LocalEpisodeMatcher.number("C:\\SP\\[13]\\$file"), file)
        }
        assertNull(LocalEpisodeMatcher.number("/EP02/Film.mkv"))
    }

    @Test
    fun `ambiguous numbers and extras are not movies either`() {
        for (file in listOf(
            "NCED2.mkv", "[NCOP] - 01.mkv", "SP01.mkv", "S00E01.mkv", "EP01 预告.mkv",
            "[01] [02].mkv", "EP01 - 02.mkv", "[01-12].mkv", "11.5.mkv", "EP02.mkv",
        )) {
            assertEquals(emptyMap(), LocalEpisodeMatcher.match(listOf(first), listOf(file)), file)
        }
    }

    @Test
    fun `ignore years resolutions and codecs`() {
        for (file in listOf(
            "2024.mkv", "[2025][720p].mkv", "Film - 1080.mkv", "[2160].mp4",
            "[Ma10p_2160p][x265_flac_ass].mkv", "Film [1920x1080][AV1.OPUS].mkv", "第2季.mkv",
        )) assertNull(LocalEpisodeMatcher.number(file), file)
    }

    @Test
    fun `choose one numbering for the folder and keep all editions`() {
        val versions = listOf("/a/01.mkv", "/b/EP01.mp4")
        val files = versions + listOf("13.mkv", "14.mkv")
        assertEquals(mapOf(101 to listOf("13.mkv"), 102 to listOf("14.mkv")), LocalEpisodeMatcher.match(split, files))
        assertEquals(mapOf(101 to versions), LocalEpisodeMatcher.match(split, versions))
        assertEquals(emptyMap(), LocalEpisodeMatcher.match(split, versions + "13.mkv"))
        assertEquals(mapOf(101 to versions), LocalEpisodeMatcher.match(split, files, offset = 0))
        assertEquals(mapOf(101 to listOf("14.mkv")), LocalEpisodeMatcher.match(split, files, offset = 13))
        assertEquals(mapOf(102 to versions), LocalEpisodeMatcher.match(split, versions, offset = -1))
    }

    @Test
    fun `combined season maps the second part after the first eleven episodes`() {
        val season = SplitSeason(
            listOf(
                SplitSeason.Part(1, emptyList(), emptyList(), firstSort = 1, episodeCount = 11),
                SplitSeason.Part(2, emptyList(), emptyList(), firstSort = 12, episodeCount = 12),
            ),
            selfIndex = 1, baseNames = emptyList(),
        )
        val episodes = (1..12).map { EpisodeInfo(it, EpisodeType.MainStory, sort = EpisodeSort(11 + it), ep = EpisodeSort(it)) }
        val files = (1..24).map { "S01E$it.mkv" } + listOf("NCED.mkv", "NCED2.mkv")
        val matches = LocalVideoMatches(LocalVideoBinding(files = files), episodes, files, season)
        assertEquals("S01E12.mkv", matches.path(1))
        assertEquals("S01E23.mkv", matches.path(12))
        assertEquals("S01E1.mkv", matches.withBinding(matches.binding.copy(offset = 0)).path(1))
    }

    @Test
    fun `skip competing episodes and special episodes`() {
        val overlapping = listOf(first, second.copy(ep = EpisodeSort(13)))
        assertEquals(emptyMap(), LocalEpisodeMatcher.match(overlapping, listOf("13.mkv")))
        val duplicate = listOf(first, second.copy(ep = first.ep))
        assertEquals(emptyMap(), LocalEpisodeMatcher.match(duplicate, listOf("01.mkv")))
        val episodes = listOf(
            first.copy(ep = null), second.copy(type = EpisodeType.SP, sort = first.sort),
            second.copy(sort = EpisodeSort("13.5")), second.copy(ep = EpisodeSort("1.5")),
        )
        assertEquals(mapOf(101 to listOf("13.mkv")), LocalEpisodeMatcher.match(episodes, listOf("13.mkv", "02.mkv")))
    }

    @Test
    fun `only an unnumbered single movie may match by elimination`() {
        val film = listOf("Film (2024) [1080p].mkv")
        assertEquals(mapOf(101 to film), LocalEpisodeMatcher.match(listOf(first), film))
        assertEquals(emptyMap(), LocalEpisodeMatcher.match(split, film))
        assertEquals(emptyMap(), LocalEpisodeMatcher.match(listOf(first), film + "Film 2.mkv"))
        assertEquals(emptyMap(), LocalEpisodeMatcher.match(listOf(first.copy(type = EpisodeType.SP)), film))
    }
}
