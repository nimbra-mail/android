import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Local settings, never committed (local.properties is gitignored):
//   nimbra.core=local                  the engine from ../core (scripts/local-core.sh on)
//   nimbra.googleClientId=…            Google sign-in (docs/development.md)
//   nimbra.microsoftClientId=…         Microsoft sign-in
//   nimbra.gmailTopic=projects/<id>/topics/gmail-push   Gmail's push topic (not a secret)
//   nimbra.firebase.projectId=… .appId=… .apiKey=… .senderId=…   push through FCM
//   (or app/google-services.json, gitignored too; without either, push is off)
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}

/** A client id from local.properties, or empty: then that sign-in says it isn't set up. */
fun clientId(key: String): String =
    local.getProperty(key)?.trim()?.takeIf { Regex("^[A-Za-z0-9._-]+$").matches(it) } ?: ""

/**
 * The anonymous usage counts' PostHog key (write-only), for release builds only, as the iOS
 * and Mac releases get it: NIMBRA_POSTHOG_KEY from the environment or a Gradle property, else
 * ~/.config/nimbra/build.env. Empty, nothing is counted (any build you make yourself).
 */
fun posthogKey(): String {
    val given = providers.environmentVariable("NIMBRA_POSTHOG_KEY").orNull
        ?: providers.gradleProperty("NIMBRA_POSTHOG_KEY").orNull
        ?: File(System.getProperty("user.home"), ".config/nimbra/build.env").takeIf { it.isFile }
            ?.readLines()?.lastOrNull { it.startsWith("NIMBRA_POSTHOG_KEY=") }
            ?.substringAfter('=')
    return given?.trim()?.trim('"', '\'')?.takeIf { Regex("^phc_[A-Za-z0-9]+$").matches(it) } ?: ""
}

/**
 * The Firebase app push (FCM) runs on: from local.properties' nimbra.firebase.*, else the
 * gitignored app/google-services.json (its first client for com.riangle.nimbra). Not secrets
 * (they ship in the app), but kept out of the repo with the rest of a build's own setup. All
 * four of the right shape, or none: then the build has no push and the app checks in the
 * background, as for IMAP. No Google Services plugin: the app sets Firebase up itself.
 */
data class FirebaseSetup(val projectId: String, val appId: String, val apiKey: String, val senderId: String)

fun firebaseSetup(): FirebaseSetup? {
    fun prop(key: String) = local.getProperty("nimbra.firebase.$key")?.trim().orEmpty()
    var setup = FirebaseSetup(prop("projectId"), prop("appId"), prop("apiKey"), prop("senderId"))
    val json = file("google-services.json")
    if (setup.projectId.isEmpty() && json.isFile) {
        @Suppress("UNCHECKED_CAST")
        val root = groovy.json.JsonSlurper().parse(json) as Map<String, Any?>
        val info = root["project_info"] as? Map<String, Any?> ?: emptyMap()
        val client = (root["client"] as? List<Map<String, Any?>>).orEmpty().firstOrNull { client ->
            ((client["client_info"] as? Map<*, *>)?.get("android_client_info") as? Map<*, *>)?.get("package_name") == "com.riangle.nimbra"
        }
        setup = FirebaseSetup(
            projectId = info["project_id"]?.toString().orEmpty(),
            appId = (client?.get("client_info") as? Map<*, *>)?.get("mobilesdk_app_id")?.toString().orEmpty(),
            apiKey = ((client?.get("api_key") as? List<*>)?.firstOrNull() as? Map<*, *>)?.get("current_key")?.toString().orEmpty(),
            senderId = info["project_number"]?.toString().orEmpty(),
        )
    }
    val valid = Regex("^[a-z][a-z0-9-]{4,29}$").matches(setup.projectId) &&
        Regex("^1:[0-9]+:android:[0-9a-f]+$").matches(setup.appId) &&
        Regex("^[A-Za-z0-9_-]{30,64}$").matches(setup.apiKey) &&
        Regex("^[0-9]{6,20}$").matches(setup.senderId)
    return setup.takeIf { valid }
}

val firebase = firebaseSetup()
// Gmail's Pub/Sub topic (the relay's README): without it Gmail accounts stay on the background check.
val gmailTopic = local.getProperty("nimbra.gmailTopic")?.trim()
    ?.takeIf { Regex("^projects/[a-z][a-z0-9-]{4,29}/topics/gmail-push$").matches(it) } ?: ""

val googleClientId = clientId("nimbra.googleClientId")
val microsoftClientId = clientId("nimbra.microsoftClientId")
// Google sends the sign-in back to the client id reversed (com.googleusercontent.apps.…).
val googleRedirectScheme = googleClientId
    .removeSuffix(".apps.googleusercontent.com")
    .takeIf { it.isNotEmpty() }
    ?.let { "com.googleusercontent.apps.$it" }
    ?: "com.riangle.nimbra.google"

android {
    namespace = "com.riangle.nimbra"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.riangle.nimbra"
        // Android 10: android.net.DnsResolver, which discovery's MX lookups go through.
        minSdk = 29
        // From 37 on, Android closes the local network to the app until the person allows it
        // (ACCESS_LOCAL_NETWORK, declared and asked for), which Set up from my computer needs. Up to
        // 36 it comes with INTERNET and must not be asked for.
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The engine is built for phones and for the emulator on Intel and CI.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }

        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"$googleClientId\"")
        buildConfigField("String", "GOOGLE_REDIRECT_SCHEME", "\"$googleRedirectScheme\"")
        buildConfigField("String", "MICROSOFT_CLIENT_ID", "\"$microsoftClientId\"")
        manifestPlaceholders["googleRedirectScheme"] = googleRedirectScheme
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${firebase?.projectId.orEmpty()}\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"${firebase?.appId.orEmpty()}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${firebase?.apiKey.orEmpty()}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${firebase?.senderId.orEmpty()}\"")
        buildConfigField("String", "GMAIL_TOPIC", "\"$gmailTopic\"")
        // The push service exists only in a build with Firebase set up.
        manifestPlaceholders["pushEnabled"] = (firebase != null).toString()
    }

    buildTypes {
        debug {
            // Debug builds never count opens.
            buildConfigField("String", "POSTHOG_KEY", "\"\"")
        }
        release {
            buildConfigField("String", "POSTHOG_KEY", "\"${posthogKey()}\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

/**
 * The mail engine for this build: the shared libraries (jniLibs/<abi>/libnimbra_ffi.so) and
 * the Kotlin API UniFFI generates over them (com.riangle.nimbra.core), as nimbra-core's
 * scripts/build-android-core.sh lays them out. From the pinned GitHub release, checked
 * against its SHA-256, or from a local checkout's build (`nimbra.core=local`).
 */
abstract class NimbraCoreTask : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:Input abstract val useLocal: Property<Boolean>
    @get:Optional @get:InputDirectory abstract val localBuild: DirectoryProperty
    @get:OutputDirectory abstract val download: DirectoryProperty
    @get:OutputDirectory abstract val jniLibs: DirectoryProperty
    @get:OutputDirectory abstract val kotlin: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations
    @get:Inject abstract val archives: ArchiveOperations

    @TaskAction
    fun prepare() {
        val source: Any = if (useLocal.get()) {
            val dir = localBuild.orNull?.asFile
            if (dir == null || !dir.resolve("jniLibs").isDirectory) {
                throw GradleException(
                    "No local engine in ../core/android: run ../core/scripts/build-android-core.sh, " +
                        "or scripts/local-core.sh off to use the release.",
                )
            }
            dir
        } else {
            archives.zipTree(fetch())
        }
        files.sync {
            from(source) { include("jniLibs/**") ; eachFile { path = path.removePrefix("jniLibs/") } }
            into(jniLibs)
            includeEmptyDirs = false
        }
        files.sync {
            from(source) { include("kotlin/**") ; eachFile { path = path.removePrefix("kotlin/") } }
            into(kotlin)
            includeEmptyDirs = false
        }
    }

    private fun fetch(): File {
        val version = version.get()
        val expected = sha256.get().trim().lowercase()
        if (!Regex("^[0-9a-f]{64}$").matches(expected)) {
            throw GradleException(
                "nimbra.core.sha256 in gradle.properties is not set for nimbra-core $version. " +
                    "Set it to the release's NimbraCoreAndroid.zip checksum, or build against a " +
                    "local engine: scripts/local-core.sh on (docs/development.md).",
            )
        }
        val zip = download.get().asFile.resolve("NimbraCoreAndroid-$version.zip")
        if (!zip.isFile || digest(zip) != expected) {
            val url = "https://github.com/nimbra-mail/core/releases/download/v$version/NimbraCoreAndroid.zip"
            logger.lifecycle("Downloading the mail engine: $url")
            val part = zip.resolveSibling(zip.name + ".part")
            URI(url).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            val actual = digest(part)
            if (actual != expected) {
                part.delete()
                throw GradleException("NimbraCoreAndroid.zip for $version is $actual, not $expected: refusing it.")
            }
            part.renameTo(zip)
        }
        return zip
    }

    private fun digest(file: File): String {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                sha.update(buffer, 0, read)
            }
        }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }
}

val nimbraCore = tasks.register<NimbraCoreTask>("nimbraCore") {
    version = providers.gradleProperty("nimbra.core.version")
    sha256 = providers.gradleProperty("nimbra.core.sha256")
    val isLocal = local.getProperty("nimbra.core")?.trim() == "local"
    useLocal = isLocal
    if (isLocal) localBuild = rootProject.layout.projectDirectory.dir("../core/android")
    download = layout.buildDirectory.dir("nimbra-core/download")
    jniLibs = layout.buildDirectory.dir("nimbra-core/jniLibs")
    kotlin = layout.buildDirectory.dir("nimbra-core/kotlin")
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(nimbraCore, NimbraCoreTask::jniLibs)
        variant.sources.kotlin?.addGeneratedSourceDirectory(nimbraCore, NimbraCoreTask::kotlin)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // Coming to the front counts as an open (usage counts).
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    // Google and Microsoft sign-in pages open in a Custom Tab.
    implementation(libs.androidx.browser)
    // HTML mail's dark page (algorithmic darkening) on every WebView, not only API 33's.
    implementation(libs.androidx.webkit)
    // The background refresh: new mail notifies, snoozes come back, send later goes.
    implementation(libs.androidx.work.runtime)
    // Push: FCM's data messages wake the app to check (no analytics, auto-init off).
    implementation(libs.firebase.messaging)
    // A foldable's hinge (book and tabletop postures) for the two-column layout.
    implementation(libs.androidx.window)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // The engine's bindings: the AAR carries JNA's own native library for each ABI.
    implementation("${libs.jna.get()}@aar")
    // Set up from my computer: decodes the QR code in the camera's frames (the camera itself is Android's camera2).
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // JNA for the JVM, so the bindings' types load in unit tests (no engine is called).
    testImplementation(libs.jna)
    // On a device or emulator: what needs Android itself (the Keystore).
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
