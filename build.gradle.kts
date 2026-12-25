plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// SmartTube's code is written for OkHttp 3, and some of its libraries would bring a newer one.
subprojects {
    if (path.startsWith(":smarttube") || path == ":core") configurations.configureEach {
        resolutionStrategy.force("com.squareup.okhttp3:okhttp:3.12.13", "com.squareup.okio:okio:2.10.0")
    }
}
