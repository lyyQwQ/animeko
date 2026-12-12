/*
 * Copyright (C) 2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.media

import kotlinx.serialization.Serializable

/** 一个条目关联一个目录或一组文件. [overrides] 按剧集 ID 指定文件, 可以位于关联目录之外. */
@Serializable
data class LocalVideoBinding(
    val folder: String? = null,
    val files: List<String> = emptyList(),
    val offset: Int? = null,
    val overrides: Map<Int, String> = emptyMap(),
) {
    init {
        require((folder != null) xor files.isNotEmpty())
        require(folder == null || folder.isNotBlank())
    }
}

/**
 * 桌面端本机关联. 其他平台读取返回 null, 扫描返回空列表, 保存无操作.
 * 桌面端存储读写失败或记录损坏抛出 IOException, 协程取消正常传播.
 */
expect object LocalVideoStore {
    /** 未关联时返回 null. 文件暂时离线不影响读取关联. */
    suspend fun load(subjectId: Int): LocalVideoBinding?

    /** 原子替换指定条目的关联. null 仅解除关联, 不操作媒体文件. */
    suspend fun save(subjectId: Int, binding: LocalVideoBinding?)

    /** 返回去重的可读视频绝对路径。目录不可用时仍保留可读的手动指定文件。 */
    suspend fun scan(binding: LocalVideoBinding): List<String>
}
