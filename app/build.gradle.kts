plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Android only installs an APK over the installed app (keeping its data) if it has the same package, the same signing
// key and a higher versionCode. The versionCode is minutes since 2026-01-01, so every build is newer than the last one.
val appVersionCode = ((System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L).toInt()
val appVersionName = "1.6"
// GitHub repository ("owner/name") whose latest release the in-app updater checks. Forks can pass -PupdateRepo=you/ToDo.
val updateRepo = providers.gradleProperty("updateRepo").orNull?.takeIf { it.isNotBlank() } ?: "theofficialbido/ToDo"

android {
    namespace = "app.todo"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.todo"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    // Release signing comes from RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD
    // (environment variables or Gradle properties). Without all four, release builds use the debug key.
    fun signingValue(name: String): String? =
        (System.getenv(name) ?: providers.gradleProperty(name).orNull)?.takeIf { it.isNotBlank() }
    val releaseStore = signingValue("RELEASE_STORE_FILE")
    val releasePassword = signingValue("RELEASE_STORE_PASSWORD")
    val releaseAlias = signingValue("RELEASE_KEY_ALIAS")
    val releaseKeyPassword = signingValue("RELEASE_KEY_PASSWORD")
    val hasReleaseKey = releaseStore != null && releasePassword != null && releaseAlias != null && releaseKeyPassword != null
    if (hasReleaseKey) {
        signingConfigs.create("release") {
            storeFile = file(releaseStore!!)
            storePassword = releasePassword
            keyAlias = releaseAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }
    lint { checkReleaseBuilds = false }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

// Room writes each database version's schema to app/schemas; commit the new file when the version goes up.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

/**
 * Optional BaseCamp integration: builds the APK and publishes it, with a version.json, to
 * %LOCALAPPDATA%/BaseCamp/update/todo, where the BaseCamp companion serves it as an update for the phone.
 */
tasks.register("publishUpdate") {
    group = "distribution"
    dependsOn("assembleRelease")
    doLast {
        val dir = File(System.getenv("LOCALAPPDATA") ?: error("LOCALAPPDATA is not set"), "BaseCamp/update/todo")
        dir.mkdirs()
        val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        apk.copyTo(File(dir, "app.apk"), overwrite = true)
        File(dir, "version.json").writeText("""{"versionCode":$appVersionCode,"versionName":"$appVersionName"}""")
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
    testImplementation(libs.sqlite.test)
}
