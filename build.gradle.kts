plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false // only sets the Kotlin version of the Android plugin
    alias(libs.plugins.kotlin.compose) apply false
}
