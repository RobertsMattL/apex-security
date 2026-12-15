plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.apexsecurity.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.apexsecurity.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        // Pre-filled on the sign-in screen (blank by default). Set with -PapexServerUrl=http://host:8780
        val serverUrl = (project.findProperty("apexServerUrl") as String?) ?: ""
        buildConfigField("String", "DEFAULT_SERVER_URL", "\"$serverUrl\"")
    }

    // Release signing: pass -PapexKeystore=/path/release.jks -PapexKeystorePassword=... (see
    // scripts/release-android.sh). Without them the release APK is left unsigned.
    val keystore = (project.findProperty("apexKeystore") as String?)?.let { file(it) }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = keystore
            storePassword = project.findProperty("apexKeystorePassword") as String
            keyAlias = (project.findProperty("apexKeyAlias") as String?) ?: "apex"
            keyPassword = (project.findProperty("apexKeyPassword") as String?) ?: storePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.rtsp)
    implementation(libs.media3.ui)
    debugImplementation(libs.androidx.ui.tooling)
}
