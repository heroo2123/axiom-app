plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The number of this build: 1, 2, 3 … (the workflow gives it). Higher = newer; Android refuses to go back.
val code = (findProperty("axCode") as String?)?.toInt() ?: 1

android {
    namespace = "axiom.lite.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }      // the libraries ask for 37.1 or newer
    }
    defaultConfig {
        applicationId = "axiom.lite.app"      // for everybody the same; it names the program, no person. It can never change: Android knows the app by it
        minSdk = 28                            // Android 9: the first with Android's own fingerprint dialog. Lower would need another library and a second way to unlock
        targetSdk = 37                         // Android 17. An app may update itself without a question only if its target is recent, and the bar rises with every Android: the highest target lasts longest
        versionCode = code
        versionName = "0.$code"
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // no signingConfig on purpose: GitHub never sees a key, the file is signed on the publisher's own server
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/LICENSE*", "META-INF/AL2.0", "META-INF/LGPL2.1", "DebugProbesKt.bin", "kotlin/**")
    }
    dependenciesInfo {
        includeInApk = false                   // (an encrypted block only Google Play could read)
        includeInBundle = false
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.unifiedpush.connector)
    implementation(libs.unifiedpush.fcm)
}
