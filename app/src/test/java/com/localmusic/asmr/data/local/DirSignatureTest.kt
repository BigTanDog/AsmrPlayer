package com.localmusic.asmr.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 回前台自动刷新的判据（PRD FR-L7）。
 *
 * 两个方向都要测：
 * - **该变的要变**：漏判 = 拷进来的文件永远不出现；
 * - **不该变的不能变**：误判 = 每次回前台都重新遍历，1000 项的目录会明显卡一下。
 */
class DirSignatureTest {

    private fun entry(
        name: String,
        size: Long = 1_000L,
        modified: Long = 100L,
        docId: String = name,
        kind: MediaKind = MediaKind.AUDIO,
    ) = LocalEntry(docId = docId, name = name, kind = kind, sizeBytes = size, lastModified = modified)

    @Test
    fun sameContentSameOrderIsStable() {
        val a = listOf(entry("01.mp3"), entry("02.mp3"))
        assertEquals(DirSignature.of(a), DirSignature.of(a))
    }

    @Test
    fun providerOrderDoesNotMatter() {
        val a = listOf(entry("01.mp3"), entry("02.mp3"), entry("03.mp3"))
        val shuffled = listOf(a[2], a[0], a[1])
        assertEquals(DirSignature.of(a), DirSignature.of(shuffled))
    }

    @Test
    fun addedEntryChangesSignature() {
        val before = listOf(entry("01.mp3"))
        val after = before + entry("02.mp3")
        assertNotEquals(DirSignature.of(before), DirSignature.of(after))
    }

    @Test
    fun removedEntryChangesSignature() {
        assertNotEquals(
            DirSignature.of(listOf(entry("01.mp3"), entry("02.mp3"))),
            DirSignature.of(listOf(entry("01.mp3"))),
        )
    }

    @Test
    fun renameChangesSignature() {
        assertNotEquals(
            DirSignature.of(listOf(entry("01.mp3"))),
            DirSignature.of(listOf(entry("01 改名.mp3"))),
        )
    }

    @Test
    fun overwrittenFileChangesSignature() {
        // 同名覆盖：name 一样，size 与 mtime 会变
        assertNotEquals(
            DirSignature.of(listOf(entry("01.mp3", size = 1_000L))),
            DirSignature.of(listOf(entry("01.mp3", size = 2_000L))),
        )
        assertNotEquals(
            DirSignature.of(listOf(entry("01.mp3", modified = 100L))),
            DirSignature.of(listOf(entry("01.mp3", modified = 200L))),
        )
    }

    @Test
    fun emptyDirectoryHasSignature() {
        // 空目录也要有确定的指纹：否则"从空变满"会拿 null 比不出变化
        assertEquals(DirSignature.of(emptyList()), DirSignature.of(emptyList()))
        assertNotEquals(DirSignature.of(emptyList()), DirSignature.of(listOf(entry("01.mp3"))))
    }

    @Test
    fun nonVisibleFilesDoNotChangeVisibleSignature() {
        // R15：列表不展示的 .nomedia / 台本.txt 不能让回前台刷新恒判"目录变了"。
        // LocalViewModel 与 LocalLibraryRepository 都必须走 visibleSignature，
        // 否则两边一个过滤、一个不过滤，每次 ON_RESUME 都会全量刷新。
        val audio = entry("01.mp3")
        val hidden = entry(".nomedia", kind = MediaKind.OTHER)
        val script = entry("台本.txt", kind = MediaKind.OTHER)

        assertEquals(
            visibleSignature(listOf(audio)),
            visibleSignature(listOf(audio, hidden, script)),
        )
        // 真正展示的文件变了仍然要能发现
        assertNotEquals(
            visibleSignature(listOf(audio)),
            visibleSignature(listOf(audio, entry("02.mp3"))),
        )
    }
}
