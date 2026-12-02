plugins {
    id("com.android.application")
}

// Set these with -PreleaseVersion=1.2.3 and -PreleaseVersionCode=1002003.
// Local debug builds keep the defaults.
val releaseVersion = providers.gradleProperty("releaseVersion").orNull
val releaseVersionCode = providers.gradleProperty("releaseVersionCode").orNull?.toInt()

// Release signing is enabled only when the keystore is explicitly provided.
// Never store a keystore or its passwords in this repository.
val releaseKeystorePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull

android {
    namespace = "dev.example.pluginhost"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.example.pluginhost"
        minSdk = 26
        targetSdk = 37
        versionCode = releaseVersionCode ?: 1
        versionName = releaseVersion ?: "1.0"
    }

    signingConfigs {
        if (!releaseKeystorePath.isNullOrBlank()) {
            create("ciRelease") {
                storeFile = file(releaseKeystorePath)
                storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (!releaseKeystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("ciRelease")
            }
        }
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

dependencies {
    implementation(project(":plugin-api"))
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.core:core-ktx:1.18.0")
}
