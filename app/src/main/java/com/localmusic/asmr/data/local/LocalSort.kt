package com.localmusic.asmr.data.local

import com.localmusic.asmr.core.FileNames

/**
 * 列表排序与过滤，**纯函数**，可直接单测（决定 001 复盘：这部分以前埋在 ViewModel 里没法测）。
 *
 * 顺序：文件夹在前、文件在后，组内按自然序（PRD FR-L4 / TDD §7.6）。
 * 排序错了在真机上很难一眼看出来（`01 10 2` 看着也像"有序"），所以必须有测试盯着。
 */
fun sortEntries(entries: List<LocalEntry>): List<LocalEntry> = entries.sortedWith(
    compareBy<LocalEntry> { if (it.kind == MediaKind.FOLDER) 0 else 1 }
        .thenComparator { a, b -> FileNames.compare(a.name, b.name) }
)

/**
 * 过滤掉播放器里没有任何操作可做的条目（`.nomedia`、`台本.txt` 之类）。
 *
 * 图片与字幕保留：它们在作品目录里是真实内容，写清副标题比悄悄藏起来诚实。
 */
fun visibleEntries(entries: List<LocalEntry>): List<LocalEntry> =
    entries.filter { it.kind != MediaKind.OTHER }
