plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.alimuzaffar.sample.pinentry"
    compileSdk = property("compileSdk").toString().toInt()

    defaultConfig {
        applicationId = "com.alimuzaffar.sample.pinentry"
        minSdk = property("minSdk").toString().toInt()
        targetSdk = 36
        versionCode = 3
        versionName = property("VERSION_NAME").toString()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":pinentryedittext"))
    implementation(project(":pinentryedittext-compose"))
    implementation(libs.androidx.activity.compose)
}
