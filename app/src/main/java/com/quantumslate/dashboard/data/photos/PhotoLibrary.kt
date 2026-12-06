package com.quantumslate.dashboard.data.photos

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.quantumslate.dashboard.data.local.PreferencesManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Photos from one folder the user picked with the system folder picker.
 *
 * Nothing is copied or uploaded, and no storage permission is needed: the picker grants access
 * to that folder alone, which is kept across restarts ("persisted"). Removing the folder in
 * Settings gives the access back.
 */
@Singleton
class PhotoLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: PreferencesManager
) {
    private var cachedFor: String? = null
    private var cachedAt = 0L
    private var cached: List<Uri> = emptyList()

    val folderUri: Uri? get() = preferences.getPhotoFolder()?.let(Uri::parse)

    /** Still allowed to read the folder — access can be revoked, or the folder deleted. */
    fun hasAccess(uri: Uri? = folderUri): Boolean = uri != null &&
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    /** Keeps read access to [uri] across restarts and remembers it. */
    fun choose(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        folderUri?.takeIf { it != uri }?.let { release(it) }
        preferences.savePhotoFolder(uri.toString())
        cachedFor = null
    }

    fun clear() {
        folderUri?.let { release(it) }
        preferences.savePhotoFolder(null)
        cached = emptyList()
        cachedFor = null
    }

    private fun release(uri: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** "Holiday 2025" from the folder's document id ("primary:Pictures/Holiday 2025"). */
    fun folderName(uri: Uri? = folderUri): String? = uri?.let {
        runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull()
            ?.substringAfter(':')?.substringAfterLast('/')?.ifBlank { "Device storage" }
    }

    /**
     * Image files in the folder and one level of subfolders, shuffled. Re-listed at most every
     * half hour, so photos added to the folder appear without a restart.
     */
    suspend fun photos(now: Long = System.currentTimeMillis()): List<Uri> = withContext(Dispatchers.IO) {
        val tree = folderUri ?: return@withContext emptyList()
        if (!hasAccess(tree)) return@withContext emptyList()
        if (cachedFor == tree.toString() && now - cachedAt < RELIST_MS) return@withContext cached

        val found = mutableListOf<Uri>()
        fun walk(documentId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            runCatching {
                context.contentResolver.query(
                    children,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE),
                    null, null, null
                )?.use { c ->
                    while (c.moveToNext() && found.size < MAX_PHOTOS) {
                        val id = c.getString(0)
                        val mime = c.getString(1).orEmpty()
                        when {
                            mime.startsWith("image/") -> found += DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            mime == DocumentsContract.Document.MIME_TYPE_DIR && depth < 1 -> walk(id, depth + 1)
                        }
                    }
                }
            }
        }
        runCatching { walk(DocumentsContract.getTreeDocumentId(tree), 0) }

        cached = found.shuffled()
        cachedFor = tree.toString()
        cachedAt = now
        cached
    }

    private companion object {
        const val RELIST_MS = 30 * 60_000L
        const val MAX_PHOTOS = 500
    }
}
