import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase configuration is optional during development; add google-services.json to enable it.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val avaApiBaseUrl = providers.gradleProperty("AVA_API_BASE_URL")
    .orElse("http://10.0.2.2:8000/").get()

val avaKeystorePath = System.getenv("AVA_KEYSTORE_PATH")
val avaKeystorePassword = System.getenv("AVA_KEYSTORE_PASSWORD")
val avaKeyAlias = System.getenv("AVA_KEY_ALIAS")
val avaKeyPassword = System.getenv("AVA_KEY_PASSWORD")
val hasAvaSigning = listOf(avaKeystorePath, avaKeystorePassword, avaKeyAlias, avaKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "ai.ava.assistant"
    signingConfigs {
        if (hasAvaSigning) {
            create("avaUpload") {
                storeFile = file(avaKeystorePath!!)
                storePassword = avaKeystorePassword
                keyAlias = avaKeyAlias
                keyPassword = avaKeyPassword
            }
        }
    }
    compileSdk = 35
    defaultConfig {
        applicationId = "ai.ava.assistant"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.2"
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "AVA_API_BASE_URL", "\"$avaApiBaseUrl\"")
    }
    buildTypes {
        getByName("debug") {
            if (hasAvaSigning) signingConfig = signingConfigs.getByName("avaUpload")
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    ndkVersion = "27.2.12479018"
    // sherpa-onnx v2.0.4 bundles ONNX Runtime 1.17.1.
    // Keep the Java API bridge on the exact same version to avoid JNI symbol mismatches.
    packaging {
        jniLibs {
            pickFirsts += "**/libonnxruntime.so"
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.1")
    // Keep ONNX Runtime's Android AAR first: sherpa-onnx also packages
    // libonnxruntime.so, and pickFirst must select the full matching runtime
    // required by onnxruntime4j_jni (OrtGetApiBase).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.17.1")
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v2.0.4")
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
