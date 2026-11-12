plugins {
    id("lelaps.jvm.library")
    alias(libs.plugins.kotlin.serialization)
    application
}

application {
    mainClass.set("eu.lelaps.server.MainKt")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:community"))
    implementation(project(":core:rules"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.bouncycastle)
    implementation(libs.libphonenumber)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.sqlite.jdbc)
    implementation(libs.logback.classic)
    implementation(libs.google.auth)
    testImplementation(libs.ktor.server.test.host)
}
