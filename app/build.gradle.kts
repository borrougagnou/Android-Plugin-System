import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.example.pluginhost"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.example.pluginhost"
        minSdk = 26
        targetSdk = 34 // Deliberately exercises Android 14 dynamic-code-loading rules.
        versionCode = 1
        versionName = "1.0"
    }

    // CI can build ABI-specific APKs as well as a universal APK. DEX-only apps do not need separate binaries per ABI.
    splits {
        abi {
            isEnable = project.findProperty("buildAbiSplits") == "true"
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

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
    implementation(project(":plugin-api"))
    implementation("androidx.activity:activity-ktx:1.9.3")
}
