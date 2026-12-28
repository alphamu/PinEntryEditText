package com.alimuzaffar.lib.pin

import android.content.Context
import android.util.AttributeSet
import com.alimuzaffar.lib.widgets.PinEntryEditText as NewPinEntryEditText

/** Keeps existing layouts and code working. */
@Deprecated(
    "Moved to com.alimuzaffar.lib.widgets",
    ReplaceWith("PinEntryEditText", "com.alimuzaffar.lib.widgets.PinEntryEditText"),
)
public open class PinEntryEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle,
) : NewPinEntryEditText(context, attrs, defStyleAttr) {

    public fun interface OnPinEnteredListener : NewPinEntryEditText.OnPinEnteredListener
}
