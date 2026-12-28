# PinEntryEditText for Android

[![Maven Central](https://img.shields.io/maven-central/v/com.alimuzaffar.lib/pinentryedittext?label=Maven%20Central)](https://central.sonatype.com/artifact/com.alimuzaffar.lib/pinentryedittext)

A text field for PINs and one-time codes, with a cell for every character, for Jetpack Compose and
for XML layouts.

![Typing PINs into lines, masked cells and rounded boxes](docs/demo.gif)

- Any number of characters, which pop in or slide up as you type or paste.
- Lines or your own drawing behind each character, for filled, next, focused and error states.
- Any character as a mask, and a hint repeated in every empty cell.
- The keyboard, autofill, paste and accessibility are those of Compose's `BasicTextField` or of
  `EditText`. Pasting `123-456` or `Your code is 123456` works.
- Works on Android 6.0 (API 23) and later.

## Setup

Add the one that fits your app:

```kotlin
dependencies {
    // For Jetpack Compose
    implementation("com.alimuzaffar.lib:pinentryedittext-compose:3.0.1")

    // Or for XML layouts
    implementation("com.alimuzaffar.lib:pinentryedittext:3.0.1")
}
```

You do not need to `exclude` anything. AppCompat, Compose and Kotlin are not part of these
libraries, they are only listed as dependencies.

## Compose

```kotlin
val state = rememberTextFieldState()

PinEntryTextField(
    state = state,
    length = 6,
    mask = '●', // leave out to show the characters
    onPinEntered = { pin -> verify(pin) },
    modifier = Modifier.semantics { contentType = ContentType.SmsOtpCode },
)
```

The content type lets Android offer codes from text messages. Leave it out for a PIN that the user
has to remember.

`drawCell` draws what is behind a character. The default is `PinEntryDefaults.drawLine()`, which
takes colors:

```kotlin
drawCell = { cell ->
    drawRoundRect(
        color = when {
            cell.isError -> Color.Red
            cell.isFocused && cell.isNext -> Color.Cyan
            else -> Color.LightGray
        },
        cornerRadius = CornerRadius(8.dp.toPx()),
    )
}
```

## XML

```xml
<com.alimuzaffar.lib.widgets.PinEntryEditText
    android:id="@+id/pin"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:autofillHints="smsOTPCode"
    android:background="@null"
    android:inputType="number"
    android:maxLength="6"
    android:textSize="20sp" />
```

```kotlin
val field = findViewById<PinEntryEditText>(R.id.pin)
field.setOnPinEnteredListener { pin ->
    if (pin.toString() != "123456") field.isError = true // until the text changes
}
```

| Attribute | What it sets | Default |
| --- | --- | --- |
| `android:maxLength` | number of characters | 4 |
| `pinAnimationType` | `popIn`, `fromBottom` or `none` | `popIn` |
| `pinCharacterMask` | character to show instead of the text | `●` for passwords |
| `pinRepeatedHint` | text to show in every empty cell | |
| `pinCharacterSpacing` | space between cells, negative for as wide as the cells | `24dp` |
| `pinTextBottomPadding` | space below the characters | `8dp` |
| `pinLineStroke`, `pinLineStrokeSelected` | height of the lines, without and with focus | `1dp`, `2dp` |
| `pinLineColors` | line colors, by state | |
| `pinBackgroundDrawable` | drawable behind each character, instead of the line | |
| `pinBackgroundIsSquare` | makes the cells square | `false` |

States of the drawable and the line colors:

| State | Drawable | Line |
| --- | --- | --- |
| Error | `state_active` | `state_active` |
| Has a character | `state_checked` | `state_selected`, with focus |
| Next character goes here | `state_selected`, `state_focused` | `state_selected` |
| The field has focus | `state_focused` | `state_focused` |

See [bg_pin.xml](sample-app/src/main/res/drawable/bg_pin.xml) for an example. To only show filled
and empty dots, make the text color transparent, as the sample app does.

## Good to know

- **Copy and paste.** Long press the field for the menu. Pasting a complete code replaces what is
  there. Fields for digits keep only the digits, others drop spaces and dashes; what is too long is
  cut off at the end. A masked PIN can not be copied. One that is shown is copied or cut as a whole.
- **Right to left.** In right to left layouts the first cell is on the right. Numbers are read from
  left to right in Arabic and Hebrew too, so you may prefer `android:layoutDirection="ltr"`, or
  `LocalLayoutDirection` in Compose.

## How it works

Changing the text size on every frame makes Android render, and cache, every character again at
every size. Instead, a character is rendered once to a bitmap, and for pop in to one at half size,
which are then moved or scaled. This is `animated-text-core`, from
[AnimatedEditText](https://github.com/alphamu/AnimatedEditText). Every cell uses it on its own, so
pasted characters each pop in at their place.

## Upgrading from 2.x

- The minimum is now API 23, it was 14.
- The class is now `com.alimuzaffar.lib.widgets.PinEntryEditText`. The old
  `com.alimuzaffar.lib.pin.PinEntryEditText` still works, but is deprecated.
- The protected fields and methods are gone. Implementations of `OnPinEnteredListener` in Kotlin get
  a `CharSequence`, not a `CharSequence?`.
- Pasting works, see above. It was disabled.
- All added characters animate, not only the last. Pop in takes 400 ms, it was 200 ms. The listener
  is called 400 ms after the last character with either animation, or right away without animations.
- The listener is called once for a PIN: not when the last character is deleted while it animates,
  and not again after a rotation, which also keeps the error state.
- Masked fields are passwords to Android, also if only `pinCharacterMask` is set: they can not be
  copied from and are not read out loud. `textVisiblePassword` no longer gets a mask.
- The error state colors the lines red if there are no `pinLineColors`. It used to be gray.
- `wrap_content` as width gives cells as wide as the line height. It used to be as wide as the text,
  so nothing when empty. As height it makes room for the whole `pinBackgroundDrawable`.
- `pinBackgroundIsSquare` takes padding and spacing into account and makes the cells truly square.
- `maxLength` can be a resource or come from a style, and `setMaxLength` works after the field has
  been laid out.
- Text color, text size and typeface can be changed at any time.
- The field is always a single line without a visible cursor.

## Building

`./gradlew :sample-app:installDebug` installs the demo app, which shows the Compose and the XML version.

The build uses the checkout of [AnimatedEditText](https://github.com/alphamu/AnimatedEditText) in
the folder next to this one, if there is one. Without it Gradle needs
`com.alimuzaffar.lib:animated-text-core:3.0.1` from Maven Central. It has not been published there
yet, and until it is, a build of only this repository fails. The one on GitHub gets the checkout
itself.

`./gradlew test` also saves the frames of each animation to `build/frames` in each module.
`./gradlew publishToMavenLocal` publishes to your machine, and
`./gradlew publishToMavenCentral` to Maven Central, which needs
[credentials and a signing key](https://vanniktech.github.io/gradle-maven-publish-plugin/central/).

## More widgets

These share a Maven group and can be used together in one app.

- [AnimatedEditText](https://github.com/alphamu/AnimatedEditText): text fields that animate the text as you type.
- [TickTock](https://github.com/alphamu/android-widget-ticktock): a ring that counts down or up.
- [FanMenu](https://github.com/alphamu/android-widget-fanmenu): a menu that opens like a fan.
- [ConnectPattern](https://github.com/alphamu/android-widget-connectpattern): dots to connect, like a lock screen pattern.

## License

By Ali Muzaffar. Licensed under the [Apache License, Version 2.0](LICENSE).
