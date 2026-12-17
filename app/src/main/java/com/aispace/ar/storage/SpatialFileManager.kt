package com.aispace.ar.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

enum class SpatialFileCategory(val label: String) {
    DOCUMENTS("Documents"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    DOWNLOADS("Downloads")
}

data class SpatialFileItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: SpatialFileCategory
)

class SpatialFileManager(private val context: Context) {

    fun inspectPickedUri(uri: Uri, defaultCategory: SpatialFileCategory): SpatialFileItem {
        var name = uri.lastPathSegment ?: "File"
        var size = 0L
        val mime = context.contentResolver.getType(uri) ?: "*/*"
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return SpatialFileItem(
            uri = uri,
            name = name,
            mimeType = mime,
            sizeBytes = size,
            category = inferCategory(mime, defaultCategory)
        )
    }

    fun listDirectoryTree(treeUri: Uri): List<SpatialFileItem> {
        val results = mutableListOf<SpatialFileItem>()
        runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    val name = c.getString(1) ?: "Item"
                    val mime = c.getString(2) ?: "*/*"
                    val size = c.getLong(3)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    results.add(
                        SpatialFileItem(
                            uri = itemUri,
                            name = name,
                            mimeType = mime,
                            sizeBytes = size,
                            category = inferCategory(mime, SpatialFileCategory.DOCUMENTS)
                        )
                    )
                }
            }
        }
        return results.take(60)
    }

    fun openFile(uri: Uri, mimeType: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun inferCategory(mime: String, fallback: SpatialFileCategory): SpatialFileCategory {
        return when {
            mime.startsWith("image/") -> SpatialFileCategory.IMAGES
            mime.startsWith("video/") -> SpatialFileCategory.VIDEOS
            mime.contains("pdf") || mime.startsWith("text/") || mime.contains("document") -> SpatialFileCategory.DOCUMENTS
            else -> fallback
        }
    }
}
