plugins {
    id("lelaps.android.library")
    id("lelaps.android.compose")
}

dependencies {
    api(project(":core:common"))
    api(libs.androidx.compose.material.icons)
}
