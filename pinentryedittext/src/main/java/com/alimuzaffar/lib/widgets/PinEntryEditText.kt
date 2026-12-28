/*
 * Copyright 2016 Ali Muzaffar
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.alimuzaffar.lib.widgets

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Parcel
import android.os.Parcelable
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.method.PasswordTransformationMethod
import android.text.method.SingleLineTransformationMethod
import android.util.AttributeSet
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.AnimationUtils
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import com.alimuzaffar.lib.widgets.core.TextAnimation
import com.alimuzaffar.lib.widgets.core.TextAnimator
import com.alimuzaffar.lib.widgets.core.TextSource
import com.alimuzaffar.lib.widgets.pinentry.R
import kotlin.math.roundToInt

/**
 * An EditText for a PIN or one-time code of a fixed length, given by `android:maxLength`. Every
 * character is drawn in a cell of its own, above a line or on a background drawable.
 *
 * Input, autofill and accessibility are those of EditText. As the characters are not where EditText
 * would draw them, it does not offer selecting some of them: a long press shows the platform's menu
 * to paste, or to cut or copy the whole code when it is not masked.
 */
public open class PinEntryEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle,
) : AppCompatEditText(context, attrs, defStyleAttr) {

    public fun interface OnPinEnteredListener {
        public fun onPinEntered(str: CharSequence)
    }

    /** Shows the cells in their error state, until the text changes. */
    public var isError: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private var pinLength = DEFAULT_LENGTH
    private var animation = TextAnimation.POP_IN
    private var isTextAnimated = true
    private var mask: String? = null
    private var repeatedHint: String? = null

    /** Negative to make the space as wide as the cells. */
    private var cellSpacing = dp(24)
    private var textBottomPadding = dp(8)
    private var lineStroke = dp(1)
    private var lineStrokeSelected = dp(2)
    private var pinBackground: Drawable? = null
    private var isBackgroundSquare = false
    private var lineColors: ColorStateList

    private var pinEnteredListener: OnPinEnteredListener? = null
    private var longClickListener: OnLongClickListener? = null
    private val pinEnteredCallback = Runnable { notifyPinEntered() }

    /** The PIN the listener was last called with, null once it is no longer complete. */
    private var enteredPin: String? = null

    private var cells: List<Cell> = emptyList()
    private var cellWidth = 0f
    private var cellStep = 0f
    private val viewport = RectF()
    private val fontMetrics = Paint.FontMetrics()
    private val textBounds = Rect()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var durationScale = 1f

    private val pinFilter: InputFilter = PinFilter()
    private var isPasting = false
    private var editMenu: ActionMode? = null

    /** False while the superclass constructor runs, which already calls overridden methods. */
    private var isInitialized = false

    init {
        var colors: ColorStateList? = null
        context.withStyledAttributes(attrs, R.styleable.PinEntryEditText, defStyleAttr) {
            animation = when (getInt(R.styleable.PinEntryEditText_pinAnimationType, 0)) {
                0 -> TextAnimation.POP_IN
                1 -> TextAnimation.BOTTOM_UP
                else -> TextAnimation.NONE
            }
            mask = getString(R.styleable.PinEntryEditText_pinCharacterMask)
            repeatedHint = getString(R.styleable.PinEntryEditText_pinRepeatedHint)
            lineStroke = getDimension(R.styleable.PinEntryEditText_pinLineStroke, lineStroke)
            lineStrokeSelected =
                getDimension(R.styleable.PinEntryEditText_pinLineStrokeSelected, lineStrokeSelected)
            cellSpacing = getDimension(R.styleable.PinEntryEditText_pinCharacterSpacing, cellSpacing)
            textBottomPadding =
                getDimension(R.styleable.PinEntryEditText_pinTextBottomPadding, textBottomPadding)
            isBackgroundSquare =
                getBoolean(R.styleable.PinEntryEditText_pinBackgroundIsSquare, isBackgroundSquare)
            pinBackground = getDrawable(R.styleable.PinEntryEditText_pinBackgroundDrawable)
            colors = getColorStateList(R.styleable.PinEntryEditText_pinLineColors)
        }
        context.withStyledAttributes(attrs, intArrayOf(android.R.attr.maxLength), defStyleAttr) {
            pinLength = getInt(0, DEFAULT_LENGTH).coerceAtLeast(1)
        }
        lineColors = colors ?: defaultLineColors()
        cells = List(pinLength) { Cell() }

        background = null
        isSingleLine = true
        // Neither the cursor nor its handles would be at the right place.
        isCursorVisible = false
        super.setCustomSelectionActionModeCallback(NoSelection())
        super.setOnLongClickListener {
            longClickListener?.onLongClick(this) == true || showEditMenu()
        }
        if (mask.isNullOrEmpty() && isPasswordInputType(inputType)) mask = DEFAULT_MASK
        isInitialized = true
        filters = filters
        updateMask()
    }

    private fun dp(value: Int) = value * resources.displayMetrics.density

    private fun defaultLineColors(): ColorStateList {
        val selected = TypedValue()
        context.theme.resolveAttribute(androidx.appcompat.R.attr.colorControlActivated, selected, true)
        return ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_selected),
                intArrayOf(android.R.attr.state_active),
                intArrayOf(),
            ),
            intArrayOf(selected.data, Color.RED, ContextCompat.getColor(context, R.color.pin_normal)),
        )
    }

    // region Settings

    /** Sets the number of characters, and clears the text. */
    public fun setMaxLength(maxLength: Int) {
        pinLength = maxLength.coerceAtLeast(1)
        cells.forEach { it.animator.reset() }
        cells = List(pinLength) { Cell() }
        setText(null)
        requestLayout()
        invalidate()
    }

    /** Shows [mask] instead of the characters, or the characters themselves if it is null. */
    public fun setMask(mask: String?) {
        this.mask = mask
        updateMask()
    }

    /** Sets the text to show in every empty cell. */
    public fun setSingleCharHint(hint: String?) {
        repeatedHint = hint
        invalidate()
    }

    /** Sets the line colors, for the states selected, active (which means error) and focused. */
    public fun setPinLineColors(colors: ColorStateList) {
        lineColors = colors
        invalidate()
    }

    /** Sets the drawable to show behind every character, instead of the line below it. */
    public fun setPinBackground(pinBackground: Drawable?) {
        this.pinBackground = pinBackground
        requestLayout()
        invalidate()
    }

    /** Sets whether to animate characters, in the way given by the `pinAnimationType` attribute. */
    public fun setAnimateText(animate: Boolean) {
        isTextAnimated = animate
    }

    /** Sets the listener to call, after the animation, when all characters have been entered. */
    public fun setOnPinEnteredListener(listener: OnPinEnteredListener?) {
        pinEnteredListener = listener
    }

    /** Requests focus and shows the keyboard. */
    public fun focus() {
        requestFocus()
        context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, 0)
    }

    // endregion

    // region Text

    override fun setInputType(type: Int) {
        super.setInputType(type)
        if (!isInitialized) return
        if (!isPasswordInputType(type)) {
            setMask(null)
        } else if (mask.isNullOrEmpty()) {
            setMask(DEFAULT_MASK)
        } else {
            updateMask()
        }
    }

    private val isMasked get() = !mask.isNullOrEmpty()

    /** Also makes Android treat masked text as a password: not read out loud, nor copied. */
    private fun updateMask() {
        if (isMasked) {
            transformationMethod = PasswordTransformationMethod.getInstance()
        } else if (transformationMethod is PasswordTransformationMethod) {
            transformationMethod = SingleLineTransformationMethod.getInstance()
        }
        updateCells()
    }

    private fun updateCells() {
        val text = text ?: ""
        cells.forEachIndexed { i, cell -> cell.show(if (i < text.length) shownText(text, i) else "") }
        invalidate()
    }

    private fun shownText(text: CharSequence, index: Int): String {
        val mask = mask
        return when {
            mask.isNullOrEmpty() -> text[index].toString()
            // A single character, which for emoji is several chars.
            mask.any(Char::isSurrogate) -> mask
            else -> mask[index % mask.length].toString()
        }
    }

    override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
        super.onTextChanged(text, start, before, count)
        if (!isInitialized) return
        editMenu?.finish()
        isError = false
        updateCells()

        removeCallbacks(pinEnteredCallback)
        val isComplete = length() == pinLength
        if (!isComplete) enteredPin = null
        if (isComplete && text.toString() != enteredPin) {
            if (currentAnimation() != TextAnimation.NONE && isAttachedToWindow && isLaidOut) {
                postDelayed(pinEnteredCallback, (ANIMATION_MILLIS * durationScale).toLong())
            } else {
                notifyPinEntered()
            }
        }
    }

    private fun notifyPinEntered() {
        val pin = text ?: return
        enteredPin = pin.toString()
        pinEnteredListener?.onPinEntered(pin)
    }

    override fun setFilters(filters: Array<InputFilter>) {
        if (!isInitialized) return super.setFilters(filters)
        super.setFilters(arrayOf(pinFilter, *filters.filter { it !== pinFilter }.toTypedArray()))
    }

    private inner class PinFilter : InputFilter {
        override fun filter(
            source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int,
        ): CharSequence? {
            // Fields for digits have a key listener that filters. It has to go first, or the dash
            // in 12-34 would count as one of the four characters.
            var accepted = (keyListener as? InputFilter)
                ?.filter(source, start, end, dest, dstart, dend)
                ?: source.subSequence(start, end)
            if (isPasting) accepted = accepted.filterNot { it.isWhitespace() || it == '-' }
            val room = (pinLength - (dest.length - (dend - dstart))).coerceAtLeast(0)
            return when {
                accepted.length > room -> accepted.subSequence(0, room)
                accepted.length == end - start -> null
                else -> accepted
            }
        }
    }

    // endregion

    // region Cut, copy and paste

    override fun performClick(): Boolean {
        editMenu?.finish()
        setSelection(length())
        return super.performClick()
    }

    override fun setOnLongClickListener(l: OnLongClickListener?) {
        longClickListener = l
    }

    override fun setCustomSelectionActionModeCallback(actionModeCallback: ActionMode.Callback?) {
        throw UnsupportedOperationException("setCustomSelectionActionModeCallback() not supported.")
    }

    override fun onTextContextMenuItem(id: Int): Boolean = when (id) {
        android.R.id.cut, android.R.id.copy -> !isMasked && editWholePin(id)
        android.R.id.paste, android.R.id.pasteAsPlainText -> {
            isPasting = true
            try {
                editWholePin(id)
            } finally {
                isPasting = false
            }
        }
        else -> super.onTextContextMenuItem(id)
    }

    private fun editWholePin(id: Int): Boolean {
        selectAll()
        return super.onTextContextMenuItem(id).also { setSelection(length()) }
    }

    private fun showEditMenu(): Boolean {
        requestFocus()
        setSelection(length())
        editMenu = startActionMode(EditMenu(), ActionMode.TYPE_FLOATING)
        return true
    }

    /** The menu EditText itself shows, for the PIN as a whole. */
    private inner class EditMenu : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val canEdit = isEnabled && keyListener != null
            if (!isMasked && length() > 0) {
                if (canEdit) menu.add(0, android.R.id.cut, 0, android.R.string.cut)
                menu.add(0, android.R.id.copy, 1, android.R.string.copy)
            }
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            if (canEdit && clipboard?.hasPrimaryClip() == true) {
                menu.add(0, android.R.id.paste, 2, android.R.string.paste)
            }
            return menu.hasVisibleItems()
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            mode.finish()
            return onTextContextMenuItem(item.itemId)
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            editMenu = null
        }
    }

    private class NoSelection : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu) = false
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false
        override fun onDestroyActionMode(mode: ActionMode) = Unit
    }

    // endregion

    // region Layout

    /** Sets [cellWidth] and [cellStep], the distance from one cell to the next. */
    private fun layOutCells(viewWidth: Int) {
        val available = (viewWidth - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val allSpacing = cellSpacing * (pinLength - 1)
        if (cellSpacing >= 0 && allSpacing < available) {
            cellWidth = (available - allSpacing) / pinLength
            cellStep = cellWidth + cellSpacing
        } else {
            // Also when there is no room for the spacing asked for.
            cellWidth = available / (2 * pinLength - 1)
            cellStep = cellWidth * 2
        }
    }

    private fun widthFor(cellSize: Float): Float =
        cellSize * pinLength + (if (cellSpacing < 0) cellSize else cellSpacing) * (pinLength - 1)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val horizontalPadding = paddingLeft + paddingRight
        val verticalPadding = paddingTop + paddingBottom
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val maxWidth = MeasureSpec.getSize(widthMeasureSpec)

        val wantedWidth = when {
            widthMode == MeasureSpec.EXACTLY -> maxWidth
            isBackgroundSquare && heightMode == MeasureSpec.EXACTLY -> {
                val cellSize = MeasureSpec.getSize(heightMeasureSpec) - verticalPadding
                widthFor(cellSize.toFloat()).roundToInt() + horizontalPadding
            }
            isBackgroundSquare && widthMode == MeasureSpec.AT_MOST -> maxWidth
            else -> widthFor(lineHeight.toFloat()).roundToInt() + horizontalPadding
        }
        val width = resolveSize(maxOf(wantedWidth, suggestedMinimumWidth, minWidth), widthMeasureSpec)
        layOutCells(width)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec,
        )

        val height = when {
            isBackgroundSquare -> cellWidth.roundToInt() + verticalPadding
            pinBackground != null -> maxOf(
                measuredHeight, backgroundHeight().roundToInt() + verticalPadding,
            )
            else -> measuredHeight
        }
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    private fun backgroundHeight(): Float {
        paint.getTextBounds("|", 0, 1, textBounds)
        return textBounds.height() + textBottomPadding * 2
    }

    // endregion

    // region Drawing

    /** The character in one cell, animated apart from the others. */
    private inner class Cell : TextSource {
        val animator = TextAnimator()

        override var text = ""
            private set

        private var centerX = 0f
        private var baseline = 0f

        fun show(text: String) {
            if (text == this.text) return
            this.text = text
            animator.invalidateText()
        }

        fun draw(canvas: Canvas, centerX: Float, baseline: Float, now: Long) {
            this.centerX = centerX
            this.baseline = baseline
            val isAnimating = animator.isActive
            if (isAnimating) animator.beforeText(canvas, this, viewport, now)
            if (text.isEmpty()) drawHint(canvas) else draw(canvas)
            if (isAnimating) animator.afterText(canvas, viewport, now)
        }

        private fun drawHint(canvas: Canvas) {
            val hint = repeatedHint ?: return
            paint.color = currentHintTextColor
            canvas.drawText(hint, centerX - paint.measureText(hint) / 2, baseline, paint)
        }

        override fun draw(canvas: Canvas) {
            paint.color = currentTextColor
            canvas.drawText(text, centerX - paint.measureText(text) / 2, baseline, paint)
        }

        override fun solidColor(start: Int, end: Int) = currentTextColor

        override fun isRightToLeft(offset: Int) = false

        override fun outline(start: Int, end: Int, out: Path) {
            paint.getFontMetrics(fontMetrics)
            // Handwriting, italics and emoji reach outside of this.
            val overhang = paint.textSize / 4
            val halfWidth = paint.measureText(text) / 2 + overhang
            out.rewind()
            out.addRect(
                centerX - halfWidth, baseline + fontMetrics.top - overhang,
                centerX + halfWidth, baseline + fontMetrics.bottom + overhang, Path.Direction.CW,
            )
        }
    }

    private fun currentAnimation() =
        if (isTextAnimated && durationScale > 0) animation else TextAnimation.NONE

    // The lines and characters are not where TextView would draw them, so it does not draw at all.
    override fun onDraw(canvas: Canvas) {
        val now = AnimationUtils.currentAnimationTimeMillis()
        val pinBackground = pinBackground
        val filled = length()
        val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val bottom = (height - paddingBottom).toFloat()
        val backgroundTop = when {
            pinBackground == null -> bottom
            isBackgroundSquare -> paddingTop.toFloat()
            else -> bottom - backgroundHeight()
        }
        layOutCells(width)
        viewport.set(0f, 0f, width.toFloat(), height.toFloat())

        canvas.save()
        // TextView may scroll to where it thinks that the cursor is.
        canvas.translate(scrollX.toFloat(), scrollY.toFloat())
        var isAnimating = false
        cells.forEachIndexed { i, cell ->
            val left = if (isRtl) {
                width - paddingRight - cellWidth - i * cellStep
            } else {
                paddingLeft + i * cellStep
            }
            if (pinBackground != null) {
                pinBackground.state = backgroundState(isFilled = i < filled, isNext = i == filled)
                pinBackground.setBounds(
                    left.roundToInt(), backgroundTop.roundToInt(),
                    (left + cellWidth).roundToInt(), bottom.roundToInt(),
                )
                pinBackground.draw(canvas)
            }
            cell.animator.animation = currentAnimation()
            cell.animator.durationScale = durationScale
            cell.draw(canvas, left + cellWidth / 2, bottom - textBottomPadding, now)
            isAnimating = isAnimating || cell.animator.isActive
            if (pinBackground == null) {
                linePaint.strokeWidth = if (isFocused) lineStrokeSelected else lineStroke
                linePaint.color = lineColors.getColorForState(lineState(i <= filled), Color.GRAY)
                canvas.drawLine(left, bottom, left + cellWidth, bottom, linePaint)
            }
        }
        canvas.restore()
        if (isAnimating) postInvalidateOnAnimation()
    }

    private fun lineState(isFilledOrNext: Boolean) = when {
        isError -> STATE_ERROR
        !isFocused -> STATE_NONE
        isFilledOrNext -> STATE_SELECTED
        else -> STATE_FOCUSED
    }

    private fun backgroundState(isFilled: Boolean, isNext: Boolean) = when {
        isError -> STATE_ERROR
        !isFocused -> if (isFilled) STATE_FILLED else STATE_NONE
        isNext -> STATE_FOCUSED_NEXT
        isFilled -> STATE_FOCUSED_FILLED
        else -> STATE_FOCUSED
    }

    // endregion

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        durationScale = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        )
        if (length() == pinLength && enteredPin == null) post(pinEnteredCallback)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // After a rotation the new field calls the listener.
        removeCallbacks(pinEnteredCallback)
        editMenu?.finish()
        cells.forEach { it.animator.reset() }
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        if (isInitialized && !focused) editMenu?.finish()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isContentInvalid = isError
        info.maxTextLength = pinLength
    }

    // region Saved state

    override fun onSaveInstanceState(): Parcelable =
        SavedState(super.onSaveInstanceState(), isError, isEntered = enteredPin != null)

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state !is SavedState) return super.onRestoreInstanceState(state)
        // The listener already knows about this PIN.
        val listener = pinEnteredListener
        if (state.isEntered) pinEnteredListener = null
        super.onRestoreInstanceState(state.superState)
        pinEnteredListener = listener
        if (state.isEntered) {
            removeCallbacks(pinEnteredCallback)
            enteredPin = text.toString()
        }
        isError = state.isError
    }

    private class SavedState : BaseSavedState {
        val isError: Boolean
        val isEntered: Boolean

        constructor(superState: Parcelable?, isError: Boolean, isEntered: Boolean) : super(superState) {
            this.isError = isError
            this.isEntered = isEntered
        }

        constructor(source: Parcel) : super(source) {
            isError = source.readInt() != 0
            isEntered = source.readInt() != 0
        }

        override fun writeToParcel(out: Parcel, flags: Int) {
            super.writeToParcel(out, flags)
            out.writeInt(if (isError) 1 else 0)
            out.writeInt(if (isEntered) 1 else 0)
        }

        companion object {
            @JvmField
            val CREATOR = object : Parcelable.Creator<SavedState> {
                override fun createFromParcel(source: Parcel) = SavedState(source)
                override fun newArray(size: Int) = arrayOfNulls<SavedState>(size)
            }
        }
    }

    // endregion

    public companion object {
        public const val DEFAULT_MASK: String = "\u25CF"

        private const val DEFAULT_LENGTH = 4

        /** How long the longest animation takes, see [TextAnimation]. */
        private const val ANIMATION_MILLIS = 400

        private val STATE_NONE = intArrayOf()
        private val STATE_ERROR = intArrayOf(android.R.attr.state_active)
        private val STATE_SELECTED = intArrayOf(android.R.attr.state_selected)
        private val STATE_FOCUSED = intArrayOf(android.R.attr.state_focused)
        private val STATE_FILLED = intArrayOf(android.R.attr.state_checked)
        private val STATE_FOCUSED_NEXT =
            intArrayOf(android.R.attr.state_focused, android.R.attr.state_selected)
        private val STATE_FOCUSED_FILLED =
            intArrayOf(android.R.attr.state_focused, android.R.attr.state_checked)

        private fun isPasswordInputType(inputType: Int): Boolean {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            return when (inputType and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
        }
    }
}
