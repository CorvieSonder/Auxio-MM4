/*
 * Copyright (c) 2026 Auxio Project
 * PlaylistDocuments.kt is part of Auxio.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
 
package org.oxycblt.auxio.music.tree

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

/** A file or folder inside a document tree picked with the system folder picker. */
data class PlaylistDocument(val id: String, val name: String, val isFolder: Boolean)

/** Helpers for reading and cleaning playlist folders in a document tree. */
object PlaylistDocuments {
    private val PROJECTION =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

    /**
     * The files and folders directly inside the folder [folderId] of the tree [treeUri].
     *
     * @throws IOException If the folder cannot be read, so that it is not taken for an empty one.
     */
    fun listChildren(
        resolver: ContentResolver,
        treeUri: Uri,
        folderId: String,
    ): List<PlaylistDocument> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)
        val entries = mutableListOf<PlaylistDocument>()
        val result =
            resolver.query(uri, PROJECTION, null, null, null)
                ?: throw IOException("Unable to list $folderId")
        result.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val isFolder = cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                entries.add(PlaylistDocument(id, name, isFolder))
            }
        }
        return entries
    }

    /** The display name of the document at [uri]. */
    fun queryName(resolver: ContentResolver, uri: Uri): String? =
        resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(1) else null
        }

    /**
     * Find the file or folder called [name] to write to it again.
     *
     * The storage of a phone does not tell upper and lower case apart, so creating "rock" next to
     * "Rock" would give "rock (1)". Other storages do, so the exact name goes first.
     *
     * @param documents Where to look.
     * @param used The IDs of the ones that were already written to.
     */
    fun findUnused(
        documents: List<PlaylistDocument>,
        name: String,
        isFolder: Boolean,
        used: Set<String>,
    ): PlaylistDocument? {
        val unused = documents.filter { it.isFolder == isFolder && it.id !in used }
        return unused.find { it.name == name }
            ?: unused.find { it.name.equals(name, ignoreCase = true) }
    }

    /**
     * Remove the playlist files inside the folder [folderId], and its sub-folders that are empty
     * afterwards. Other files, and the folders holding them, are kept.
     *
     * @param keep The IDs of files and folders to keep.
     * @param onRefused Called with the name of each file or folder that could not be removed. If
     *   null, the first one that throws ends this with its exception.
     * @return Whether the folder itself is empty afterwards.
     */
    fun clean(
        resolver: ContentResolver,
        treeUri: Uri,
        folderId: String,
        keep: Set<String> = setOf(),
        onRefused: ((String) -> Unit)? = null,
    ): Boolean {
        var empty = true
        for (child in listChildren(resolver, treeUri, folderId)) {
            val removable =
                if (child.isFolder) clean(resolver, treeUri, child.id, keep, onRefused)
                else isPlaylistFile(child.name)
            if (removable && child.id !in keep) {
                val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.id)
                val isDeleted =
                    try {
                        DocumentsContract.deleteDocument(resolver, uri)
                    } catch (e: Exception) {
                        if (onRefused == null) throw e
                        false
                    }
                if (!isDeleted && onRefused != null) {
                    onRefused(child.name)
                    empty = false
                }
            } else {
                empty = false
            }
        }
        return empty
    }

    fun isPlaylistFile(name: String) =
        name.endsWith(".m3u8", ignoreCase = true) || name.endsWith(".m3u", ignoreCase = true)

    fun stemOf(name: String) = name.substringBeforeLast('.')
}
