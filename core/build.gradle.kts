import com.android.build.api.artifact.SingleArtifact
import java.security.MessageDigest
import java.util.Properties

plugins { alias(libs.plugins.android.application) }

// Signed with the same key as the app: the app refuses cores that aren't.
val keystoreProps = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun signingValue(key: String): String? = System.getenv(key)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(key)

fun git(dir: String, vararg args: String) = providers.exec { workingDir = rootProject.file(dir); commandLine("git", *args) }.standardOutput.asText.map { it.trim() }

// Newer cores have higher numbers: the UTC hour they were built in, as yyMMddHH.
val coreNumber = (System.getenv("MB_CORE_VERSION")?.takeIf { it.isNotBlank() } ?: rootProject.file("core/bundled-version.txt").readText().trim()).toInt()
val smartTubeCommit = git("smarttube/MediaServiceCore", "rev-parse", "--short=10", "HEAD")
val smartTubeDate = git("smarttube/MediaServiceCore", "log", "-1", "--format=%cs")

android {
    namespace = "app.materialbox.tube.core"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.materialbox.tube.core"
        minSdk = 31
        targetSdk = 36
        versionCode = coreNumber
        versionName = smartTubeCommit.get()
    }
    signingConfigs {
        create("release") {
            signingValue("MB_KEYSTORE_PATH")?.let {
                storeFile = file(it)
                storePassword = signingValue("MB_KEYSTORE_PASSWORD")
                keyAlias = signingValue("MB_KEY_ALIAS")
                keyPassword = signingValue("MB_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // Names matter to the core (reflection, JSON), and it's small enough as it is.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null } ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The JavaScript engine hardly ever changes and is most of the size, so it's part of the app instead.
    packaging {
        jniLibs { excludes += "**/*.so" }
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1,*.kotlin_module}" }
    }
    lint { checkReleaseBuilds = false }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation(project(":smarttube:youtubeapi"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

/** core.json in the pack: what it is and what it needs from the app. */
abstract class CoreInfoTask : DefaultTask() {
    @get:Input abstract val number: Property<Int>
    @get:Input abstract val contract: Property<Int>
    @get:Input abstract val smartTube: Property<String>
    @get:Input abstract val date: Property<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val engine: RegularFileProperty
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun write() {
        val sha = MessageDigest.getInstance("SHA-256").digest(engine.get().asFile.readBytes()).joinToString("") { "%02x".format(it) }
        out.get().asFile.apply { mkdirs() }.resolve("core.json").writeText("""{"number":${number.get()},"contract":${contract.get()},"smartTube":"${smartTube.get()}","date":"${date.get()}","engine":"${sha.take(16)}"}""")
    }
}
val coreInfo = tasks.register<CoreInfoTask>("coreInfo") {
    number.set(coreNumber)
    contract.set(rootProject.file("core/contract.txt").readText().trim().toInt())
    smartTube.set(smartTubeCommit)
    date.set(smartTubeDate)
    engine.set(rootProject.file("smarttube/SharedModules/j2v8/src/main/jniLibs/arm64-v8a/libj2v8.so"))
}

androidComponents {
    onVariants { v ->
        v.sources.assets?.addGeneratedSourceDirectory(coreInfo) { it.out }
        // The app takes its built-in core from here.
        if (v.buildType == "release") configurations.consumable("pack") { outgoing.artifact(v.artifacts.get(SingleArtifact.APK)) }
    }
}
