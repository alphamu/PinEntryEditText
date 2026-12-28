plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.maven.publish)
}

description = "A Compose text field for entering a PIN or one-time code, with animated characters."

android {
    namespace = "com.alimuzaffar.lib.widgets.pinentry.compose"
}

dependencies {
    // api: both show up in the signature of PinEntryTextField.
    api(libs.compose.foundation)
    api(libs.animated.text.core)

    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
