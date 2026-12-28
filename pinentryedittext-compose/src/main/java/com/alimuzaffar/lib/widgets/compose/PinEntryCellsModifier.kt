package com.alimuzaffar.lib.widgets.compose

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import com.alimuzaffar.lib.widgets.core.TextAnimation
import com.alimuzaffar.lib.widgets.core.TextAnimator
import com.alimuzaffar.lib.widgets.core.TextSource
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Goes around the inner text field, and draws the text in cells instead of what is inside. */
internal data class PinEntryCellsElement(
    val state: TextFieldState,
    val length: Int,
    val animation: TextAnimation,
    val mask: Char?,
    val repeatedHint: String?,
    val isError: Boolean,
    val isFocused: Boolean,
    val textStyle: TextStyle,
    val hintColor: Color,
    val selectionColor: Color,
    val cellSize: DpSize,
    val spacing: Dp,
    val textMeasurer: TextMeasurer,
    val drawCell: DrawScope.(PinEntryCell) -> Unit,
) : ModifierNodeElement<PinEntryCellsNode>() {
    override fun create() = PinEntryCellsNode(this)

    // Measures and draws again on its own.
    override fun update(node: PinEntryCellsNode) = node.update(this)

    override fun InspectorInfo.inspectableProperties() {
        name = "pinEntryCells"
    }
}

internal class PinEntryCellsNode(private var params: PinEntryCellsElement) :
    Modifier.Node(), LayoutModifierNode, DrawModifierNode {

    private var cells = List(params.length, ::Cell)
    private var hint: TextLayoutResult? = null
    private val viewport = RectF()
    private var isRightToLeft = false
    private var ticker: Job? = null

    /** Advances only while animating, so that animations start at their first frame. */
    private var clock = 0L

    fun update(new: PinEntryCellsElement) {
        val old = params
        params = new
        if (new.length != old.length) {
            cells.forEach { it.animator.reset() }
            cells = List(new.length, ::Cell)
        }
        if (new.textStyle != old.textStyle || new.textMeasurer != old.textMeasurer ||
            new.repeatedHint != old.repeatedHint || new.hintColor != old.hintColor
        ) {
            cells.forEach { it.layout = null }
            hint = null
        }
    }

    override fun onDetach() {
        cells.forEach { it.animator.reset() }
        ticker = null
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val natural = params.cellSize.width * params.length + params.spacing * (params.length - 1)
        val textHeight = params.textMeasurer.measure("0", params.textStyle).size.height
        val width = constraints.constrainWidth(natural.roundToPx())
        val height = constraints.constrainHeight(
            maxOf(params.cellSize.height.roundToPx(), textHeight),
        )
        val placeable = measurable.measure(Constraints.fixed(width, height))
        return layout(width, height) { placeable.place(0, 0) }
    }

    override fun ContentDrawScope.draw() {
        val text = params.state.text
        val isSelected = !params.state.selection.collapsed
        val scale = coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f

        val length = params.length
        val allSpacing = params.spacing.toPx() * (length - 1)
        val fits = allSpacing < size.width
        // Without room for the spacing asked for, the space gets as wide as the cells.
        val cellWidth =
            if (fits) (size.width - allSpacing) / length else size.width / (2 * length - 1)
        val step = cellWidth + if (fits) params.spacing.toPx() else cellWidth
        viewport.set(0f, 0f, size.width, size.height)
        isRightToLeft = layoutDirection == LayoutDirection.Rtl

        cells.forEachIndexed { i, cell ->
            val left = if (isRightToLeft) size.width - cellWidth - i * step else i * step
            cell.look.isFilled = i < text.length
            cell.look.isNext = i == text.length
            cell.look.isFocused = params.isFocused
            cell.look.isError = params.isError
            inset(left, 0f, size.width - left - cellWidth, 0f) {
                params.drawCell(this, cell.look)
                if (isSelected && cell.look.isFilled) drawRect(params.selectionColor)
            }
            cell.show(if (i < text.length) (params.mask ?: text[i]).toString() else "")
            cell.animator.animation = params.animation
            cell.animator.durationScale = scale
            cell.draw(drawContext.canvas.nativeCanvas, left + cellWidth / 2, size.height / 2)
        }
        if (isAnimating) keepTicking()
    }

    private val isAnimating get() = cells.any { it.animator.isActive }

    private fun keepTicking() {
        if (ticker?.isActive == true) return
        ticker = coroutineScope.launch {
            val start = withFrameMillis { it } - clock
            do {
                withFrameMillis { clock = it - start }
                invalidateDraw()
            } while (isAnimating)
        }
    }

    /** The character in one cell, animated apart from the others. */
    private inner class Cell(index: Int) : TextSource {
        val look = PinEntryCell(index)
        val animator = TextAnimator()

        /** Null until it is needed. */
        var layout: TextLayoutResult? = null

        override var text = ""
            private set

        private var left = 0f
        private var top = 0f

        fun show(text: String) {
            if (text == this.text) return
            this.text = text
            layout = null
            animator.invalidateText()
        }

        fun draw(canvas: Canvas, centerX: Float, centerY: Float) {
            val layout = currentLayout()
            left = (centerX - layout.size.width / 2f).roundToInt().toFloat()
            top = (centerY - layout.size.height / 2f).roundToInt().toFloat()
            val isAnimating = animator.isActive
            if (isAnimating) animator.beforeText(canvas, this, viewport, clock)
            draw(canvas)
            if (isAnimating) animator.afterText(canvas, viewport, clock)
        }

        /** Of the character, or of the hint. */
        private fun currentLayout(): TextLayoutResult {
            if (text.isNotEmpty()) {
                return layout ?: params.textMeasurer.measure(text, params.textStyle)
                    .also { layout = it }
            }
            return hint ?: params.textMeasurer.measure(
                params.repeatedHint.orEmpty(), params.textStyle.copy(color = params.hintColor),
            ).also { hint = it }
        }

        override fun draw(canvas: Canvas) {
            canvas.save()
            canvas.translate(left, top)
            TextPainter.paint(androidx.compose.ui.graphics.Canvas(canvas), currentLayout())
            canvas.restore()
        }

        override fun solidColor(start: Int, end: Int): Int? {
            val style = params.textStyle
            return if (style.brush != null) null else style.color.takeOrElse { Color.Black }.toArgb()
        }

        override fun isRightToLeft(offset: Int) = isRightToLeft

        override fun outline(start: Int, end: Int, out: Path) {
            val size = currentLayout().size
            // Handwriting and italics reach outside of their own width.
            val overhang = size.height / 4f
            out.rewind()
            out.addRect(
                left - overhang, top, left + size.width + overhang, top + size.height,
                Path.Direction.CW,
            )
        }
    }
}
