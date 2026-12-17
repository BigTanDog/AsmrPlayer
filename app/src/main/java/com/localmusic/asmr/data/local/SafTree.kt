package com.localmusic.asmr.data.local

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract

/**
 * SAF 目录树的最小封装，**只做单层查询**。
 *
 * 只用 `DocumentsContract` + 单次 Cursor，**不用 `DocumentFile.listFiles()`**：
 * 后者每层要发多次 IPC，上千个文件会慢一个量级（TDD §7.3）。
 *
 * 递归求和放在 `LocalLibraryRepository`：那里有 children 缓存，
 * 放在这里会让每一层被读两遍（决定 003 复盘时发现的问题）。
 *
 * 所有方法都是阻塞 IO，调用方负责放进 `Dispatchers.IO`。
 */
class SafTree(
    private val resolver: ContentResolver,
    val treeUri: Uri,
) {

    val rootDocumentId: String get() = DocumentsContract.getTreeDocumentId(treeUri)

    fun documentUri(docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    /** 列一层，不递归 */
    fun children(parentDocId: String): List<LocalEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = ArrayList<LocalEntry>()
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: docId
                val mime = cursor.getString(2)
                val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                out += LocalEntry(
                    docId = docId,
                    name = name,
                    kind = mediaKindOf(name, isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR),
                    sizeBytes = size,
                    lastModified = modified,
                )
            }
        }
        return out
    }

    /** 面包屑首级用这个，**不要硬编码「内部存储」**——用户可能把 Music/ASMR 授权为根 */
    fun displayName(docId: String): String? {
        val uri = documentUri(docId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        resolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        return null
    }

    /**
     * 目录是否还在。空目录和「目录被删/被移走」都会让 children 返回空列表，
     * 只有查一次文档本身才能区分（PRD §11 要求这两种情况文案不同）。
     */
    fun exists(docId: String): Boolean {
        val uri = documentUri(docId)
        return try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { it.moveToFirst() } ?: false
        } catch (e: Exception) {
            false
        }
    }
}
