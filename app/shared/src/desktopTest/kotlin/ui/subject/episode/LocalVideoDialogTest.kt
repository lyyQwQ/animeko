package me.him188.ani.app.ui.subject.episode

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import me.him188.ani.app.data.models.episode.EpisodeInfo
import me.him188.ani.app.domain.media.LocalVideoBinding
import me.him188.ani.app.domain.media.LocalVideoMatches
import me.him188.ani.app.ui.foundation.ProvideCompositionLocalsForPreview
import me.him188.ani.app.ui.framework.runAniComposeUiTest
import me.him188.ani.datasources.api.EpisodeSort
import me.him188.ani.datasources.api.EpisodeType
import me.him188.ani.utils.platform.annotations.TestOnly
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, TestOnly::class)
class LocalVideoDialogTest {
    private val episodes = (1..2).map { EpisodeInfo(it, EpisodeType.MainStory, sort = EpisodeSort(it)) }

    @Test
    fun `missing episode can use automatic matching without replacing the link`() = runAniComposeUiTest {
        val draft = LocalVideoMatches(LocalVideoBinding(folder = "offline"), episodes, emptyList())
        var requests = 0
        setContent {
            ProvideCompositionLocalsForPreview {
                LocalVideoDialog(
                    draft, 2, linked = true, saving = false, onChange = {}, onFolder = {}, onRescan = {},
                    onApply = { error("Must keep existing link") }, onAutoSelect = { requests++ }, onDismiss = {},
                )
            }
        }
        onNodeWithTag("local-apply").assertIsNotEnabled()
        onNodeWithTag("local-auto").performClick()
        runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun `conflicting editions require choosing a file before playback`() = runAniComposeUiTest {
        val files = listOf("EP01.mkv", "EP01.mp4")
        var applied: LocalVideoMatches? = null
        setContent {
            ProvideCompositionLocalsForPreview {
                var draft by remember { mutableStateOf(LocalVideoMatches(LocalVideoBinding(files = files), episodes, files)) }
                LocalVideoDialog(
                    draft, 1, linked = false, saving = false, onChange = { draft = it }, onFolder = {}, onRescan = {},
                    onApply = { applied = it }, onAutoSelect = null, onDismiss = {},
                )
            }
        }
        onNodeWithTag("local-apply").assertIsNotEnabled()
        onNodeWithText("EP01.mp4").performClick()
        onNodeWithTag("local-apply").performClick()
        runOnIdle { assertEquals("EP01.mp4", applied?.binding?.overrides?.get(1)) }
    }

    @Test
    fun `aligning a chosen episode previews the next file before applying`() = runAniComposeUiTest {
        val files = listOf("EP13.mkv", "EP14.mkv")
        val binding = LocalVideoBinding(files = files, overrides = mapOf(1 to files.first()))
        var applied: LocalVideoMatches? = null
        setContent {
            ProvideCompositionLocalsForPreview {
                var draft by remember { mutableStateOf(LocalVideoMatches(binding, episodes, files)) }
                LocalVideoDialog(draft, 1, linked = false, saving = false, onChange = { draft = it },
                    onFolder = {}, onRescan = {}, onApply = { applied = it }, onAutoSelect = {}, onDismiss = {})
            }
        }
        onNodeWithText("EP14.mkv").assertDoesNotExist()
        onNodeWithTag("local-align-1").performClick()
        onNodeWithText("EP14.mkv").assertIsDisplayed()
        onNodeWithTag("local-apply").performClick()
        runOnIdle {
            assertEquals(12, applied?.binding?.offset)
            assertEquals("EP14.mkv", applied?.path(2))
        }
    }
}
