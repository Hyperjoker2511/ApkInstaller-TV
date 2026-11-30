// Top-level build file for the APK Installer (Android TV).
// Toolchain matches Zeph Player so the same CI image builds it:
// AGP 9.5.2, Kotlin 2.4.21 (via the Compose compiler plugin), Gradle 9.6.0,
// compileSdk 37.
// AGP 9 has built-in Kotlin support, so the org.jetbrains.kotlin.android
// plugin is NOT applied — applying it is a build error on AGP 9 (see the
// Zeph top-level build.gradle.kts comment). The Compose compiler plugin
// version IS the Kotlin version.
plugins {
    id("com.android.application") version "9.5.2" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
