package com.localmusic.asmr.core

/**
 * 文件名的自然序比较（TDD §7.6）。
 *
 * asmr 作品几乎全部以 `01_ 02_` 编号，用字符串比较会得到 `01 10 2` 这种乱序。
 * 这里把名字切成「数字段 / 文本段」逐段比，数字段按数值比，文本段忽略大小写。
 *
 * **全工程唯一的排序入口**：别处不要再写 `sortedBy { it.name }`。
 */
object FileNames {

    val NaturalOrder: Comparator<String> = Comparator { a, b -> compare(a, b) }

    fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var endA = i
                while (endA < a.length && a[endA].isDigit()) endA++
                var endB = j
                while (endB < b.length && b[endB].isDigit()) endB++

                val numA = trimLeadingZeros(a, i, endA)
                val numB = trimLeadingZeros(b, j, endB)
                // 位数不同直接比长度，避免超长数字转 Long 溢出
                if (numA.length != numB.length) return numA.length - numB.length
                val cmp = numA.compareTo(numB)
                if (cmp != 0) return cmp

                i = endA
                j = endB
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }

    /** 去掉前导 0，但至少保留一位（"000" → "0"） */
    private fun trimLeadingZeros(s: String, start: Int, end: Int): String {
        var k = start
        while (k < end - 1 && s[k] == '0') k++
        return s.substring(k, end)
    }
}
