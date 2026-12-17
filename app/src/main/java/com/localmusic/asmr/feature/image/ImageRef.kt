package com.localmusic.asmr.feature.image

import androidx.annotation.Keep

/**
 * 一张可以被全屏查看的图。**本地与在线共用这一个模型**，查看器里不需要分支。
 *
 * [model] 直接喂给 Coil：本地是 `content://`（SAF），在线是 `https://`（走共享 OkHttpClient）。
 * [downloadUrl] 为 null 表示"它已经在本地了"，长按动作条给的是「另存一份…」而不是「保存到…」。
 *
 * `@Keep` + 可空默认值：它要经 Gson 存进 `rememberSaveable`（转屏后查看器还开着，坑 22），
 * R8 会把没有引用的字段裁掉，裁了就等于转屏后图片全空。
 */
@Keep
data class ImageRef(
    val title: String = "",
    val model: String = "",
    val downloadUrl: String? = null,
    val sizeBytes: Long = 0L,
    /**
     * 稳定标识：本地是 `docId`，在线是 `hash`。
     *
     * 存在的理由很具体——点列表里第 7 张图时，要通过它算出"在这一批里的下标"。
     * 用 `model.endsWith(docId)` 那种办法会在文件名含特殊字符时失配。
     */
    val key: String = "",
) {
    val isLocal: Boolean get() = model.startsWith("content://")
}
