plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Push notifications (FCM) need app/google-services.json from your Firebase project. It is never
// committed (see docs/push-android.md at the repo root); without it the app builds and runs, but can't get a push token.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
} else {
    logger.warn("AGY: app/google-services.json not found, building without Firebase (no push notifications). See docs/push-android.md.")
}

/**
 * Release signing. Reads, in this order, a Gradle property (e.g. in ~/.gradle/gradle.properties,
 * never in this repo) or an environment variable of the same name:
 *   AGY_UPLOAD_STORE_FILE      absolute path of the upload keystore (.jks)
 *   AGY_UPLOAD_STORE_PASSWORD
 *   AGY_UPLOAD_KEY_ALIAS
 *   AGY_UPLOAD_KEY_PASSWORD
 * Fallback when they aren't set: the release build is signed with the debug key, which is fine for
 * local testing but is rejected by Play. See "Building from source" in the root README.
 */
fun signingValue(name: String): String? =
    (findProperty(name) as? String)?.takeIf { it.isNotBlank() } ?: System.getenv(name)?.takeIf { it.isNotBlank() }

// Optional artifact for signing on a separate machine with the original certificate.
val unsignedRelease = providers.gradleProperty("AGY_UNSIGNED_RELEASE").orNull.toBoolean()
val uploadStoreFile = signingValue("AGY_UPLOAD_STORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

// One source tree, separate packages for distribution. Watch uses the same protocol and signer.
val watch = providers.gradleProperty("AGY_WATCH").orNull.toBoolean()

android {
    namespace = "moe.n4tsu.agyremote"
    compileSdk = 37

    defaultConfig {
        applicationId = "moe.n4tsu.agyremote"
        minSdk = if (watch) 27 else 31
        targetSdk = 36
        versionCode = 15
        versionName = "1.4.0"
        if (watch) versionNameSuffix = "-watch"
        buildConfigField("boolean", "WATCH", watch.toString())
        // Only AArch64 runs the local PTY and PRoot bridge. P2P is built separately for both CPUs.
        if (watch) externalNativeBuild.cmake.abiFilters += "arm64-v8a"
        ndk {
            abiFilters += "arm64-v8a"
            if (watch) abiFilters += "armeabi-v7a"
        }
    }

    if (watch) {
        sourceSets.getByName("main").jniLibs.setSrcDirs(listOf("../watch/src/main/jniLibs"))
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    signingConfigs {
        if (uploadStoreFile != null) {
            create("upload") {
                storeFile = uploadStoreFile
                storePassword = signingValue("AGY_UPLOAD_STORE_PASSWORD")
                keyAlias = signingValue("AGY_UPLOAD_KEY_ALIAS")
                keyPassword = signingValue("AGY_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (unsignedRelease) null else signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug").also {
                logger.warn("AGY: no upload keystore configured, release is signed with the debug key (not for Play).")
            }
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    if (watch) {
        sourceSets.getByName("test").kotlin.srcDir("src/watchTest/java")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging {
        jniLibs {
            // Android 10+ requires extracted nativeLibraryDir execution for PRoot/glibc binaries.
            useLegacyPackaging = true
            // Prefer the project's 16 KiB rebuild over the same v0.118.0 library in the AAR.
            pickFirsts += "lib/arm64-v8a/libtermux.so"
            keepDebugSymbols += listOf(
                "**/libagy_engine.so",
                "**/libld_glibc.so",
                "**/libglibc_*.so",
                "**/libproot*.so"
            )
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    androidResources {
        // The 20 languages of the iOS string catalogs.
        localeFilters += listOf("en", "ar", "de", "es", "fr", "iw", "hi", "it", "ja", "kk", "ko", "ms",
            "nl", "pt-rBR", "ru", "th", "tr", "vi", "b+zh+Hans", "b+zh+Hant")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/** Builds the Rust JNI library into src/main/jniLibs (needs the NDK and the Rust Android targets). */
val buildRust by tasks.registering(Exec::class) {
    group = "native"
    workingDir = rootProject.projectDir
    if (watch) environment("AGY_WATCH", "true")
    commandLine("bash", "native/build-rust.sh")
}

configurations.configureEach {
    // Kotlin 1.8+ merged jdk7/jdk8 into kotlin-stdlib (2.4.21); avoid fetching legacy 1.8.22 stub POMs.
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.10.1")
    // Firebase pulls in an old Fragment; registerForActivityResult needs 1.3+.
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    // Liquid Glass (Kyant0/AndroidLiquidGlass, Apache-2.0)
    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("io.github.kyant0:shapes:1.2.1") // Capsule, used by the catalog components
    // QR scanner
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    // Offline QR decoding (Apache-2.0); no network or Play services.
    implementation("io.github.zxing-cpp:android:3.1.1")
    // Push notifications (data-only FCM; the app decrypts and shows them itself)
    implementation(platform("com.google.firebase:firebase-bom:34.5.0"))
    implementation("com.google.firebase:firebase-messaging")
    // Local Android WorkSpace runtime dependencies
    implementation("com.github.termux.termux-app:terminal-view:v0.118.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    // Override Glance 1.1.1's legacy transitive work-runtime:2.7.1 / room-runtime:2.2.5
    // for Android 13-16 compatibility and proper R8 Full Mode consumer keep rules.
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.json:json:20240303") // real org.json for JVM unit tests
}
