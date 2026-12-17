package com.localmusic.asmr.data.local

/**
 * 目录内搜索（PRD FR-L8 / TDD §7.7）。
 *
 * 规则只有一条：**大小写不敏感的子串匹配**。
 * 不做拼音首字母——本地文件名多是日文/中文，拼音没有意义（TDD §7.7 明确排除）。
 *
 * 抽成纯函数是为了能单测：这段逻辑放在 ViewModel 里，一旦写成前缀匹配，
 * 搜「03」找不到「Track03」这类问题只能靠手点才发现。
 */
object LocalSearch {

    fun matches(name: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return name.contains(q, ignoreCase = true)
    }

    /** 空查询返回原列表（等价于"没在搜索"），不返回空表 */
    fun filter(entries: List<LocalEntry>, query: String): List<LocalEntry> {
        if (query.isBlank()) return entries
        return entries.filter { matches(it.name, query) }
    }
}
