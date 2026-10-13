plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Android only installs an APK over the installed app (keeping its data) if it has the same package, the same signing
// key and a higher versionCode. The key is the debug keystore, which stays the same on this laptop. The versionCode is
// minutes since 2026-01-01, so every build is newer than the last one, and ToDoDesk can tell from it when a build was made.
val appVersionCode = ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt()
val appVersionName = "1.1"

android {
    namespace = "com.bido.todo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bido.todo"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // signed with the local debug key so the APK can be installed directly
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    lint { checkReleaseBuilds = false }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

/**
 * Builds the APK and publishes it for the phone: copies it and a version.json to %LOCALAPPDATA%\ToDoDesk\update\todo, where
 * ToDoDesk serves it. ToDoDesk runs this task itself when you press "Update phone".
 */
tasks.register("publishUpdate") {
    group = "distribution"
    dependsOn("assembleRelease")
    doLast {
        val dir = File(System.getenv("LOCALAPPDATA") ?: error("LOCALAPPDATA is not set"), "ToDoDesk/update/todo")
        dir.mkdirs()
        val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        apk.copyTo(File(dir, "app.apk"), overwrite = true)
        File(dir, "version.json").writeText("""{"versionCode":$appVersionCode,"versionName":"$appVersionName"}""")
        // a copy with a friendly name in the project folder, for installing by hand the first time
        apk.copyTo(File(rootProject.projectDir, "ToDo.apk"), overwrite = true)
        println("Published ToDo $appVersionName (build $appVersionCode) to $dir")
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.vm)
    implementation(libs.lifecycle.runtime)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json.test)
}
