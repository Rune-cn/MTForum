// SPDX-License-Identifier: GPL-3.0-only
package io.rune.mt.forum.ui.page.miuix.widgets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * A Miuix settings row that reads `label + value`, with the value editable in place.
 *
 * The row is the tap target, not the text: a right-aligned [BasicTextField] only measures as wide
 * as its content, so an empty (or very short) value collapses the field to a few dp at the row's
 * end and tapping the rest of the row does nothing — typing appeared impossible (plugin repository
 * field). [focusRequester] + the row's [clickable] fix that for every caller.
 */
@Composable
fun MiuixHintTextField(value: String, onValueChange: (String) -> Unit, labelText: String, modifier: Modifier = Modifier) {
    // Setup InteractionSource to detect focus changes.
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // Define colors and calculate animated border properties based on focus state.
    val cornerRadius = 16.dp
    val backgroundColor = MiuixTheme.colorScheme.surfaceContainer // Color when not focused
    val focusedBorderColor = MiuixTheme.colorScheme.primary // Color when focused

    // Animate border width: 2dp when focused, 0dp when not focused.
    val borderWidth by animateDpAsState(targetValue = if (isFocused) 2.dp else 0.dp)

    // Animate border color: primary when focused, transparent when not (to match 0 width).
    val animatedBorderColor by animateColorAsState(
        targetValue = if (isFocused) focusedBorderColor else Color.Transparent,
    )

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = backgroundColor,
                shape = RoundedCornerShape(cornerRadius),
            )
            .border(
                width = borderWidth,
                color = animatedBorderColor,
                shape = RoundedCornerShape(cornerRadius),
            )
            .focusRequester(focusRequester),
        interactionSource = interactionSource,
        textStyle = TextStyle.Default.copy(
            textAlign = TextAlign.End, // Text inside innerTextField aligns right
            color = MiuixTheme.colorScheme.onBackground,
        ),
        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
        singleLine = true,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(interactionSource = interactionSource, indication = null) {
                        // Tapping the label or the empty part of the row must land the caret.
                        if (!isFocused) focusRequester.requestFocus()
                        keyboard?.show()
                    }
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = labelText,
                    color = MiuixTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 8.dp),
                )

                // Add contentAlignment = Alignment.CenterEnd to the Box wrapper.
                // This forces innerTextField to be placed at the end of the available space.
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd, // Force alignment to the right edge
                ) {
                    innerTextField()
                }
            }
        },
    )
}

/**
 * A label above a full-width box with a left-aligned input — the shape anything longer than two
 * or three characters needs (a URL, a keyword, a query).
 *
 * [MiuixHintTextField] is a settings *row*: right-aligned and single-line, which hides the head of
 * a link and makes an empty value almost untappable. This widget keeps the label outside the box,
 * lets the text wrap over [maxLines] lines and gives the whole box the caret on tap.
 */
@Composable
fun MiuixInputTextField(
    value: String,
    onValueChange: (String) -> Unit,
    labelText: String,
    modifier: Modifier = Modifier,
    hintText: String? = null,
    minLines: Int = 1,
    maxLines: Int = 3,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    testTag: String? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val cornerRadius = 12.dp
    val borderWidth by animateDpAsState(targetValue = if (isFocused) 2.dp else 0.dp)
    val animatedBorderColor by animateColorAsState(
        targetValue = if (isFocused) MiuixTheme.colorScheme.primary else Color.Transparent,
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = labelText,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    color = MiuixTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(cornerRadius),
                )
                .border(
                    width = borderWidth,
                    color = animatedBorderColor,
                    shape = RoundedCornerShape(cornerRadius),
                )
                .clickable(interactionSource = interactionSource, indication = null) {
                    if (!isFocused) focusRequester.requestFocus()
                    keyboard?.show()
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            // The hint sits behind the input and disappears the moment there is a value: an empty
            // box with only a caret looks broken on a settings page.
            if (value.isEmpty() && hintText != null) {
                Text(
                    text = hintText,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag(testTag ?: "miuix_input"),
                interactionSource = interactionSource,
                textStyle = TextStyle.Default.copy(
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onBackground,
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                keyboardOptions = keyboardOptions,
                minLines = minLines,
                maxLines = maxLines,
            )
        }
    }
}
