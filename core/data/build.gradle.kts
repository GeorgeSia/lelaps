plugins {
    id("lelaps.android.library")
    id("lelaps.hilt")
    alias(libs.plugins.room)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:common"))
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
