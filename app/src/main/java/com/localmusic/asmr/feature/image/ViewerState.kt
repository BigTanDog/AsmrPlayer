package com.localmusic.asmr.feature.image

import androidx.annotation.Keep

/**
 * 查看器的可保存状态：整批图 + 当前下标。
 *
 * 为什么要 `rememberSaveable`：转屏会重建 Activity，用 `remember` 的话视图直接关掉、
 * 退回列表——这是本项目第二次踩（坑 22，详情页当时也是这么掉的）。
 *
 * 用 Gson 存成字符串而不是 Parcelable：`ImageRef` 是纯数据类，没必要为了转屏再加一个接口；
 * 代价是必须 `@Keep`，否则 R8 裁掉字段后转屏就是一批空图。
 */
@Keep
data class ViewerState(
    val items: List<ImageRef> = emptyList(),
    val index: Int = 0,
)
