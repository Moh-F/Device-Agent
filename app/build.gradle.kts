import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun prop(name: String): String = providers.gradleProperty(name).get()

// Signing: from key.properties (local) or env vars (CI). Never commit the keystore.
val keyProps = Properties().apply {
    val f = rootProject.file("key.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signValue(name: String, env: String): String? = System.getenv(env) ?: keyProps.getProperty(name)

android {
    namespace = "com.mohdev.deviceagent"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mohdev.deviceagent"
        minSdk = 24          // Fire OS 6 (Android 7.1) and up
        targetSdk = 35
        versionCode = (providers.gradleProperty("versionCode").orNull ?: prop("VERSION_CODE")).toInt()
        versionName = prop("VERSION_NAME")
        buildConfigField("String", "GITHUB_OWNER", "\"${prop("GITHUB_OWNER")}\"")
        buildConfigField("String", "GITHUB_REPO", "\"${prop("GITHUB_REPO")}\"")
        // shared dashboard of all apps (statistics, error reports, remote control); empty DASH_URL = off
        buildConfigField("String", "DASH_URL", "\"${providers.gradleProperty("DASH_URL").orNull ?: ""}\"")
        buildConfigField("String", "DASH_APP", "\"${prop("GITHUB_REPO").lowercase()}\"")
        // Ed25519 public key of the licence server (raw, base64; core/License.kt). Empty = licences are not checked.
        buildConfigField("String", "LIC_PUB", "\"${providers.gradleProperty("LIC_PUB").orNull ?: ""}\"")
    }

    val storePath = signValue("storeFile", "KEYSTORE_PATH")
    if (storePath != null) {
        signingConfigs {
            create("release") {
                storeFile = file(storePath)
                storeType = "pkcs12"
                storePassword = signValue("storePassword", "KEYSTORE_PASSWORD")
                keyAlias = signValue("keyAlias", "KEY_ALIAS")
                keyPassword = signValue("keyPassword", "KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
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
    lint {
        abortOnError = false
        warningsAsErrors = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.biometric:biometric:1.1.0")   // fingerprint / face unlock of the app on phones
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.google.zxing:core:3.5.3")   // QR code of the control link
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")   // Ed25519 licence check (lightweight API, no JCA provider)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
