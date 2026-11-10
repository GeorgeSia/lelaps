plugins {
    id("lelaps.jvm.library")
    alias(libs.plugins.kotlin.serialization)
    application
}

application {
    mainClass.set("eu.lelaps.tools.listbuilder.MainKt")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:lists"))
    implementation(project(":core:rules"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.bouncycastle)
    implementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
}
