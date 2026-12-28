plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.maven.publish)
}

description = "An EditText for entering a PIN or one-time code, with animated characters."

android {
    namespace = "com.alimuzaffar.lib.widgets.pinentry"
}

dependencies {
    // api: PinEntryEditText extends AppCompatEditText, so apps need it on their classpath.
    api(libs.androidx.appcompat)
    implementation(libs.animated.text.core)
}
