package com.alimuzaffar.lib.widgets

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.util.SparseArray
import android.view.ActionMode
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import com.alimuzaffar.lib.widgets.pinentry.R
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28, 35], qualifiers = "xhdpi")
class PinEntryEditTextTest {
    class MenuActivity : Activity() {
        var menu: ActionMode? = null

        override fun onActionModeStarted(mode: ActionMode) {
            super.onActionModeStarted(mode)
            menu = mode
        }

        override fun onActionModeFinished(mode: ActionMode) {
            super.onActionModeFinished(mode)
            menu = null
        }
    }

    private lateinit var activity: MenuActivity
    private lateinit var field: PinEntryEditText
    private val entered = ArrayList<String>()

    private val clipboard
        get() = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    @Before
    fun setUp() {
        val controller = Robolectric.buildActivity(MenuActivity::class.java)
        activity = controller.get()
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat_Light)
        activity.applicationInfo.flags =
            activity.applicationInfo.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
        controller.setup()
        show(PinEntryEditText(activity))
    }

    private fun show(view: PinEntryEditText, width: Int = 600) {
        field = view
        view.id = android.R.id.text1
        if (view.inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_NUMBER) {
            view.inputType = InputType.TYPE_CLASS_NUMBER
        }
        view.setOnPinEnteredListener { entered += it.toString() }
        activity.setContentView(FrameLayout(activity).apply {
            addView(view, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT))
        })
        view.requestFocus()
        frame()
    }

    private fun frame(): Bitmap {
        shadowOf(Looper.getMainLooper()).idle()
        val parent = field.parent as View
        parent.measure(
            MeasureSpec.makeMeasureSpec(720, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(800, MeasureSpec.AT_MOST),
        )
        parent.layout(0, 0, parent.measuredWidth, parent.measuredHeight)
        return Bitmap.createBitmap(
            field.width.coerceAtLeast(1), field.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888,
        ).also {
            val canvas = Canvas(it)
            canvas.drawColor(Color.WHITE)
            canvas.translate(-field.scrollX.toFloat(), -field.scrollY.toFloat())
            field.draw(canvas)
        }
    }

    private fun advance(millis: Long) =
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun settle(): Bitmap {
        frame()
        advance(450)
        return frame()
    }

    /** Frames from 0 to 420 ms below each other, to look at after the test. */
    private fun filmStrip(name: String): List<Bitmap> {
        val frames = List(8) { i -> if (i > 0) advance(60); frame() }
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

    /** Whether there is a character, ignoring the lines, in each of the cells from left to right. */
    private fun filledCells(bitmap: Bitmap, cells: Int = 4) = List(cells) { i ->
        val width = bitmap.width / cells
        (i * width until (i + 1) * width).any { x ->
            (0 until bitmap.height - 30).any { Color.red(bitmap.getPixel(x, it)) < 100 }
        }
    }

    private fun attributes(vararg values: Pair<Int, String>): PinEntryEditText {
        @Suppress("DEPRECATION")
        val builder = Robolectric.buildAttributeSet()
        for ((name, value) in values) builder.addAttribute(name, value)
        return PinEntryEditText(activity, builder.build())
    }

    @Test
    fun `characters animate one by one and end at rest`() {
        for ((name, type) in listOf("popIn" to "popIn", "fromBottom" to "fromBottom")) {
            show(attributes(android.R.attr.textSize to "24sp", R.attr.pinAnimationType to type))
            field.append("1")
            settle()
            field.append("2")
            val frames = filmStrip(name)
            assertEquals(listOf(true, false, false, false), filledCells(frames[0]))
            assertEquals(listOf(true, true, false, false), filledCells(frames.last()))
            assertFalse(frames[2].sameAs(frames.last()))
            // What it looks like when nothing was animated.
            field.setAnimateText(false)
            field.setText("12")
            assertTrue(frames.last().sameAs(frame()))
        }
    }

    @Test
    fun `typing during an animation does not end it`() {
        field.append("1")
        frame()
        advance(60)
        field.append("2")
        val frames = filmStrip("fast-typing")
        assertFalse(frames[1].sameAs(frames.last()))
        assertEquals(listOf(true, true, false, false), filledCells(frames.last()))
    }

    @Test
    fun `hint, mask, emoji mask and transparent text`() {
        show(attributes(R.attr.pinRepeatedHint to "#", android.R.attr.textSize to "24sp"))
        field.setMask("*")
        field.append("12")
        filmStrip("mask-hint")
        field.setMask("\uD83D\uDE00")
        field.append("3")
        filmStrip("mask-emoji")

        show(PinEntryEditText(activity))
        field.setTextColor(Color.TRANSPARENT)
        field.append("12")
        assertTrue(filmStrip("transparent").all { true !in filledCells(it) })
    }

    @Test
    fun `right to left starts at the right`() {
        field.layoutDirection = View.LAYOUT_DIRECTION_RTL
        frame()
        field.append("1")
        assertEquals(listOf(false, false, false, true), filledCells(filmStrip("rtl").last()))
    }

    @Test
    fun `error colors the lines until the text changes`() {
        field.append("1")
        val normal = settle()
        field.isError = true
        val error = frame()
        assertFalse(normal.sameAs(error))
        assertEquals(Color.RED, error.getPixel(20, error.height - field.paddingBottom - 1))
        field.append("2")
        assertFalse(field.isError)
    }

    @Test
    fun `listener is called once, after the animation`() {
        field.append("123")
        settle()
        field.append("4")
        frame()
        advance(300)
        assertEquals(emptyList<String>(), entered)
        val atRest = run { advance(110); frame() }
        assertEquals(listOf("1234"), entered)
        advance(1000)
        assertTrue(atRest.sameAs(frame()))
        field.setText("1234")
        advance(1000)
        assertEquals(listOf("1234"), entered)

        field.setText("9876")
        advance(1000)
        assertEquals(listOf("1234", "9876"), entered)
    }

    @Test
    fun `listener is not called when the last character is deleted during its animation`() {
        field.append("1234")
        frame()
        advance(100)
        field.text!!.delete(3, 4)
        advance(1000)
        assertEquals(emptyList<String>(), entered)
        field.append("4")
        advance(1000)
        assertEquals(listOf("1234"), entered)
    }

    @Test
    fun `listener is called right away without animations`() {
        field.setAnimateText(false)
        field.append("1234")
        assertEquals(listOf("1234"), entered)
        entered.clear()

        Settings.Global.putFloat(
            activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f,
        )
        show(PinEntryEditText(activity))
        field.append("1234")
        assertEquals(listOf("1234"), entered)
        assertEquals(List(4) { true }, filledCells(frame()))
    }

    private fun recreate() {
        val state = SparseArray<Parcelable>()
        field.saveHierarchyState(state)
        val parcel = Parcel.obtain()
        parcel.writeParcelable(state[android.R.id.text1], 0)
        parcel.setDataPosition(0)
        @Suppress("DEPRECATION")
        val copy = parcel.readParcelable<Parcelable>(javaClass.classLoader)
        state.put(android.R.id.text1, copy)
        show(PinEntryEditText(activity))
        field.restoreHierarchyState(state)
        advance(1000)
    }

    @Test
    fun `rotation keeps text and error, and does not enter the PIN again`() {
        field.append("1234")
        frame()
        advance(100)
        recreate()
        assertEquals("before it was reported", listOf("1234"), entered)
        field.isError = true
        recreate()
        assertEquals("after it was reported", listOf("1234"), entered)
        assertEquals("1234", field.text.toString())
        assertTrue(field.isError)
    }

    private fun menuItems(): List<Int> {
        assertTrue(field.performLongClick())
        val menu = activity.menu?.menu ?: return emptyList()
        return List(menu.size()) { menu.getItem(it).itemId }
    }

    private fun paste(text: String): String {
        clipboard.setPrimaryClip(ClipData.newPlainText("", text))
        assertTrue(android.R.id.paste in menuItems())
        val paste = activity.menu!!.menu.findItem(android.R.id.paste)
        field.selectAll()
        field.setSelection(field.length())
        assertTrue(activity.menu!!.menu.performIdentifierAction(paste.itemId, 0))
        assertNull(activity.menu)
        assertEquals(field.length(), field.selectionStart)
        return field.text.toString()
    }

    @Test
    fun `long press shows the menu to paste`() {
        assertEquals("1234", paste("1234"))
        filmStrip("paste")
        assertEquals("replaces", "5678", paste("56-78"))
        assertEquals("9012", paste(" 90 12 \n"))
        assertEquals("too long", "1234", paste("123456"))
        assertEquals("1234", paste("Your code is 1234."))
        field.inputType = InputType.TYPE_CLASS_TEXT
        assertEquals("a1b2", paste("a1-b2"))
    }

    @Test
    fun `copies and cuts all of a visible PIN`() {
        field.setAnimateText(false)
        field.append("1234")
        assertEquals(listOf(android.R.id.cut, android.R.id.copy), menuItems())
        field.onTextContextMenuItem(android.R.id.copy)
        assertEquals("1234", clipboard.primaryClip!!.getItemAt(0).text.toString())
        field.onTextContextMenuItem(android.R.id.cut)
        assertEquals("", field.text.toString())
    }

    @Test
    fun `masked PIN can be pasted but not copied, and is a password for accessibility`() {
        for (mask in listOf(null, "*")) {
            show(PinEntryEditText(activity))
            if (mask != null) {
                field.setMask(mask)
            } else {
                field.inputType =
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            assertEquals("1234", paste("1234"))
            assertEquals(listOf(android.R.id.paste), menuItems())
            field.onTextContextMenuItem(android.R.id.copy)
            field.onTextContextMenuItem(android.R.id.cut)
            assertEquals("1234", field.text.toString())
            val info = field.createAccessibilityNodeInfo()
            assertTrue(info.isPassword)
            assertTrue(info.isEditable)
            assertEquals(4, info.maxTextLength)
            assertFalse("${info.text}", "123" in "${info.text}")
        }
    }

    @Test
    fun `length from XML and from code`() {
        show(attributes(android.R.attr.maxLength to "6"))
        field.append("12345678")
        assertEquals("123456", field.text.toString())
        settle()
        assertEquals(listOf("123456"), entered)

        field.setMaxLength(3)
        assertEquals("", field.text.toString())
        field.filters = arrayOf(InputFilter.AllCaps())
        field.append("7890")
        assertEquals("789", field.text.toString())
        assertEquals(listOf(true, true, true), filledCells(settle(), 3))
        assertEquals(listOf("123456", "789"), entered)

        show(attributes(android.R.attr.maxLength to "@android:integer/config_shortAnimTime"))
        field.append("1".repeat(300))
        assertEquals("from a resource", 200, field.length())

        field.setMaxLength(8)
        field.append("12345678")
        assertEquals(List(8) { true }, filledCells(settle(), 8))
    }

    @Test
    fun `is wide enough with wrap_content and draws when there is no room`() {
        show(PinEntryEditText(activity), FrameLayout.LayoutParams.WRAP_CONTENT)
        val empty = field.width
        field.append("1234")
        assertEquals(List(4) { true }, filledCells(settle()))
        assertEquals(empty, field.width)
        field.minWidth = 500
        frame()
        assertEquals(500, field.width)

        show(PinEntryEditText(activity), 120)
        field.append("1234")
        filmStrip("narrow")
        show(PinEntryEditText(activity), 0)
        field.append("1234")
        frame()
    }

    @Test
    fun `square backgrounds, by the old class name`() {
        @Suppress("DEPRECATION")
        val attributes = Robolectric.buildAttributeSet()
            .addAttribute(android.R.attr.maxLength, "6")
            .addAttribute(android.R.attr.textSize, "24sp")
            .addAttribute(R.attr.pinBackgroundDrawable, "@android:drawable/btn_default")
            .addAttribute(R.attr.pinBackgroundIsSquare, "true")
            .addAttribute(R.attr.pinCharacterSpacing, "4dp")
            .addAttribute(R.attr.pinTextBottomPadding, "16dp")
            .addAttribute(R.attr.pinAnimationType, "fromBottom")
            .build()
        @Suppress("DEPRECATION")
        val old = com.alimuzaffar.lib.pin.PinEntryEditText(activity, attributes)
        old.setPadding(0, 0, 0, 0)
        show(old, 616)
        assertEquals(96, field.height)
        field.append("123")
        settle()
        field.append("4")
        filmStrip("background")
    }

    @Test
    fun `backgrounds are not cut off`() {
        show(attributes(R.attr.pinBackgroundDrawable to "@android:color/black"))
        val picture = frame()
        assertTrue(field.height >= 32 + field.paddingBottom)
        assertEquals(Color.WHITE, picture.getPixel(20, field.paddingTop / 2))
    }
}
