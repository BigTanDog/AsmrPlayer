package com.localmusic.asmr.data.progress

/**
 * 进度记录的上限与淘汰策略（PRD §6.4 / 父计划 C1）。
 *
 * 为什么是 2000：一个 ASMR 作品常有 20–40 轨，500 条只够十几个作品，
 * 重度使用两三天就把旧的挤掉，"进度记忆"会莫名其妙失效。
 *
 * 抽成纯函数是为了能真的测「2001 条时淘汰哪一条」——
 * 这段逻辑埋在 DataStore 的 `edit{}` 里时，只能靠手工造 2000 条记录才验得了。
 */
object ProgressTrim {

    const val MAX_RECORDS = 2000

    /**
     * 返回**需要删除**的 mediaId。
     *
     * 排序规则：`updatedAt` 新的在前；时间相同时按 mediaId 升序，保证结果稳定
     * （不稳定排序会让同一批数据两次淘汰出不同结果，排查时没法复现）。
     */
    fun evict(records: List<ProgressRecord>, max: Int = MAX_RECORDS): List<String> {
        if (max < 0) return records.map { it.mediaId }
        if (records.size <= max) return emptyList()
        return records
            .sortedWith(compareByDescending<ProgressRecord> { it.updatedAt }.thenBy { it.mediaId })
            .drop(max)
            .map { it.mediaId }
    }
}
