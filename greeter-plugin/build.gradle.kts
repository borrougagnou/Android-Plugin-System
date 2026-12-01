import org.gradle.api.tasks.bundling.Zip
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.example.greeter"
    compileSdk = 36

    defaultConfig {
        // This APK is only an intermediate build artifact; never install it.
        applicationId = "dev.example.greeter.build"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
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
    // The host contains this API already; do NOT embed a second copy in the plugin.
    compileOnly(project(":plugin-api"))
}

// Let Android Gradle Plugin compile Kotlin into classes.dex inside a temporary APK,
// then package only that bytecode and plugin.json into a regular plugin ZIP.
tasks.register<Zip>("makePluginZip") {
    dependsOn("assembleDebug")
    archiveFileName.set("Greeter.zip")
    destinationDirectory.set(layout.buildDirectory.dir("outputs/plugin"))

    val debugApk = layout.buildDirectory.file("outputs/apk/debug/greeter-plugin-debug.apk")
    from({ zipTree(debugApk.get().asFile) }) {
        include("classes*.dex")
    }
    from("src/main/plugin.json")
}
