package com.alimuzaffar.lib.widgets.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.ActionMode
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alimuzaffar.lib.widgets.core.TextAnimation
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28, 35], qualifiers = "xhdpi")
class PinEntryTextFieldTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = TextFieldState()
    private val entered = ArrayList<String>()
    private val field get() = rule.onNodeWithTag("field")

    private var mask by mutableStateOf<Char?>(null)
    private var isError by mutableStateOf(false)
    private var length by mutableStateOf(4)

    @Composable
    private fun Field(
        state: TextFieldState,
        modifier: Modifier = Modifier,
        animation: TextAnimation = TextAnimation.POP_IN,
        hint: String? = null,
    ) {
        PinEntryTextField(
            state, modifier.background(Color.White).testTag("field"), length,
            onPinEntered = { entered += it }, animation = animation, mask = mask,
            repeatedHint = hint, isError = isError,
        )
    }

    private fun picture(): Bitmap {
        val bounds = field.fetchSemanticsNode().boundsInWindow
        return rule.runOnUiThread {
            Bitmap.createBitmap(
                bounds.width.toInt(), bounds.height.toInt(), Bitmap.Config.ARGB_8888,
            ).also {
                val canvas = Canvas(it)
                canvas.translate(-bounds.left, -bounds.top)
                rule.activity.window.decorView.draw(canvas)
            }
        }
    }

    /** Frames from 64 to 512 ms below each other, to look at after the test. */
    private fun filmStrip(name: String, change: () -> Unit): List<Bitmap> {
        rule.waitForIdle()
        picture() // Text that was never on screen does not animate.
        rule.mainClock.autoAdvance = false
        change()
        val frames = List(8) { rule.mainClock.advanceTimeBy(64); picture() }
        rule.mainClock.autoAdvance = true
        val strip = Bitmap.createBitmap(
            frames[0].width, frames.sumOf { it.height }, Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(strip)
        frames.forEachIndexed { i, it -> canvas.drawBitmap(it, 0f, i * it.height.toFloat(), null) }
        File("build/frames").apply { mkdirs() }
            .resolve("$name-${android.os.Build.VERSION.SDK_INT}.png")
            .outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return frames
    }

    /** Whether there is a character in each of the cells, ignoring the lines. */
    private fun filledCells(bitmap: Bitmap, cells: Int = 4) = List(cells) { i ->
        val width = bitmap.width / cells
        (i * width until (i + 1) * width).any { x ->
            (0 until bitmap.height - 8).any { AndroidColor.red(bitmap.getPixel(x, it)) < 60 }
        }
    }

    private fun animates(animation: TextAnimation) {
        rule.setContent { Field(state, animation = animation, hint = "#") }
        field.performTextInput("1")
        rule.waitForIdle()
        val frames = filmStrip("$animation") { field.performTextInput("2") }
        assertEquals(listOf(true, true, false, false), filledCells(frames.last()))
        assertFalse(frames[1].sameAs(frames.last()))
        val still = picture()
        assertTrue(frames.last().sameAs(still))
    }

    @Test fun `pop in`() = animates(TextAnimation.POP_IN)
    @Test fun `bottom up`() = animates(TextAnimation.BOTTOM_UP)

    @Test
    fun `right to left starts at the right`() {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Field(state) }
        }
        val frames = filmStrip("rtl") { field.performTextInput("1") }
        assertEquals(listOf(false, false, false, true), filledCells(frames.last()))
    }

    @Test
    fun `reports the PIN once, after the animation`() {
        rule.setContent { Field(state) }
        field.performTextInput("123")
        rule.waitForIdle()
        picture()
        rule.mainClock.autoAdvance = false
        field.performTextInput("4")
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(350)
        assertEquals(emptyList<String>(), entered)
        rule.mainClock.advanceTimeBy(150)
        assertEquals(listOf("1234"), entered)
        rule.mainClock.advanceTimeBy(1000)
        assertEquals(listOf("1234"), entered)
        rule.mainClock.autoAdvance = true

        rule.runOnUiThread { state.setTextAndPlaceCursorAtEnd("9876") }
        finishAnimation()
        rule.runOnUiThread { state.clearText() }
        finishAnimation()
        rule.runOnUiThread { state.setTextAndPlaceCursorAtEnd("9876") }
        finishAnimation()
        assertEquals(listOf("1234", "9876", "9876"), entered)
    }

    /** Being idle does not include the wait for the animation. */
    private fun finishAnimation() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    @Test
    fun `does not report the PIN again after a rotation`() {
        val tester = StateRestorationTester(rule)
        tester.setContent { Field(rememberTextFieldState()) }
        field.performTextInput("1234")
        finishAnimation()
        assertEquals(listOf("1234"), entered)
        tester.emulateSavedInstanceStateRestore()
        finishAnimation()
        assertEquals(listOf("1234"), entered)
        field.performTextReplacement("5678")
        finishAnimation()
        assertEquals(listOf("1234", "5678"), entered)
    }

    private fun paste(text: String): String {
        rule.runOnUiThread {
            val clipboard =
                rule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("", text))
        }
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        field.performSemanticsAction(SemanticsActions.PasteText)
        rule.waitForIdle()
        return state.text.toString()
    }

    @Test
    fun `pastes codes with separators and of the wrong length`() {
        rule.setContent { Field(state) }
        filmStrip("paste") { assertEquals("1234", paste("12-34")) }
        assertEquals("replaces", "5678", paste(" 56 78\n"))
        assertEquals("too long", "1234", paste("123456"))
        rule.runOnUiThread { state.setTextAndPlaceCursorAtEnd("9") }
        assertEquals("replaces what was typed", "1234", paste("1234"))
        assertEquals("1234", paste("Your code is 1234."))
    }

    @Test
    fun `long press shows the menu to paste`() {
        rule.setContent { Field(state) }
        var started: ActionMode? = null
        rule.runOnUiThread {
            val window = rule.activity.window
            window.callback = object : Window.Callback by window.callback {
                override fun onActionModeStarted(mode: ActionMode) {
                    started = mode
                }
            }
            val clipboard =
                rule.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("", "1234"))
        }
        field.performTouchInput { longClick() }
        rule.waitForIdle()
        val menu = started!!.menu
        val titles = List(menu.size()) { menu.getItem(it).title.toString() }
        assertTrue("$titles", "Paste" in titles)
        rule.runOnUiThread {
            menu.performIdentifierAction(menu.getItem(titles.indexOf("Paste")).itemId, 0)
        }
        rule.waitForIdle()
        assertEquals("1234", state.text.toString())
    }

    @Test
    fun `accepts letters with a text keyboard`() {
        val filter = PinEntryInputTransformation(4, digitsOnly = false)
        rule.setContent {
            androidx.compose.foundation.text.BasicTextField(
                state, Modifier.testTag("field"), inputTransformation = filter,
            )
        }
        assertEquals("a1b2", paste("a1-b2"))
    }

    @Test
    fun `selects all of the PIN or nothing`() {
        rule.setContent { Field(state) }
        field.performTextInput("1234")
        field.performTextInputSelection(TextRange(1))
        rule.waitForIdle()
        assertEquals(TextRange(4), state.selection)
        field.performTextInputSelection(TextRange(1, 2))
        rule.waitForIdle()
        assertEquals(TextRange(0, 4), state.selection)
        filmStrip("selected") {}
        field.performSemanticsAction(SemanticsActions.CutText)
        rule.waitForIdle()
        assertEquals("", state.text.toString())
    }

    @Test
    fun `masked PIN is a password that can not be copied`() {
        mask = '\u25CF'
        rule.setContent { Field(state) }
        filmStrip("mask") { field.performTextInput("123") }
        field.performTextInputSelection(TextRange(0, 3))
        rule.waitForIdle()
        val config = field.fetchSemanticsNode().config
        assertFalse(SemanticsActions.CopyText in config)
        assertTrue(SemanticsProperties.Password in config)
        assertEquals(4, config[SemanticsProperties.MaxTextLength])
        assertEquals("1234", paste("1234"))
    }

    @Test
    fun `error, length and width`() {
        var width by mutableStateOf<Modifier>(Modifier)
        rule.setContent { Box(Modifier.width(300.dp)) { Field(state, width) } }
        field.performTextInput("12345")
        rule.waitForIdle()
        assertEquals("1234", state.text.toString())
        val picture = picture()
        assertEquals("4 cells of 48 and 3 spaces of 12 dp", 456, picture.width)

        isError = true
        rule.waitForIdle()
        val error = picture()
        assertEquals(AndroidColor.RED, error.getPixel(10, error.height - 2))

        width = Modifier.fillMaxWidth()
        length = 6
        rule.waitForIdle()
        field.performTextInput("56")
        rule.waitForIdle()
        val wide = picture()
        assertEquals(600, wide.width)
        assertEquals(List(6) { true }, filledCells(wide, 6))

        width = Modifier.width(60.dp)
        rule.waitForIdle()
        filmStrip("narrow") {}
    }
}
