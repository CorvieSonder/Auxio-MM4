/*
 * Copyright (c) 2026 Auxio Project
 * TagRecoveryTest.kt is part of Auxio.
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
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TagRecoveryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    // Longer than one buffer, so that the comparison has to go on.
    private val edited = ByteArray(200_000) { (it % 251).toByte() }
    private val original = File(context.filesDir, "song.mp3")
    private val uri = Uri.fromFile(original)

    @Before
    fun saveCopy() {
        val temp = File(context.cacheDir, "edited.mp3").apply { writeBytes(edited) }
        TagRecovery.save(context, uri, temp)
    }

    private fun savedFiles() =
        File(context.noBackupFilesDir, "tag_recovery").listFiles().orEmpty().toList()

    @Test
    fun recover_cutOff_isCompleted() {
        for (length in listOf(0, 1, 65_536, 150_000, 199_999)) {
            if (savedFiles().isEmpty()) saveCopy()
            original.writeBytes(edited.copyOf(length))
            assertEquals(emptySet<Uri>(), TagRecovery.recover(context, null))
            assertArrayEquals(edited, original.readBytes())
            assertTrue(savedFiles().isEmpty())
        }
    }

    @Test
    fun recover_complete_onlyCleansUp() {
        original.writeBytes(edited)
        assertEquals(emptySet<Uri>(), TagRecovery.recover(context, null))
        assertArrayEquals(edited, original.readBytes())
        assertTrue(savedFiles().isEmpty())
    }

    @Test
    fun recover_replacedFile_isLeftAlone() {
        val shorter = edited.copyOf(150_000).also { it[149_999] = 0 }
        val longer = edited + 1
        for (other in listOf(shorter, longer)) {
            if (savedFiles().isEmpty()) saveCopy()
            original.writeBytes(other)
            assertEquals(emptySet<Uri>(), TagRecovery.recover(context, null))
            assertArrayEquals(other, original.readBytes())
            assertTrue(savedFiles().isEmpty())
        }
    }

    @Test
    fun recover_unreadable_keepsCopy() {
        original.delete()
        assertEquals(setOf(uri), TagRecovery.recover(context, null))
        assertEquals(2, savedFiles().size)
    }

    @Test
    fun recover_skipped_isNotTouched() {
        original.writeBytes(edited.copyOf(10))
        assertEquals(setOf(uri), TagRecovery.recover(context, uri))
        assertEquals(10L, original.length())
        assertEquals(2, savedFiles().size)
    }

    @Test
    fun recover_halfASave_isDeleted() {
        original.writeBytes(edited.copyOf(10))
        for (extension in listOf("mp3", "uri")) {
            if (savedFiles().isEmpty()) saveCopy()
            savedFiles().single { it.extension == extension }.delete()
            assertEquals(emptySet<Uri>(), TagRecovery.recover(context, null))
            assertEquals(10L, original.length())
            assertTrue(savedFiles().isEmpty())
        }
    }
}
