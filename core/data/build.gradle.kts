plugins {
    id("lelaps.android.library")
    id("lelaps.hilt")
    alias(libs.plugins.room)
}

dependencies {
    api(project(":core:common"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    testImplementation(libs.androidx.room.testing)
}

room {
    schemaDirectory("$projectDir/schemas")
}
