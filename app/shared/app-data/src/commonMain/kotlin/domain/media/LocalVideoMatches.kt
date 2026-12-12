package me.him188.ani.app.domain.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.data.models.subject.SplitSeason
import me.him188.ani.app.domain.episode.SubjectEpisodeInfoBundle
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.utils.io.inSystem

/** 同一份扫描结果用于预览和选源。手动指定的文件失效时保留缺集，不能悄悄换成其他版本。 */
class LocalVideoMatches(
    val binding: LocalVideoBinding,
    val episodes: List<EpisodeInfo>,
    val files: List<String>,
    private val splitSeason: SplitSeason? = null,
) {
    private val candidates = LocalEpisodeMatcher.match(episodes, files, binding.offset, splitSeason)
    private val assigned = binding.overrides.values.toSet()

    fun choices(id: Int): List<String> {
        binding.overrides[id]?.let { return if (it in files) listOf(it) else emptyList() }
        val options = candidates[id].orEmpty()
        return if (assigned.isEmpty()) options else options.filterNot { it in assigned }
    }

    fun path(id: Int): String? = choices(id).singleOrNull()

    fun withBinding(binding: LocalVideoBinding, files: List<String> = this.files) =
        LocalVideoMatches(binding, episodes, files, splitSeason)

    val count = episodes.count { path(it.episodeId) != null }

    suspend fun media(id: Int) = path(id)?.let { path ->
        withContext(Dispatchers.Default) { DroppedFileMedia.create(Path(path).inSystem) }
    }

    companion object {
        suspend fun scan(binding: LocalVideoBinding, info: SubjectEpisodeInfoBundle): LocalVideoMatches {
            val files = LocalVideoStore.scan(binding)
            return withContext(Dispatchers.Default) {
                val episodes = info.subjectCollectionInfo.episodes.map { it.episodeInfo }.filter {
                    it.type == EpisodeType.MainStory || it.episodeId == info.episodeId || it.episodeId in binding.overrides
                }
                LocalVideoMatches(binding, episodes, files, info.seriesInfo.splitSeason)
            }
        }
    }
}
