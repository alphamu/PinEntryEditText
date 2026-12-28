pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PinEntryEditText"

include(":pinentryedittext", ":pinentryedittext-compose", ":sample-app")

// Uses the animation engine from a checkout next to this one instead of from Maven Central.
if (file("../AnimatedEditText/settings.gradle.kts").exists()) {
    includeBuild("../AnimatedEditText") {
        dependencySubstitution {
            substitute(module("com.alimuzaffar.lib:animated-text-core"))
                .using(project(":animated-text-core"))
        }
    }
}
