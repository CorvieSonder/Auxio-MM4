/*
 * Copyright (c) 2026 Auxio Project
 * SmartRuleJson.kt is part of Auxio.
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

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Saves [SmartRule]s as JSON. The layout is the one of Navidrome's smart playlists, for example:
 * ```
 * {"version": 1, "all": [
 *     {"is": {"genre": ["Rock", "Pop"]}},
 *     {"any": [{"contains": {"grouping": "live"}}, {"isMissing": {"grouping": true}}]}
 * ]}
 * ```
 *
 * Additions to it are "version" and "disabled", and that several values can be given as a list.
 */
object SmartRuleJson {
    private const val VERSION = 1
    private const val KEY_VERSION = "version"
    private const val KEY_DISABLED = "disabled"

    /** Turn the rules of a smart playlist into JSON. */
    fun write(rules: SmartRule.Group): JSONObject = writeRule(rules).put(KEY_VERSION, VERSION)

    /**
     * Read the rules of a smart playlist.
     *
     * @return The rules, or null if [json] holds something that this version does not know. Rules
     *   are never read in part, as that would change which songs they match.
     */
    fun read(json: JSONObject): SmartRule.Group? =
        try {
            if (json.optInt(KEY_VERSION, VERSION) > VERSION) null
            else readRule(json) as? SmartRule.Group
        } catch (e: JSONException) {
            null
        }

    /** Like [read], for JSON in text form. */
    fun read(text: String): SmartRule.Group? =
        try {
            read(JSONObject(text))
        } catch (e: JSONException) {
            null
        }

    private fun writeRule(rule: SmartRule): JSONObject {
        val json = JSONObject()
        when (rule) {
            is SmartRule.Group -> json.put(rule.mode.key, JSONArray(rule.rules.map(::writeRule)))
            is SmartRule.Condition -> {
                val value: Any =
                    when {
                        rule.operator.input == SmartOperator.Input.NONE -> true
                        rule.values.size == 1 -> rule.values.first()
                        else -> JSONArray(rule.values)
                    }
                json.put(rule.operator.key, JSONObject().put(rule.field.key, value))
            }
        }
        if (rule.disabled) json.put(KEY_DISABLED, true)
        return json
    }

    private fun readRule(json: JSONObject): SmartRule {
        val disabled = json.optBoolean(KEY_DISABLED, false)
        val key =
            json.keys().asSequence().singleOrNull { it != KEY_VERSION && it != KEY_DISABLED }
                ?: throw JSONException("Expected one rule")
        val mode = SmartRule.Mode.entries.find { it.key == key }
        if (mode != null) {
            val array = json.getJSONArray(key)
            val rules = (0 until array.length()).map { readRule(array.getJSONObject(it)) }
            return SmartRule.Group(mode, rules, disabled)
        }
        val operator =
            SmartOperator.entries.find { it.key == key }
                ?: throw JSONException("Unknown operator $key")
        val comparison = json.getJSONObject(key)
        val fieldKey =
            comparison.keys().asSequence().singleOrNull() ?: throw JSONException("Expected a field")
        val field =
            SmartField.entries.find { it.key == fieldKey }
                ?: throw JSONException("Unknown field $fieldKey")
        val values =
            if (operator.input == SmartOperator.Input.NONE) {
                listOf()
            } else {
                when (val value = comparison.get(fieldKey)) {
                    is JSONArray -> (0 until value.length()).map(value::getString)
                    else -> listOf(value.toString())
                }.ifEmpty { throw JSONException("Expected a value") }
            }
        return SmartRule.Condition(field, operator, values, disabled)
    }
}
