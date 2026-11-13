plugins {
    id("lelaps.jvm.library")
}

dependencies {
    implementation(project(":core:common"))
    api(project(":core:rules"))
    implementation(project(":core:link"))
}
