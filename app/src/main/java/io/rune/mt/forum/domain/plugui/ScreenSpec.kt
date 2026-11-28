// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.domain.plugui

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The declarative UI a Lua plugin returns from `screen(ctx)`.
 *
 * This is the **wire shape**, not a Compose model: the plugin never touches Android types. A plugin
 * returns a Lua table such as
 *
 * ```lua
 * return {
 *   title = "浏览历史",
 *   sections = {
 *     { kind = "list", rows = { { id = "1", title = "帖子", actionId = "open" } } },
 *     { kind = "actions", buttons = { { id = "clear", label = "清空", destructive = true } } },
 *   },
 * }
 * ```
 *
 * The host converts that table to JSON and decodes it into the model below. Sections are tagged by
 * the `kind` discriminator ([JsonClassDiscriminator]); the three text-bearing variants carry one
 * string, the three container variants carry a list.
 *
 * Everything has a default so a slightly malformed plugin (a missing `label`, an empty `rows`)
 * renders an honest blank row instead of throwing the whole screen away.
 */
@Serializable
data class ScreenSpec(
    /** Page title; blank falls back to the plugin's manifest name. */
    val title: String = "",
    val sections: kotlin.collections.List<Section> = emptyList(),
)

/** One block of a plugin screen. The `kind` discriminator is what Lua writes. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@kotlinx.serialization.json.JsonClassDiscriminator("kind")
sealed interface Section {

    /** A plain paragraph. */
    @Serializable
    @SerialName("text")
    data class Text(val text: String = "") : Section

    /** A muted explanatory paragraph. */
    @Serializable
    @SerialName("note")
    data class Note(val text: String = "") : Section

    /** A grouped card of tappable / switchable rows. */
    @Serializable
    @SerialName("list")
    data class List(val rows: kotlin.collections.List<Row> = emptyList()) : Section

    /** A small form the host collects before an action button runs. */
    @Serializable
    @SerialName("form")
    data class Form(val fields: kotlin.collections.List<Field> = emptyList()) : Section

    /** Bottom action buttons. */
    @Serializable
    @SerialName("actions")
    data class Actions(val buttons: kotlin.collections.List<Button> = emptyList()) : Section
}

/**
 * One row of a [Section.List].
 *
 * @param id Stable identity handed back as `data.rowId` when the row is tapped.
 * @param title Primary line.
 * @param subtitle Optional second line.
 * @param toggle When present the row renders a Switch; flipping it calls `action(ctx, "toggle", …)`.
 * @param actionId Tapping the row body calls `action(ctx, actionId, { rowId = id })`.
 * @param destructive Renders the row title in the error colour (delete / clear style actions).
 */
@Serializable
data class Row(
    val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val toggle: RowToggle? = null,
    val actionId: String? = null,
    val destructive: Boolean = false,
)

/**
 * The switch a [Row] may carry.
 *
 * Lua may write either a bare boolean (`toggle = true`) or a model toggle that names the key the
 * action should send back (`toggle = { key = ruleId, value = enabled }`). Both normalise into this
 * one value through [RowToggleSerializer]: a bare boolean leaves [key] `null`, a model toggle
 * carries it.
 */
@Serializable(with = RowToggleSerializer::class)
data class RowToggle(
    /** The `data.key` the host sends back; `null` for a bare boolean toggle. */
    val key: String? = null,
    /** The boolean the switch currently shows. */
    val value: Boolean = false,
) {
    /** Convenience for the renderer: the boolean the switch is currently showing. */
    val isOn: Boolean get() = value
}

/** Accepts a JSON boolean or a `{ key, value }` object; encodes the object form. */
object RowToggleSerializer : KSerializer<RowToggle> {

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("RowToggle")

    override fun deserialize(decoder: Decoder): RowToggle {
        val input = decoder as? JsonDecoder
            ?: throw SerializationException("RowToggle only decodes from JSON")
        return when (val element = input.decodeJsonElement()) {
            is JsonPrimitive -> RowToggle(key = null, value = element.booleanOrNull ?: false)
            is JsonObject -> RowToggle(
                key = element["key"]?.jsonPrimitive?.contentOrNull,
                value = element["value"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
            else -> RowToggle(value = false)
        }
    }

    override fun serialize(encoder: Encoder, value: RowToggle) {
        val output = encoder as? JsonEncoder
            ?: throw SerializationException("RowToggle only encodes to JSON")
        output.encodeJsonElement(
            buildJsonObject {
                value.key?.let { put("key", it) }
                put("value", value.value)
            },
        )
    }
}

/** One input of a [Section.Form]. */
@Serializable
data class Field(
    val key: String = "",
    val label: String = "",
    val value: String = "",
    val kind: FieldKind = FieldKind.TEXT,
    val placeholder: String? = null,
)

/** How a [Field] is edited. */
@Serializable
enum class FieldKind {
    @SerialName("text")
    TEXT,

    @SerialName("switch")
    SWITCH,
}

/** One button of a [Section.Actions]. */
@Serializable
data class Button(
    val id: String = "",
    val label: String = "",
    val destructive: Boolean = false,
    val primary: Boolean = false,
)

/** What one `screen(ctx)` call produced. */
data class PluginScreenResult(
    val ok: Boolean,
    val spec: ScreenSpec? = null,
    /** One user-facing line when [ok] is false (syntax error, missing hook, decode failure). */
    val message: String = "",
)
