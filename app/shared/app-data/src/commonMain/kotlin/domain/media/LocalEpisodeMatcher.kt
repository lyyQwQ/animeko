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
import me.him188.ani.app.domain.media.selector.filter.integerOrNull
import me.him188.ani.datasources.api.EpisodeType

object LocalEpisodeMatcher {
    private val extra = Regex(
        """预告|預告|予告|特典|番外|特别篇|特別篇|(?:^|[^a-z])(?:ncop|nced|op|ed|sp|special|ova|oad|pv|cm|trailer|preview|s0+e)(?![a-z])""",
        RegexOption.IGNORE_CASE,
    )

    // 发布标题解析器会择一保留集号；本地文件需要识别互相矛盾的标记，不能任选一个。
    private val episode = Regex(
        """(?:^|[\[【-]\s*|(?:^|[^a-z0-9])(?:s\d+e|ep)\s*|第\s*(?=\d+[话話集]))(\d{1,4})(?:v\d+)?[话話集]?(?![a-z0-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val rangeOrFraction = Regex("""(?:\.|\s*[-~+&～]\s*)\d+(?![a-z0-9])""", RegexOption.IGNORE_CASE)

    fun number(path: String): Int? = parse(path, unnumbered = null)

    private fun parse(path: String, unnumbered: Int?): Int? {
        val name = path.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.').trim()
        if (extra.containsMatchIn(name)) return null
        var result: Int? = null
        for (match in episode.findAll(name)) {
            val value = match.groupValues[1].toInt()
            when (value) {
                in 1900..2099, 480, 720, 1080, 2160, 4320 -> continue
            }
            if (rangeOrFraction.matchesAt(name, match.range.last + 1)) return null
            if (result != null && result != value) return null
            result = value
        }
        return result ?: unnumbered
    }

    /** 同一组文件统一使用条目内或连续集号；显式指定 [offset] 时文件号为条目内集号加偏移。 */
    fun match(
        episodes: List<EpisodeInfo>,
        files: List<String>,
        offset: Int? = null,
        splitSeason: SplitSeason? = null,
    ): Map<Int, List<String>> {
        if (episodes.isEmpty() || files.isEmpty()) return emptyMap()
        val byEp = mutableMapOf<Int, Int?>()
        val bySort = mutableMapOf<Int, Int?>()
        for (episode in episodes) {
            if (episode.type != EpisodeType.MainStory) continue
            val sort = episode.sort.integerOrNull() ?: continue
            val ep = (episode.ep ?: episode.sort).integerOrNull() ?: continue
            byEp.index(ep + (offset ?: 0), episode.episodeId)
            if (offset == null) bySort.index(sort, episode.episodeId)
        }
        if (byEp.isEmpty()) return emptyMap()

        val movie = if (offset == null && episodes.size == 1 && files.size == 1) byEp.keys.single() else null
        val candidates = mutableMapOf<Int, MutableList<String>>()
        for (file in files) {
            val number = parse(file, unnumbered = movie) ?: continue
            candidates.getOrPut(number) { mutableListOf() }.add(file)
        }
        // 整季合集同时覆盖前后两段的集号。按服务端的分段信息定位后半，不把 E01 当成后半第一集。
        if (offset == null && splitSeason != null && splitSeason.selfIndex > 0 &&
            splitSeason.previousPartsExtraEntryCount == 0 &&
            candidates.size > splitSeason.self.episodeCount &&
            (1..splitSeason.parts.sumOf { it.episodeCount }).all { it in candidates }
        ) {
            return buildMap {
                for ((sort, id) in bySort) {
                    if (id != null) candidates[splitSeason.seasonNumberOf(sort)]?.let { put(id, it) }
                }
            }
        }
        val epHits = candidates.keys.count { byEp[it] != null }
        val sortHits = candidates.keys.count { bySort[it] != null }
        return buildMap {
            for ((number, paths) in candidates) {
                val id = when {
                    epHits > sortHits -> byEp[number]
                    epHits < sortHits -> bySort[number]
                    else -> byEp[number]?.takeIf { it == bySort[number] }
                }
                if (id != null) put(id, paths)
            }
        }
    }

    private fun MutableMap<Int, Int?>.index(number: Int, id: Int) {
        this[number] = if (number in this) null else id
    }
}
