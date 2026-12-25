plugins { alias(libs.plugins.android.library) }

val from = rootProject.file("smarttube/MediaServiceCore/youtubeapi/src/main")

android {
    namespace = "com.liskovsoft.youtubeapi"
    compileSdk = 37
    defaultConfig { minSdk = 31 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
    lint { checkReleaseBuilds = false }
    sourceSets["main"].apply {
        java.directories.add("$from/java")
        kotlin.directories.add("$from/java")
        res.directories.add("$from/res")
        assets.directories.add("$from/assets")
        resources.directories.add("$from/resources")
        jniLibs.directories.add("$from/jniLibs")
    }
}

dependencies {
    api(project(":smarttube:interfaces"))
    api(project(":smarttube:j2v8"))
    api("com.squareup.retrofit2:retrofit:2.5.0")
    api("com.squareup.retrofit2:converter-gson:2.5.0")
    api("com.jayway.jsonpath:json-path:2.4.0")
    api("com.google.net.cronet:cronet-okhttp:0.1.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    api("com.github.florianingerl.util:regex:1.1.11")
    api("androidx.webkit:webkit:1.11.0")
    api("com.grack:nanojson:1.7")
}
