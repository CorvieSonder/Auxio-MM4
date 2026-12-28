/*
 * Copyright (c) 2026 Auxio Project
 * SmartRuleFileTest.kt is part of Auxio.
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
 
package org.oxycblt.auxio.music.smart

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartRuleFileTest {
    private val rock = """{"version":1,"all":[{"is":{"genre":"Rock"}}]}"""
    private val pop = """{"version":1,"all":[{"is":{"genre":"Pop"}}]}"""

    private fun saved(name: String, rules: String = rock, mmId: String? = null) =
        SavedSmartPlaylist(SmartPlaylistRepository.newUid(), name, rules, mmId)

    private fun file(vararg playlists: String) =
        JSONObject(
            """{"format":"auxio-smart-playlists","version":1,
                "playlists":[${playlists.joinToString(",")}]}""",
        )

    @Test
    fun export_canBeImportedAgain() {
        val saved = listOf(saved("A"), saved("B", mmId = "12"))
        val json = JSONObject(SmartRuleFile.toJson(saved).toString(2))
        val fresh = SmartRuleFile.plan(json, listOf())
        assertEquals(saved.map { it.uid to it.name }, fresh.added.map { it.uid to it.name })
        assertEquals(listOf(null, "12"), fresh.added.map { it.mmId })
        val again = SmartRuleFile.plan(json, saved)
        assertEquals(0, again.added.size)
        assertEquals(saved.map { it.uid }, again.replaced.map { it.uid })
    }

    @Test
    fun export_isPlainAscii() {
        val name = "Café 演歌 \uD83C\uDFB5"
        val text = SmartRuleFile.toText(SmartRuleFile.toJson(listOf(saved(name))))
        assertTrue(text.all { it.code < 128 })
        assertEquals(name, SmartRuleFile.plan(JSONObject(text), listOf()).added.single().name)
    }

    @Test
    fun import_matchesByMediaMonkeyIdThenName() {
        val renamed = saved("Old name", mmId = "7")
        val sameName = saved("Pop")
        val plan =
            SmartRuleFile.plan(
                file(
                    """{"name":"New name","mmId":"7","rules":$pop}""",
                    """{"name":"Pop","mmId":8,"rules":$pop}""",
                    """{"name":"Pop","mmId":"9","rules":$pop}""",
                ),
                listOf(renamed, sameName),
            )
        assertEquals(listOf(renamed.uid, sameName.uid), plan.replaced.map { it.uid })
        assertEquals(listOf("New name", "Pop"), plan.replaced.map { it.name })
        assertEquals(listOf("7", "8"), plan.replaced.map { it.mmId })
        // Only the first one replaces the playlist with the name.
        assertEquals(listOf("9"), plan.added.map { it.mmId })
    }

    @Test
    fun import_matchesIdsBeforeNames() {
        // In MediaMonkey, "Pop" was renamed to "Rock", and a new "Pop" was made.
        val linked = saved("Pop", pop, mmId = "40")
        val new = """{"name":"Pop","mmId":"50","rules":$pop}"""
        for (renamed in
            listOf(
                """{"name":"Rock","mmId":"40","auxioId":"${linked.uid}","rules":$rock}""",
                """{"name":"Rock","mmId":"40","rules":$rock}""",
            )) {
            for (file in listOf(file(new, renamed), file(renamed, new))) {
                val plan = SmartRuleFile.plan(file, listOf(linked))
                val replaced = plan.replaced.single()
                assertEquals(linked.uid, replaced.uid)
                assertEquals("Rock" to "40", replaced.name to replaced.mmId)
                assertEquals(listOf("Pop" to "50"), plan.added.map { it.name to it.mmId })
            }
        }
    }

    @Test
    fun import_keepsPlaylistsOfSkippedEntries() {
        val linked = saved("Pop", pop, mmId = "40")
        val unlinked = saved("Pop", pop)
        val other = """{"name":"Pop","mmId":"50","rules":$rock}"""
        val skipped = """{"name":"Pop","mmId":"40","unsupported":["Limit"]}"""
        val skippedById =
            """{"name":"Pop","mmId":"41","auxioId":"${linked.uid}","unsupported":["Limit"]}"""
        for ((existing, entry) in
            listOf(linked to skipped, linked to skippedById, unlinked to skipped)) {
            for (file in listOf(file(entry, other), file(other, entry))) {
                val plan = SmartRuleFile.plan(file, listOf(existing))
                assertEquals(0, plan.replaced.size)
                assertEquals(listOf("50"), plan.added.map { it.mmId })
                assertEquals(listOf("Pop"), plan.skipped)
            }
        }
    }

    @Test
    fun import_ignoresNullIds() {
        val existing = saved("A", mmId = "null")
        val plan =
            SmartRuleFile.plan(
                file(
                    """{"name":"B","mmId":null,"auxioId":null,"rules":$pop}""",
                    """{"name":"C","mmId":null,"rules":$pop}""",
                ),
                listOf(existing),
            )
        assertEquals(0, plan.replaced.size)
        assertEquals(listOf(null, null), plan.added.map { it.mmId })
    }

    @Test
    fun import_skipsUnsupportedRules() {
        val plan =
            SmartRuleFile.plan(
                file(
                    """{"name":"Loud","mmId":"1","unsupported":["Rating"]}""",
                    """{"name":"Best","rules":{"all":[{"is":{"rating":"5"}}]}}""",
                    """{"name":"Rock","rules":$rock}""",
                ),
                listOf(),
            )
        assertEquals(listOf("Loud", "Best"), plan.skipped)
        assertEquals(listOf("Rock"), plan.added.map { it.name })
    }

    @Test
    fun import_reportsLostRules() {
        // The way MediaMonkey returns rules with a genre it does not have and one turned off.
        val old =
            saved(
                "Old name",
                """{"version":1,"all":[{"is":{"genre":["Blues","No Such Genre"]}},
                    {"any":[{"contains":{"grouping":"live"}},{"isMissing":{"grouping":true}}],
                    "disabled":true}]}""",
                mmId = "1",
            )
        val other = saved("Rock", mmId = "2")
        val plan =
            SmartRuleFile.plan(
                file(
                    """{"name":"New name","mmId":"1",
                        "rules":{"version":1,"all":[{"is":{"genre":["Blues"]}}]}}""",
                    """{"name":"Rock","mmId":"2","rules":$rock}""",
                    """{"name":"Pop","mmId":"3","rules":$pop}""",
                ),
                listOf(old, other),
            )
        val loss = plan.losses.single()
        assertEquals(old.uid, loss.uid)
        assertEquals("Old name", loss.name)
        assertEquals(
            listOf(
                SmartRule.Condition(SmartField.GENRE, SmartOperator.IS, listOf("No Such Genre")),
                SmartRule.Condition(
                    SmartField.GROUPING,
                    SmartOperator.CONTAINS,
                    listOf("live"),
                    disabled = true,
                ),
                SmartRule.Condition(
                    SmartField.GROUPING,
                    SmartOperator.IS_MISSING,
                    disabled = true,
                ),
            ),
            loss.conditions,
        )
        val rest = plan.withoutLosses()
        assertEquals(listOf(other.uid), rest.replaced.map { it.uid })
        assertEquals(listOf("Pop"), rest.added.map { it.name })
        assertEquals(0, rest.losses.size)
    }

    @Test
    fun import_ignoresRulesWrittenDifferently() {
        // MediaMonkey has its own upper and lower case for genres, writes a single genre as a list,
        // and has one condition for each grouping.
        val old =
            saved(
                "A",
                """{"version":1,"all":[{"is":{"genre":"blues"}},
                    {"is":{"grouping":["Live","Demo"]}}]}""",
            )
        val plan =
            SmartRuleFile.plan(
                file(
                    """{"name":"A","rules":{"version":1,"all":[{"is":{"genre":["Blues"]}},
                        {"any":[{"is":{"grouping":"Live"}},{"is":{"grouping":"Demo"}}]}]}}""",
                ),
                listOf(old),
            )
        assertEquals(listOf(old.uid), plan.replaced.map { it.uid })
        assertEquals(0, plan.losses.size)
    }

    @Test
    fun import_rejectsOtherFiles() {
        assertThrows(IllegalArgumentException::class.java) {
            SmartRuleFile.plan(JSONObject("""{"playlists":[]}"""), listOf())
        }
    }
}
