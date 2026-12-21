plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "labs.satoru.tvagent"
    compileSdk = 36

    defaultConfig {
        applicationId = "labs.satoru.tvagent"
        minSdk = 31
        targetSdk = 36
        versionCode = 28
        versionName = "0.9.6-beta.4"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        testInstrumentationRunner = "labs.satoru.tvagent.VoiceSmoke"
    }
    androidResources { noCompress += "onnx" }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/asr"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/notices"))
    sourceSets["androidTest"].assets.srcDir(rootProject.file(".local/test-audio"))
    packaging.jniLibs.excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
    buildTypes {
        getByName("debug") {
            // Run device instrumentation without replacing or stopping the user's installed app.
            if (providers.gradleProperty("isolatedAsrTest").orNull == "true") {
                applicationIdSuffix = ".asrtest"
            }
        }
        create("lab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Resolve the selected model at build time, including builds from Android Studio.
val speechLibrary = rootProject.file(rootProject.file("gradle/speech.sha256").readText().trim().substringAfter("  "))
val verifySpeech by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("python3", "-B", "scripts/speech.py")
    if (gradle.startParameter.isOffline) args("--offline")
}

val prepareNotices by tasks.registering(Sync::class) {
    from(rootDir) { include("LICENSE", "THIRD_PARTY_NOTICES.md", "licenses/*.txt") }
    into(layout.buildDirectory.dir("generated/notices/legal"))
}

tasks.named("preBuild") {
    dependsOn(verifySpeech, prepareNotices)
}

dependencies {
    implementation("com.google.zxing:core:3.6.0")
    implementation(files(speechLibrary).builtBy(verifySpeech))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}
