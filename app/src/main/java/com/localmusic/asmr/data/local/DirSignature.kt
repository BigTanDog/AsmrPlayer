package com.localmusic.asmr.data.local

/**
 * 一层目录的"指纹"（PRD FR-L7 回前台自动刷新）。
 *
 * 只取 `(name, size, lastModified)` 三样：增删文件、改名、覆盖同名文件都会变。
 * **先按 docId 排序再算**：provider 返回顺序不保证稳定，不排序会把"顺序变了"
 * 误判成"内容变了"，每次回前台都白刷一遍。
 */
object DirSignature {

    fun of(entries: List<LocalEntry>): Long = entries
        .sortedBy { it.docId }
        .fold(SEED) { acc, entry ->
            var hash = acc
            hash = hash * 31 + entry.name.hashCode()
            hash = hash * 31 + entry.sizeBytes
            hash = hash * 31 + entry.lastModified
            hash
        }

    private const val SEED = 17L
}

/**
 * 列表展示与回前台指纹必须用同一份过滤（R15）。
 *
 * 以前 `LocalViewModel` 存的是 `visibleEntries` 的指纹，而 `freshSignature` 重算的是原始
 * `children`：目录里只要有一个 `.nomedia` / 台本，两侧永远不相等，每次回前台都全量刷新、
 * 清缓存、重新提取封面与时长。
 */
fun visibleSignature(entries: List<LocalEntry>): Long = DirSignature.of(visibleEntries(entries))
