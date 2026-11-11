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

android {
    namespace = "eu.lelaps.app"

    defaultConfig {
        applicationId = "eu.lelaps.app"
        versionCode = 1
        versionName = "0.1.0"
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
