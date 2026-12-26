/*
 * Copyright (c) 2026 Auxio Project
 * TagRecovery.kt is part of Auxio.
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
 
package org.oxycblt.musikr.metadata

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import org.oxycblt.musikr.fs.saf.contentResolverSafe

/**
 * Keeps the edited copy of an audio file until it has replaced the original completely.
 *
 * Replacing the original can stop halfway, for example if the storage is full or the app is killed.
 * The original is cut off then, and the edited copy is the only complete one. Each copy is stored
 * as two files: ID.mp3 with the audio and ID.uri with the address of the original.
 *
 * All functions are blocking, call them from an IO dispatcher.
 */
internal object TagRecovery {
    /**
     * Move [edited] to a permanent place, before the original at [uri] is touched.
     *
     * @return The new place of the copy.
     * @throws IOException If the copy could not be moved. Nothing usable is left behind then.
     */
    fun save(context: Context, uri: Uri, edited: File): File {
        val dir = dir(context)
        dir.mkdirs()
        val id = UUID.randomUUID().toString()
        // The address goes first, as writing it can fail. Alone it means nothing.
        File(dir, "$id.$URI").writeText(uri.toString())
        val saved = File(dir, "$id.$AUDIO")
        if (!edited.renameTo(saved)) {
            throw IOException("Unable to move the edited copy to $saved")
        }
        return saved
    }

    /** Delete a copy from [save] that is no longer needed. */
    fun discard(saved: File) {
        saved.delete()
        File(saved.parentFile, "${saved.nameWithoutExtension}.$URI").delete()
    }

    /**
     * Complete the originals that were cut off, using the saved copies.
     *
     * An original that was replaced by something else in the meantime, for example by a sync, is
     * left alone.
     *
     * @param skip An original not to touch for now, such as the song that is playing.
     * @return The originals that may still be cut off.
     */
    fun recover(context: Context, skip: Uri?): Set<Uri> {
        val files = dir(context).listFiles() ?: return emptySet()
        val (copies, others) = files.partition { it.extension == AUDIO }
        val damaged = mutableSetOf<Uri>()
        for (saved in copies) {
            val uriFile = File(saved.parentFile, "${saved.nameWithoutExtension}.$URI")
            if (!uriFile.exists()) {
                // Deleting the copy was interrupted.
                saved.delete()
                continue
            }
            val uri = Uri.parse(uriFile.readText())
            if (uri == skip || !recover(context, uri, saved)) {
                damaged.add(uri)
            }
        }
        for (file in others) {
            if (!File(file.parentFile, "${file.nameWithoutExtension}.$AUDIO").exists()) {
                file.delete()
            }
        }
        return damaged
    }

    /** @return Whether the original at [uri] is fine now. */
    private fun recover(context: Context, uri: Uri, saved: File): Boolean {
        val resolver = context.contentResolverSafe
        try {
            val state =
                resolver.openInputStream(uri)?.use { original ->
                    saved.inputStream().use { compare(original, it) }
                } ?: return false
            when (state) {
                State.COMPLETE -> {}
                State.CUT_OFF -> {
                    copyOver(context, saved, uri)
                    Log.i(TAG, "Completed $uri, which was cut off")
                }
                State.OTHER -> Log.w(TAG, "$uri is not a cut-off copy, leaving it alone")
            }
            discard(saved)
            return true
        } catch (e: Exception) {
            // Can be temporary, for example without the SD card. Keep the copy.
            Log.e(TAG, "Unable to check or complete $uri: $e")
            return false
        }
    }

    /**
     * Copy [saved] over the original at [uri].
     *
     * @param onOpened Called once the original is open, which is when its old content is gone.
     * @throws IOException If the original could not be opened or was not written completely.
     */
    fun copyOver(context: Context, saved: File, uri: Uri, onOpened: () -> Unit = {}) {
        val written =
            context.contentResolverSafe.openOutputStream(uri, "wt")?.use { output ->
                onOpened()
                saved.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IOException("Unable to open $uri for writing")
        if (written != saved.length()) {
            throw IOException("Wrote $written of ${saved.length()} bytes to $uri")
        }
    }

    enum class State {
        /** The original is the same as the saved copy. */
        COMPLETE,

        /** The original is only the beginning of the saved copy, or empty. */
        CUT_OFF,

        /** The original was never touched, or was replaced since. */
        OTHER,
    }

    fun compare(original: InputStream, saved: InputStream): State {
        val originalBuffer = ByteArray(BUFFER_SIZE)
        val savedBuffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val originalCount = original.fill(originalBuffer)
            val savedCount = saved.fill(savedBuffer)
            if (
                originalCount > savedCount ||
                    (0 until originalCount).any { originalBuffer[it] != savedBuffer[it] }
            ) {
                return State.OTHER
            }
            if (originalCount < savedCount) {
                return State.CUT_OFF
            }
            if (originalCount < BUFFER_SIZE) {
                return State.COMPLETE
            }
        }
    }

    /** Read until [buffer] is full or the stream ends. Returns the number of bytes read. */
    private fun InputStream.fill(buffer: ByteArray): Int {
        var count = 0
        while (count < buffer.size) {
            val read = read(buffer, count, buffer.size - count)
            if (read < 0) break
            count += read
        }
        return count
    }

    // Whole songs do not belong in the backup that Android makes of the app.
    private fun dir(context: Context) = File(context.noBackupFilesDir, "tag_recovery")

    private const val TAG = "TagRecovery"
    private const val AUDIO = "mp3"
    private const val URI = "uri"
    private const val BUFFER_SIZE = 64 * 1024
}
