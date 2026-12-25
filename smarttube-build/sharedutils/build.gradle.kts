plugins { alias(libs.plugins.android.library) }

val from = rootProject.file("smarttube/SharedModules/sharedutils/src/main")

android {
    namespace = "com.liskovsoft.sharedutils"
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
    api(project(":smarttube:commonsio"))
    api("androidx.appcompat:appcompat:1.2.0")
    api("androidx.preference:preference:1.1.0")
    api("com.squareup.okhttp3:okhttp:3.12.13")
    api("com.squareup.okhttp3:okhttp-dnsoverhttps:3.12.13")
    api("com.squareup.okhttp3:logging-interceptor:3.12.13")
    api("com.squareup.okhttp3:okhttp-brotli:4.1.0")
    api("com.localebro:okhttpprofiler:1.0.8")
    api("org.chromium.net:cronet-api:105.5195.68")
    // Only named by a class that nothing uses, so its large library stays out of the core.
    compileOnly("org.chromium.net:cronet-embedded:105.5195.68")
    api("com.google.code.gson:gson:2.8.2")
    api("io.reactivex.rxjava2:rxandroid:2.1.1")
    api("io.reactivex.rxjava2:rxjava:2.2.21")
    api("com.jakewharton:disklrucache:2.0.2")
    api("info.guardianproject.netcipher:netcipher:2.1.0")
    api("androidx.core:core-ktx:1.12.0")
    api("dnsjava:dnsjava:2.1.9")
}
