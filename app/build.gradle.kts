import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing: CI passes these as environment variables (see RELEASING.md);
// locally they can live in keystore.properties, which is gitignored.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String): String? =
    System.getenv(key)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(key)

// Version: version.txt at the repo root (bumping it on main publishes a release, see RELEASING.md).
// CI can override it with MB_VERSION_NAME (tag pushes and manual runs).
val versionNameValue = System.getenv("MB_VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: rootProject.file("version.txt").readText().trim()
val versionCodeValue = versionNameValue.split(".", "-").take(3)
    .map { it.toIntOrNull() ?: 0 }
    .let { (it + listOf(0, 0, 0)).take(3) }
    .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

android {
    namespace = "app.materialbox.tube"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "app.materialbox.tube"
        // Android 12+: dynamic color.
        minSdk = 31
        targetSdk = 36
        versionCode = versionCodeValue
        versionName = versionNameValue
        // The JavaScript engine for the core: arm64 for phones, armeabi-v7a for TV boxes such as the onn 4K (a 32-bit
        // system on a 64-bit chip), x86_64 for the emulator that tests it. Android only unpacks the one it needs.
        ndk { abiFilters += if (project.hasProperty("emulator")) listOf("x86_64") else listOf("arm64-v8a", "armeabi-v7a") }
        buildConfigField("String", "REPO", "\"xrsn8r/MB-Tube\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val storePath = signingValue("MB_KEYSTORE_PATH")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = signingValue("MB_KEYSTORE_PASSWORD")
                keyAlias = signingValue("MB_KEY_ALIAS")
                keyPassword = signingValue("MB_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val release = signingConfigs.getByName("release")
            signingConfig = if (release.storeFile != null) release else signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Code all three of my apps use, from MaterialBox's repository (materialbox/common/README.md).
    for (part in listOf("core", "sync", "updates", "ui", "glass", "android", "pages", "player")) sourceSets["main"].kotlin.directories.add("../materialbox/common/$part")
    sourceSets["main"].jniLibs.directories.add("../smarttube/SharedModules/j2v8/src/main/jniLibs")
    // The stand-in for YouTube's streaming, for the tests here and on a phone.
    for (tests in listOf("test", "androidTest")) sourceSets[tests].run { kotlin.directories.add("src/sharedTest/java"); resources.directories.add("src/sharedTest/resources") }
    testOptions { unitTests.isIncludeAndroidResources = true; unitTests.all { it.maxParallelForks = 2 } }

    packaging {
        // Unpacked when installed: cores load the engine from a folder.
        jniLibs { useLegacyPackaging = true }
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

/** The core that comes with the app, for the first start and for when a downloaded one doesn't work. */
val pack = configurations.dependencyScope("pack")
val packFile = configurations.resolvable("packFile") { extendsFrom(pack.get()) }
abstract class BuiltInCore : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val from: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun copy() {
        val apk = from.files.flatMap { if (it.isDirectory) it.listFiles().orEmpty().toList() else listOf(it) }.single { it.extension == "apk" }
        apk.copyTo(out.get().asFile.apply { mkdirs() }.resolve("core.apk"), overwrite = true)
    }
}
val builtInCore = tasks.register<BuiltInCore>("builtInCore") { from.from(packFile) }
androidComponents { onVariants { it.sources.assets?.addGeneratedSourceDirectory(builtInCore) { t -> t.out } } }

dependencies {
    pack(project(":core", configuration = "pack"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.haze.blur.materials)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.material.color.utilities)
    // Checks a downloaded core's signature, the same way Android checks an app's.
    implementation(libs.apksig)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.junit)
}

// Material 3 Expressive is still marked as experimental.
kotlin { compilerOptions { optIn.addAll("androidx.compose.material3.ExperimentalMaterial3Api", "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi") } }
