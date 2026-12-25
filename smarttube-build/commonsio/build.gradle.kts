plugins { alias(libs.plugins.android.library) }

val from = rootProject.file("smarttube/SharedModules/commons-io-2.8.0/src/main")

android {
    namespace = "org.apache.commons.commonsio"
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
}
