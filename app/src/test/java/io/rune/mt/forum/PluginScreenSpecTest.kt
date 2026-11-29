// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum

import io.rune.mt.forum.domain.plugui.FieldKind
import io.rune.mt.forum.domain.plugui.RowToggle
import io.rune.mt.forum.domain.plugui.ScreenSpec
import io.rune.mt.forum.domain.plugui.Section
import io.rune.mt.forum.domain.plugui.SpecCoercion
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plugin wire shape: what a Lua `screen(ctx)` table becomes after the host's table→JSON step.
 *
 * This is the contract the three shipped packages rely on, so a silent rename (e.g. losing the
 * `kind` discriminator or the boolean-vs-object toggle) fails here instead of on a phone.
 */
class PluginScreenSpecTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `a full screen table decodes into all five section kinds`() {
        val raw = """
            {
              "title": "浏览历史",
              "sections": [
                { "kind": "text", "text": "说明" },
                { "kind": "note", "text": "空" },
                { "kind": "list", "rows": [
                    { "id": "1", "title": "帖子", "subtitle": "板块", "actionId": "open" },
                    { "id": "2", "title": "开关", "toggle": true },
                    { "id": "3", "title": "模型开关", "toggle": { "key": "enabled", "value": true } }
                ] },
                { "kind": "form", "fields": [
                    { "key": "pattern", "label": "内容", "value": "", "kind": "text" },
                    { "key": "flag", "label": "开关", "kind": "switch" }
                ] },
                { "kind": "actions", "buttons": [
                    { "id": "clear", "label": "清空", "destructive": true, "primary": false }
                ] }
              ]
            }
        """.trimIndent()

        val spec = json.decodeFromString(ScreenSpec.serializer(), raw)
        assertEquals("浏览历史", spec.title)
        assertEquals(5, spec.sections.size)

        val list = spec.sections[2] as Section.List
        assertEquals(3, list.rows.size)
        val bare = list.rows[1].toggle as RowToggle
        assertEquals(null as String?, bare.key)
        assertTrue(bare.value)
        val model = list.rows[2].toggle as RowToggle
        assertEquals("enabled", model.key)
        assertTrue(model.value)

        val form = spec.sections[3] as Section.Form
        assertEquals(FieldKind.TEXT, form.fields[0].kind)
        assertEquals(FieldKind.SWITCH, form.fields[1].kind)

        val actions = spec.sections[4] as Section.Actions
        assertTrue(actions.buttons.single().destructive)
    }

    /**
     * A shipped `mcp-server` script wrote `value = status.port` (a Lua number) and the whole page
     * failed with `$.sections[2].fields[0].value`. The host normalises scalars now, so a plugin that
     * forgets `tostring` still renders — only a genuinely wrong *shape* is a failure.
     */
    @Test
    fun `numbers where the spec wants strings are coerced, toggles stay boolean`() {
        val raw = """
            {
              "title": "MCP 服务",
              "sections": [
                { "kind": "text", "text": "运行中" },
                { "kind": "list", "rows": [
                    { "id": 7, "title": "启用 MCP 服务", "toggle": { "key": "enabled", "value": true } }
                ] },
                { "kind": "form", "fields": [
                    { "key": "port", "label": "端口", "value": 8765, "placeholder": 8765 }
                ] }
              ]
            }
        """.trimIndent()

        val spec = json.decodeFromString(
            ScreenSpec.serializer(),
            SpecCoercion.apply(json.parseToJsonElement(raw)).toString(),
        )

        val row = (spec.sections[1] as Section.List).rows.single()
        assertEquals("7", row.id)
        val toggle = row.toggle as RowToggle
        assertTrue("a toggle value is a Boolean and must not be stringified", toggle.value)

        val field = (spec.sections[2] as Section.Form).fields.single()
        assertEquals("8765", field.value)
        assertEquals("8765", field.placeholder)
    }
}
