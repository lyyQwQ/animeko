/*
 * Copyright (C) 2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.media

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LocalVideoBindingTest {
    @TempDir
    lateinit var dir: File

    private fun video(name: String) = dir.resolve(name).apply {
        parentFile.mkdirs()
        writeText("video")
    }.absolutePath

    @Test
    fun `folder includes only one package level and readable overrides`() = runTest {
        val first = video("season/01.MKV")
        val second = video("season/package/02.mp4")
        val extra = video("other/03.webm")
        video("season/package/deeper/04.mp4")
        video("season/01.ass")
        val binding = LocalVideoBinding(
            folder = dir.resolve("season").path,
            overrides = mapOf(11 to first, 13 to extra, 14 to dir.resolve("missing.mp4").path),
        )
        assertEquals(listOf(first, second, extra).sorted(), LocalVideoStore.scan(binding).sorted())
        val offline = binding.copy(folder = dir.resolve("offline").path)
        assertEquals(listOf(first, extra).sorted(), LocalVideoStore.scan(offline).sorted())
        assertEquals(emptyList(), LocalVideoStore.scan(offline.copy(overrides = emptyMap())))
    }

    @Test
    fun `explicit files exclude siblings and missing files`() = runTest {
        val selected = video("01.mkv")
        video("02.mkv")
        val extra = video("03.mkv")
        val binding = LocalVideoBinding(
            files = listOf(selected, dir.resolve("missing.mp4").path, video("notes.txt")),
            overrides = mapOf(13 to extra),
        )
        assertEquals(listOf(selected, extra), LocalVideoStore.scan(binding))
        assertFailsWith<IllegalArgumentException> { binding.copy(folder = dir.path) }
    }

    @Test
    fun `concurrent saves are independent and unlink leaves videos intact`() = runTest {
        val store = DesktopLocalVideoBindings(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { dir.resolve("bindings.preferences_pb") },
        )
        val file = video("01.mkv")
        val one = LocalVideoBinding(files = listOf(file), offset = -2, overrides = mapOf(42 to file))
        val two = LocalVideoBinding(folder = dir.path)
        assertNull(store.load(1))
        coroutineScope {
            launch { store.save(1, one) }
            launch { store.save(2, two) }
        }
        assertEquals(one, store.load(1))
        store.save(1, null)
        assertNull(store.load(1))
        assertEquals(two, store.load(2))
        assertEquals("video", File(file).readText())
    }
}
