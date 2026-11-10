plugins {
    id("lelaps.jvm.library")
}

dependencies {
    implementation(project(":core:common"))
    api(project(":core:lists"))
    api(project(":core:rules"))
    implementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
}
