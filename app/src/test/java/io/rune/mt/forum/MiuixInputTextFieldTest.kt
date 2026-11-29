// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.rune.mt.forum.domain.settings.model.preferences.theme.PaletteStyle
import io.rune.mt.forum.domain.settings.model.preferences.theme.ThemeColorSpec
import io.rune.mt.forum.domain.settings.model.preferences.theme.ThemeMode
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixHintTextField
import io.rune.mt.forum.ui.page.miuix.widgets.MiuixInputTextField
import io.rune.mt.forum.ui.theme.AppTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/**
 * The two text inputs of the settings family.
 *
 * The regression this pins: an **empty** right-aligned [MiuixHintTextField] measures its field down
 * to a few dp at the row's end, so tapping the label or the blank row did nothing and the plugin
 * repository URL could not be typed in at all. The row-level tap target and the label-above
 * [MiuixInputTextField] both have to keep the caret reachable, which is exactly what these tests
 * assert — by clicking the label/hint (never the field itself, which would pass either way) and
 * then typing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixInputTextFieldTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun composeContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalSquircleEnabled provides false) {
                AppTheme(
                    useMiuix = true,
                    themeMode = ThemeMode.LIGHT,
                    paletteStyle = PaletteStyle.TonalSpot,
                    colorSpec = ThemeColorSpec.SPEC_2021,
                    useDynamicColor = false,
                    useMiuixMonet = false,
                    seedColor = Color(0xFF2E9E5B),
                    useMiuixOs4 = true,
                ) {
                    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                        content()
                    }
                }
            }
        }
    }

    @Test
    fun `an empty labelled input takes the caret from the hint and then text`() {
        var value by mutableStateOf("")
        composeContent {
            MiuixInputTextField(
                value = value,
                onValueChange = { value = it },
                labelText = "Repository",
                hintText = "https://github.com/owner/repo",
                testTag = "repo_url",
            )
        }
        compose.waitForIdle()

        // Tap the placeholder, not the field: the box owns the tap target.
        compose.onNodeWithText("https://github.com/owner/repo").performClick()
        compose.onNodeWithTag("repo_url").assertIsFocused()

        compose.onNodeWithTag("repo_url").performTextInput("Rune-cn/MTForum-Plugins")
        compose.waitForIdle()
        assertEquals("Rune-cn/MTForum-Plugins", value)
    }

    @Test
    fun `an empty hint row takes the caret from its label`() {
        var value by mutableStateOf("")
        composeContent {
            MiuixHintTextField(
                value = value,
                onValueChange = { value = it },
                labelText = "Label",
            )
        }
        compose.waitForIdle()

        compose.onNodeWithText("Label").performClick()
        // The field has no tag on purpose: it must be reachable through the row, which is the
        // whole point of the fix, so the assertion goes through the text field semantics node.
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).assertIsFocused()

        compose.onNode(androidx.compose.ui.test.hasSetTextAction())
            .performTextInput("abc")
        compose.waitForIdle()
        assertEquals("abc", value)
    }
}
