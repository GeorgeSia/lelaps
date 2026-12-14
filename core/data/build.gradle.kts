plugins {
    id("lelaps.android.library")
    id("lelaps.hilt")
    alias(libs.plugins.room)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:common"))
    api(project(":core:rules"))
    api(project(":core:lists"))
    api(project(":core:community"))
    api(project(":core:text"))
    implementation(libs.okhttp)
    implementation(libs.libphonenumber)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    testImplementation(libs.okhttp.mockwebserver)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.androidx.room.testing)
}

room {
    schemaDirectory("$projectDir/schemas")
}
