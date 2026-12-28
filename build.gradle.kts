import com.android.build.api.dsl.LibraryExtension
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

buildscript {
    dependencies {
        // AGP has Kotlin support built in; this pins which Kotlin version it uses.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.maven.publish) apply false
}

// Configuration shared by the two published libraries.
subprojects {
    group = property("GROUP").toString()
    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk = property("compileSdk").toString().toInt()
            defaultConfig.minSdk = property("minSdk").toString().toInt()
            // Otherwise this is compileSdk, and apps that use an older one could not add the library.
            defaultConfig.aarMetadata.minCompileSdk = property("minSdk").toString().toInt()
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_11
                targetCompatibility = JavaVersion.VERSION_11
            }
            testOptions.unitTests.isIncludeAndroidResources = true
            if (gradle.includedBuilds.isNotEmpty()) {
                // Lint takes the group from Gradle, where that of the checkout of AnimatedEditText is
                // not its Maven group. With the published library this check passes.
                lint.disable += "RestrictedApi"
            }
        }
        extensions.configure<KotlinAndroidProjectExtension> {
            explicitApi()
            // Keeps the libraries usable from apps on older Kotlin versions.
            coreLibrariesVersion = rootProject.libs.versions.kotlinStdlib.get()
            compilerOptions {
                languageVersion.set(KotlinVersion.KOTLIN_2_1)
                apiVersion.set(KotlinVersion.KOTLIN_2_1)
            }
        }
        dependencies {
            add("testImplementation", rootProject.libs.junit)
            add("testImplementation", rootProject.libs.robolectric)
        }
    }

    plugins.withId("com.vanniktech.maven.publish") {
        extensions.configure<MavenPublishBaseExtension> {
            publishToMavenCentral()
            // Maven Central needs signatures, local publishing does not.
            if (providers.gradleProperty("signingInMemoryKey").isPresent ||
                providers.gradleProperty("signing.keyId").isPresent
            ) {
                signAllPublications()
            }
            pom {
                name.set(project.name)
                description.set(provider { project.description })
                url.set("https://github.com/alphamu/PinEntryEditText")
                licenses {
                    license {
                        name.set("The Apache Software License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        id.set("alphamu")
                        name.set("Ali Muzaffar")
                        email.set("ali@muzaffar.me")
                    }
                }
                scm {
                    url.set("https://github.com/alphamu/PinEntryEditText")
                    connection.set("scm:git:https://github.com/alphamu/PinEntryEditText.git")
                }
            }
        }
    }
}
