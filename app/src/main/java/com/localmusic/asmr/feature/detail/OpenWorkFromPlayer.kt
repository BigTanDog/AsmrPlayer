package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.playback.PlaybackIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 播放页点标题 → 打开该作品的详情页（R20）。
 *
 * 顺序照用户口径：**先**把详情页放进下层（`onResult` 里赋值），**再**由调用方收起播放页，
 * 看到的是"播放页下拉、后面已经是详情页"，而不是先回列表再跳一次。
 *
 * 返回 null 表示这条**没有详情页可开**（本地曲目 / 拼不出作品 id）——
 * 调用方据此不挂点击，标题保持"点了没反应"的原样（`decisions/046`）。
 *
 * 单独成文件的两个理由：① `ShellScreen` 已贴着 20KB 单文件基线，那边只留一行调用；
 * ② `PlaybackIds.workIdOfMedia` 这个反解规则要能单测。
 *
 * @param onResult 拿到详情（成功）或 null（失败，网络/接口问题）
 */
internal fun openWorkFromPlayer(
    scope: CoroutineScope,
    api: AsmrApi,
    mediaId: String?,
    /** 已经打开着的详情（同一个作品就直接复用，不重复打接口） */
    current: WorkDto?,
    onResult: (WorkDto?) -> Unit,
): (() -> Unit)? {
    val workId = PlaybackIds.workIdOfMedia(mediaId) ?: return null
    return {
        if (current != null && current.id == workId) {
            onResult(current)
        } else {
            scope.launch {
                onResult(runCatching { api.work(workId) }.getOrNull())
            }
        }
    }
}
