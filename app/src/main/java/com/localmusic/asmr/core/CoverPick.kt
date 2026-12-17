package com.localmusic.asmr.core

/**
 * 从作品根目录的一堆条目里挑封面（`decisions/008` 第 2 级）。
 *
 * 打分而不是"取第一个"：作品目录里常有 `特典/` 里导出的散图，
 * 随便取一张会把配角图当封面。纯函数，便于单测。
 */
object CoverPick {

    private val COVER_WORDS = listOf("cover", "封面", "表紙", "パッケージ")

    /**
     * @param names 候选文件名（已限定为图片）
     * @return 最像封面的那个的下标；没有候选时返回 -1
     */
    fun bestIndex(names: List<String>): Int {
        if (names.isEmpty()) return -1
        var bestIndex = 0
        var bestScore = Int.MIN_VALUE

        names.forEachIndexed { index, name ->
            val lower = name.lowercase()
            var score = 0
            // 明确叫 cover 的优先级最高
            if (COVER_WORDS.any { lower.contains(it) }) score += 100
            // 文件名带 RJ 号，通常是官方主图
            if (RJ_PATTERN.containsMatchIn(name)) score += 50
            // 没有别名的纯数字/散图排在后面
            if (index == 0) score += 5
            score -= name.length / 20      // 名字越短越可能是主图（弱权重）

            if (score > bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        return bestIndex
    }

    private val RJ_PATTERN = Regex("RJ\\d{5,}", RegexOption.IGNORE_CASE)
}
