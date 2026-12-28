package com.alimuzaffar.lib.widgets.compose

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.maxTextLength

/**
 * Limits the text to [length] characters, after taking out what does not belong in a PIN, such as
 * the dash when `123-456` is pasted.
 */
internal data class PinEntryInputTransformation(
    private val length: Int,
    private val digitsOnly: Boolean,
) : InputTransformation {

    override fun SemanticsPropertyReceiver.applySemantics() {
        maxTextLength = this@PinEntryInputTransformation.length
    }

    override fun TextFieldBuffer.transformInput() {
        val text = toString()
        val old = originalText.toString()
        val accepted = if (text.startsWith(old)) {
            val added = clean(text.substring(old.length))
            // Pasting a complete PIN replaces what was there.
            if (added.length >= this@PinEntryInputTransformation.length && added.length > 1) {
                added
            } else {
                old + added
            }
        } else {
            clean(text)
        }.take(this@PinEntryInputTransformation.length)
        if (accepted != text) {
            replace(0, text.length, accepted)
            placeCursorAtEnd()
        }
    }

    private fun clean(text: String): String = when {
        digitsOnly -> text.filter(Char::isDigit)
        text.length > 1 -> text.filterNot { it.isWhitespace() || it == '-' }
        else -> text
    }
}
