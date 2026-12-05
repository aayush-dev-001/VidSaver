import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: keystore path + passwords come from ~/.gradle/gradle.properties or env (CI secrets); never from the repo.
fun secret(name: String): String? = (project.findProperty(name) as String?) ?: System.getenv(name)

android {
    namespace = "app.vidsaver"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.vidsaver.android"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            val path = secret("VIDSAVER_KEYSTORE")
            if (path != null && file(path).exists()) {
                storeFile = file(path)
                storePassword = secret("VIDSAVER_KEYSTORE_PASSWORD")
                keyAlias = secret("VIDSAVER_KEY_ALIAS") ?: "vidsaver"
                keyPassword = secret("VIDSAVER_KEY_PASSWORD") ?: secret("VIDSAVER_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false          // youtubedl-android uses Jackson reflection; keep it simple and safe
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }

    // one APK per CPU type keeps each download ~3x smaller (python + ffmpeg are native)
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true                       // libpython.zip.so etc. must be extracted on install
            keepDebugSymbols += listOf("**/libpython.zip.so", "**/libffmpeg.zip.so")  // zip archives, not ELF: nothing to strip
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// GPL-3.0 (youtubedl-android) means the APK must carry its licenses: copy the repo's notices + license texts
// into assets/licenses so Settings → Open-source licenses works offline.
val licenseAssets = layout.buildDirectory.dir("generated/licenseAssets")
val copyLicenses by tasks.registering(Copy::class) {
    val repo = rootProject.projectDir.parentFile
    from(repo) { include("LICENSE", "THIRD_PARTY_NOTICES.md") }
    from(File(repo, "licenses")) { include("GPL-3.0.txt", "OFL-*.txt") }
    into(licenseAssets.map { it.dir("licenses") })
}
android.sourceSets.getByName("main").assets.srcDir(licenseAssets)
tasks.named("preBuild") { dependsOn(copyLicenses) }

dependencies {
    val ytdl = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdl")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdl")

    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
}
