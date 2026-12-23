plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false      // its version is Kotlin's own (AGP 9 has Kotlin built in and follows it)
}
