package com.alimuzaffar.lib.widgets.compose

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alimuzaffar.lib.widgets.core.TextAnimation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * A text field for a PIN or one-time code, with a cell for every character.
 *
 * Input, paste, autofill and accessibility are those of [BasicTextField], or of
 * [BasicSecureTextField] if there is a [mask]: text can then be pasted but not copied. Cutting and
 * copying is for the code as a whole. To have Android offer codes from text messages, set the
 * content type: `Modifier.semantics { contentType = ContentType.SmsOtpCode }`.
 *
 * In right to left layouts the first cell is on the right.
 *
 * @param length the number of characters
 * @param onPinEntered called once, after the animation, when all characters have been entered
 * @param animation how characters enter their cells
 * @param mask shown instead of the characters
 * @param repeatedHint shown in every empty cell
 * @param isError what [drawCell] gets as [PinEntryCell.isError]. To have it read out loud as well,
 * set the `error` semantics with a message.
 * @param cellSize the size of one cell. Cells get wider or narrower if [modifier] sets a width.
 * @param spacing the space between cells
 * @param keyboardOptions also decides what is accepted: only digits for [KeyboardType.Number] and
 * [KeyboardType.NumberPassword]. Null picks one of these two.
 * @param drawCell draws what is behind a character, see [PinEntryDefaults.drawLine]
 */
@Composable
public fun PinEntryTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    length: Int = 4,
    onPinEntered: ((String) -> Unit)? = null,
    animation: TextAnimation = TextAnimation.POP_IN,
    mask: Char? = null,
    repeatedHint: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    textStyle: TextStyle = PinEntryDefaults.TextStyle,
    hintColor: Color = Color.Gray,
    cellSize: DpSize = PinEntryDefaults.CellSize,
    spacing: Dp = PinEntryDefaults.Spacing,
    keyboardOptions: KeyboardOptions? = null,
    onKeyboardAction: KeyboardActionHandler? = null,
    interactionSource: MutableInteractionSource? = null,
    drawCell: DrawScope.(PinEntryCell) -> Unit = PinEntryDefaults.drawLine(),
) {
    require(length > 0) { "length must be at least 1" }
    PinEnteredEffect(state, length, onPinEntered)
    WholeSelectionEffect(state)

    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val selectionColors = LocalTextSelectionColors.current
    val cells = PinEntryCellsElement(
        state = state,
        length = length,
        animation = animation,
        mask = mask,
        repeatedHint = repeatedHint,
        isError = isError,
        isFocused = isFocused,
        textStyle = textStyle,
        hintColor = hintColor,
        selectionColor = selectionColors.backgroundColor,
        cellSize = cellSize,
        spacing = spacing,
        textMeasurer = rememberTextMeasurer(),
        drawCell = drawCell,
    )
    val decorator = TextFieldDecorator { innerTextField ->
        Box(cells, propagateMinConstraints = true) { innerTextField() }
    }
    val options = keyboardOptions ?: KeyboardOptions(
        autoCorrectEnabled = false,
        keyboardType = if (mask != null) KeyboardType.NumberPassword else KeyboardType.Number,
    )
    val transformation = PinEntryInputTransformation(
        length,
        digitsOnly = options.keyboardType == KeyboardType.Number ||
            options.keyboardType == KeyboardType.NumberPassword,
    )
    // This text is not drawn, but a long press on it when empty does not show the menu to paste.
    // It must not be in the middle, where people press.
    val innerStyle = textStyle.merge(textAlign = TextAlign.Start)
    // The handles would not be at the characters in the cells.
    val noHandles = TextSelectionColors(Color.Transparent, selectionColors.backgroundColor)

    CompositionLocalProvider(LocalTextSelectionColors provides noHandles) {
        if (mask != null) {
            BasicSecureTextField(
                state = state,
                modifier = modifier,
                enabled = enabled,
                inputTransformation = transformation,
                textStyle = innerStyle,
                keyboardOptions = options,
                onKeyboardAction = onKeyboardAction,
                interactionSource = interactions,
                decorator = decorator,
                textObfuscationMode = TextObfuscationMode.Hidden,
            )
        } else {
            BasicTextField(
                state = state,
                modifier = modifier,
                enabled = enabled,
                inputTransformation = transformation,
                textStyle = innerStyle,
                keyboardOptions = options,
                onKeyboardAction = onKeyboardAction,
                lineLimits = TextFieldLineLimits.SingleLine,
                interactionSource = interactions,
                decorator = decorator,
            )
        }
    }
}

/** One of the cells of a [PinEntryTextField], as it is about to be drawn. */
public class PinEntryCell internal constructor(public val index: Int) {
    /** Whether there is a character in it. */
    public var isFilled: Boolean = false
        internal set

    /** Whether the next character goes here. */
    public var isNext: Boolean = false
        internal set

    /** Whether the text field has focus. */
    public var isFocused: Boolean = false
        internal set

    public var isError: Boolean = false
        internal set
}

public object PinEntryDefaults {
    public val TextStyle: TextStyle = TextStyle(fontSize = 24.sp)
    public val CellSize: DpSize = DpSize(48.dp, 48.dp)
    public val Spacing: Dp = 12.dp

    /** Draws a line below each character. */
    public fun drawLine(
        color: Color = Color(0xFF6B767E),
        activeColor: Color = Color(0xFF3F51B5),
        errorColor: Color = Color.Red,
        stroke: Dp = 1.dp,
        focusedStroke: Dp = 2.dp,
    ): DrawScope.(PinEntryCell) -> Unit = { cell ->
        val width = (if (cell.isFocused) focusedStroke else stroke).toPx()
        val y = size.height - width / 2
        drawLine(
            color = when {
                cell.isError -> errorColor
                cell.isFocused && (cell.isFilled || cell.isNext) -> activeColor
                else -> color
            },
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = width,
        )
    }
}

/** How long the longest animation takes, see [TextAnimation]. */
private const val ANIMATION_MILLIS = 400

@Composable
private fun PinEnteredEffect(state: TextFieldState, length: Int, onPinEntered: ((String) -> Unit)?) {
    val currentOnPinEntered by rememberUpdatedState(onPinEntered)
    // Survives rotation, so that the same PIN is not reported again.
    var isEntered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state, length) {
        var enteredPin = if (isEntered) state.text.toString() else null
        snapshotFlow { state.text.toString() }.collectLatest { pin ->
            if (pin.length < length) {
                enteredPin = null
                isEntered = false
            } else if (pin != enteredPin) {
                val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                delay((ANIMATION_MILLIS * scale).toLong())
                enteredPin = pin
                isEntered = true
                currentOnPinEntered?.invoke(pin)
            }
        }
    }
}

/** Keeps the cursor at the end, or all of the PIN selected. */
@Composable
private fun WholeSelectionEffect(state: TextFieldState) {
    LaunchedEffect(state) {
        snapshotFlow { state.selection }.collect { selection ->
            val end = state.text.length
            if (selection.collapsed) {
                if (selection.end != end) state.edit { placeCursorAtEnd() }
            } else if (selection.min != 0 || selection.max != end) {
                state.edit { selectAll() }
            }
        }
    }
}
