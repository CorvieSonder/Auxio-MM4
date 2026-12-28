/*
 * Copyright (c) 2026 Auxio Project
 * BackupFormatTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.settings.backup

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFormatTest {
    /** If this fails, update [BackupFormat.SCHEMA_VERSIONS] to what the code has. */
    @Test
    fun schemaVersions_matchTheDatabases() {
        val versions = mutableMapOf<String, Int>()
        val names = mutableMapOf<String, String>()
        // Tests run in the folder of the app module.
        for (dir in listOf("src/main/java", "../musikr/src/main/java")) {
            for (file in File(dir).walk().filter { it.extension == "kt" }) {
                val text = file.readText()
                DATABASE.findAll(text).forEach {
                    versions[it.groupValues[2]] = it.groupValues[1].toInt()
                }
                BUILDER.findAll(text).forEach { names[it.groupValues[2]] = it.groupValues[1] }
            }
        }
        val inCode =
            names.filterKeys(BackupFormat::isBackedUpDatabase).mapValues { versions[it.value] }
        assertEquals(inCode.toSortedMap(), BackupFormat.SCHEMA_VERSIONS.toSortedMap())
    }

    @Test
    fun isTooNew_comparesWithTheAppFirst() {
        val (name, version) = BackupFormat.SCHEMA_VERSIONS.entries.first()
        assertFalse(BackupFormat.isTooNew(name, version - 1, null))
        assertFalse(BackupFormat.isTooNew(name, version, null))
        assertTrue(BackupFormat.isTooNew(name, version + 1, null))
        // The database on the device can still have the version of an older app.
        assertFalse(BackupFormat.isTooNew(name, version, version - 1))
    }

    @Test
    fun isTooNew_unknownDatabase() {
        assertFalse(BackupFormat.isTooNew("unknown.db", 99, null))
        assertFalse(BackupFormat.isTooNew("unknown.db", 2, 2))
        assertTrue(BackupFormat.isTooNew("unknown.db", 3, 2))
    }

    private companion object {
        val DATABASE =
            Regex(
                """@Database\(.*?version = (\d+).*?abstract class (\w+)""",
                RegexOption.DOT_MATCHES_ALL,
            )
        val BUILDER =
            Regex(
                """databaseBuilder\(.*?(\w+)::class\.java,\s*"([\w.]+)\"""",
                RegexOption.DOT_MATCHES_ALL,
            )
    }
}
