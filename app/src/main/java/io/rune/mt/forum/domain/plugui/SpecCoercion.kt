// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugui

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * Coerces a `screen(ctx)` JSON tree into the shapes [ScreenSpec] declares.
 *
 * Lua has no string-vs-number distinction that survives a table: a script that writes
 * `value = status.port` or `id = item.tid` produces a **number**, while the spec declares a
 * String. Rejecting the whole screen for that is hostile — a shipped plugin did exactly this and
 * the page failed with `$.sections[2].fields[0].value` (owner report, 2026-11-29).
 *
 * So the host normalises instead: a text-ish field accepts a number or a boolean, and only a bare
 * [TOGGLE_VALUE] keeps its boolean, because `RowToggle.value` really is a `Boolean`.
 */
object SpecCoercion {

    /** Keys [ScreenSpec] always holds as strings; a number or boolean here is a plugin slip. */
    private val TEXT_KEYS = setOf(
        "id",
        "key",
        "actionId",
        "rowId",
        "title",
        "subtitle",
        "label",
        "placeholder",
        "text",
    )

    /**
     * `Field.value` (String) and `RowToggle.value` (Boolean) share a key name, so a bare `value` is
     * coerced only when it is **numeric** — a boolean there is a toggle and must stay one.
     */
    private const val TOGGLE_VALUE = "value"

    fun apply(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> buildJsonObject {
            element.forEach { (name, value) ->
                put(name, normalise(name, value))
            }
        }

        is JsonArray -> buildJsonArray {
            element.forEach { add(apply(it)) }
        }

        else -> element
    }

    private fun normalise(name: String, value: JsonElement): JsonElement {
        if (value is JsonPrimitive && value !is JsonNull && !value.isString) {
            val numeric = value.content.toDoubleOrNull() != null
            if (name in TEXT_KEYS || (name == TOGGLE_VALUE && numeric)) {
                return JsonPrimitive(value.content)
            }
        }
        return apply(value)
    }
}
