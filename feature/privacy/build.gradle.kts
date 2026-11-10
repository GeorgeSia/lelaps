plugins {
    id("lelaps.android.library")
    id("lelaps.android.compose")
    id("lelaps.hilt")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.exifinterface)
}
