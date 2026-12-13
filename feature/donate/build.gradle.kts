plugins {
    id("lelaps.android.library")
    id("lelaps.android.compose")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(libs.androidx.compose.material.icons)
}
