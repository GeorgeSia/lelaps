plugins {
    id("lelaps.android.library")
    id("lelaps.hilt")
}

dependencies {
    api(project(":core:common"))
    implementation(libs.androidx.core.ktx)
}
