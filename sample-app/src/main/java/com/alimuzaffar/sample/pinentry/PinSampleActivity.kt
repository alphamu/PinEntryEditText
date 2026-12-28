package com.alimuzaffar.sample.pinentry

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.alimuzaffar.lib.widgets.PinEntryEditText
import com.alimuzaffar.lib.widgets.compose.PinEntryCell
import com.alimuzaffar.lib.widgets.compose.PinEntryTextField
import com.alimuzaffar.lib.widgets.core.TextAnimation
import kotlinx.coroutines.delay

class PinSampleActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PinSample() }
    }
}

@Composable
private fun PinSample() {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Title("Compose")
        CheckedPin()
        MaskedPin()
        Title("Views")
        ViewPins()
    }
}

/** Only accepts 1234. */
@Composable
private fun CheckedPin() {
    val context = LocalContext.current
    val state = rememberTextFieldState()
    var isError by remember { mutableStateOf(false) }
    PinEntryTextField(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentType = ContentType.SmsOtpCode },
        repeatedHint = "#",
        isError = isError,
        onPinEntered = { pin ->
            if (pin == "1234") {
                Toast.makeText(context, "Success", Toast.LENGTH_SHORT).show()
            } else {
                isError = true
            }
        },
    )
    LaunchedEffect(isError) {
        if (isError) {
            delay(1000)
            state.clearText()
            isError = false
        }
    }
}

@Composable
private fun MaskedPin() {
    PinEntryTextField(
        state = rememberTextFieldState(),
        length = 6,
        mask = '\u25CF',
        animation = TextAnimation.BOTTOM_UP,
        spacing = 4.dp,
        drawCell = { drawBox(it) },
    )
}

private fun DrawScope.drawBox(cell: PinEntryCell) {
    val radius = CornerRadius(8.dp.toPx())
    drawRoundRect(Color(0xFFEEEEEE), cornerRadius = radius)
    if (cell.isNext && cell.isFocused) {
        drawRoundRect(Color(0xFFFF4081), cornerRadius = radius, style = Stroke(2.dp.toPx()))
    }
}

/** From an XML layout, for apps that do not use Compose. */
@Composable
private fun ViewPins() {
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { context ->
            val parent = LayoutInflater.from(context).inflate(R.layout.view_pins, null) as ViewGroup
            val field = parent.findViewById<PinEntryEditText>(R.id.txt_pin_entry)
            field.setOnPinEnteredListener { pin ->
                if (pin.toString() == "1234") {
                    Toast.makeText(context, "Success", Toast.LENGTH_SHORT).show()
                } else {
                    field.isError = true
                    field.postDelayed({ field.setText(null) }, 1000)
                }
            }
            parent
        },
    )
}

@Composable
private fun Title(text: String) {
    BasicText(text, style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold))
}
