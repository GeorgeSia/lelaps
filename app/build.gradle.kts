import java.util.Properties

plugins {
    id("lelaps.android.application")
    id("lelaps.android.compose")
    id("lelaps.hilt")
}

/** Upload key for Google Play (Play App Signing). File is local only: keystore.properties (not in git). */
val keystoreProps =
    Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }

/**
 * Phase 19a "Protect the community".
 * -Plelaps.cloudProject=<Google Cloud project number> turns on Play Integrity (needed for the real server).
 * -Plelaps.localServer=true: test build that talks to the server on the dev PC (adb reverse tcp:8080 tcp:8080)
 *  and sends test tokens. Never for Play: bundleRelease refuses it.
 */
val localServer = findProperty("lelaps.localServer") == "true"
val cloudProject = (findProperty("lelaps.cloudProject") as String?)?.toLongOrNull() ?: 0L

/**
 * App version. Change only appVersion: MAJOR.MINOR.PATCH, each part 0-99.
 * versionCode = MAJOR*10000 + MINOR*100 + PATCH (1.0.0 -> 10000, 1.2.3 -> 10203), so it always grows with the name.
 * Every upload to Play needs a higher versionCode: raise PATCH for a fix, MINOR for new features.
 */
val appVersion = "1.0.0"
val appVersionCode =
    appVersion.split(".").map(String::toInt).let { parts ->
        require(parts.size == 3 && parts.all { it in 0..99 }) { "appVersion must be MAJOR.MINOR.PATCH, each 0-99" }
        parts[0] * 10_000 + parts[1] * 100 + parts[2]
    }

android {
    namespace = "eu.lelaps.app"

    defaultConfig {
        applicationId = "eu.lelaps.app"
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField(
            "String",
            "COMMUNITY_URL",
            if (localServer) "\"http://127.0.0.1:8080/\"" else "\"https://api.lelaps.eu/\"",
        )
        buildConfigField("long", "PLAY_CLOUD_PROJECT", "${cloudProject}L")
        buildConfigField("boolean", "COMMUNITY_LOCAL_TEST", localServer.toString())
        manifestPlaceholders["networkSecurityConfig"] =
            if (localServer) "@xml/network_local_server" else "@xml/network_default"
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("upload") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    androidResources {
        localeFilters += listOf("en", "el")
        generateLocaleConfig = true
    }

    buildFeatures {
        buildConfig = true
    }
}

// packageReleaseBundle: stop before any .aab is written, not only at the end of bundleRelease.
tasks.matching { it.name == "packageReleaseBundle" || it.name == "bundleRelease" }.configureEach {
    // Local copy: the configuration cache cannot store a reference to the build script itself.
    val isLocalServerBuild = localServer
    doFirst { check(!isLocalServerBuild) { "lelaps.localServer=true builds must never go to Play" } }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:alerts"))
    implementation(project(":core:rules"))
    implementation(project(":core:lists"))
    implementation(project(":core:link"))
    implementation(project(":core:text"))
    implementation(project(":feature:dns"))
    implementation(project(":feature:wifi"))
    implementation(project(":feature:calls"))
    implementation(project(":feature:messages"))
    implementation(project(":feature:device"))
    implementation(project(":feature:breach"))
    implementation(project(":feature:privacy"))
    implementation(project(":feature:help"))
    implementation(project(":feature:donate"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.okhttp)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.work.runtime.ktx)
}
