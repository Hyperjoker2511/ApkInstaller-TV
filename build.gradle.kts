// Top-level build file for the APK Installer (Android TV).
// Toolchain matches Zeph Player so the same CI image builds it:
// AGP 9.5.2, Kotlin 2.4.21, Gradle 9.6.0, compileSdk 37.
plugins {
    id("com.android.application") version "9.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
