package com.localmusic.asmr.feature.local

/**
 * 面包屑的纯逻辑。抽出来是为了能单测：
 * 「返回上一级」和「跳到第 N 级」都只有两三行，但边界（根目录、点当前级）最容易写错。
 */
object CrumbTrail {

    /** 返回上一级；已在根目录返回 null */
    fun up(crumbs: List<Crumb>): List<Crumb>? =
        if (crumbs.size <= 1) null else crumbs.dropLast(1)

    /** 跳到第 [index] 级（含该级）；点的是当前级或越界则返回 null，不重新加载 */
    fun to(crumbs: List<Crumb>, index: Int): List<Crumb>? =
        if (index < 0 || index >= crumbs.lastIndex) null else crumbs.subList(0, index + 1).toList()
}
