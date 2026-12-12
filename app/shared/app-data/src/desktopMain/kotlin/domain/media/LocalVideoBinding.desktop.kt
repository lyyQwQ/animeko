/*
 * Copyright (C) 2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.media

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.him188.ani.app.platform.currentAniBuildConfig
import me.him188.ani.utils.io.toKtPath
import me.him188.ani.utils.platform.Platform
import me.him188.ani.utils.platform.currentPlatformDesktop
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

actual object LocalVideoStore {
    private val bindings by lazy {
        DesktopLocalVideoBindings(PreferenceDataStoreFactory.create { localBindingFile() })
    }

    actual suspend fun load(subjectId: Int): LocalVideoBinding? = bindings.load(subjectId)

    actual suspend fun save(subjectId: Int, binding: LocalVideoBinding?) = bindings.save(subjectId, binding)

    actual suspend fun scan(binding: LocalVideoBinding): List<String> = withContext(Dispatchers.IO) {
        val videos = linkedSetOf<File>()
        fun addVideo(file: File) {
            ensureActive()
            if (DroppedFileMedia.isVideoFile(file.toKtPath()) && file.isFile && file.canRead()) {
                videos.add(file.absoluteFile)
            }
        }

        if (binding.folder != null) {
            val folder = File(binding.folder).absoluteFile.normalize()
            val entries = if (folder.parentFile == null) emptyArray() else folder.listFiles().orEmpty()
            for (entry in entries) {
                ensureActive()
                // 仅进入一层下载包, 不跟随目录链接.
                if (Files.isDirectory(entry.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    entry.listFiles()?.forEach(::addVideo)
                } else {
                    addVideo(entry)
                }
            }
        } else {
            binding.files.forEach { addVideo(File(it)) }
        }
        binding.overrides.values.forEach { addVideo(File(it)) }
        videos.map { it.path }
    }
}

// Windows 应用数据目录使用 Roaming, 本机路径单独存到 Local.
private fun localBindingFile(): File {
    val testDir = System.getenv("ANIMEKO_DESKTOP_TEST_DATA_DIR")?.takeIf { it.isNotBlank() }
    val name = if (currentAniBuildConfig.isDebug) "Ani-debug" else "Ani"
    val dir = if (testDir != null) {
        File(testDir, "data")
    } else {
        when (currentPlatformDesktop()) {
            is Platform.Windows -> {
                val local = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                    ?: throw IOException("Local app data unavailable")
                File(local, "Him188/$name")
            }
            is Platform.MacOS -> File(System.getProperty("user.home"), "Library/Application Support/me.Him188.$name")
            is Platform.Linux -> {
                val local = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                    ?: "${System.getProperty("user.home")}/.local/share"
                File(local, name)
            }
        }
    }
    return dir.resolve("local-video-bindings.preferences_pb")
}

internal class DesktopLocalVideoBindings(private val store: DataStore<Preferences>) {
    suspend fun load(subjectId: Int): LocalVideoBinding? {
        val value = store.data.first()[stringPreferencesKey(subjectId.toString())] ?: return null
        return try {
            Json.decodeFromString<LocalVideoBinding>(value)
        } catch (_: IllegalArgumentException) {
            // 反序列化异常可能包含用户路径.
            throw IOException("Invalid local video binding")
        }
    }

    suspend fun save(subjectId: Int, binding: LocalVideoBinding?) {
        val key = stringPreferencesKey(subjectId.toString())
        store.edit { preferences ->
            if (binding == null) {
                preferences.remove(key)
            } else {
                preferences[key] = Json.encodeToString(LocalVideoBinding.serializer(), binding)
            }
        }
    }
}
