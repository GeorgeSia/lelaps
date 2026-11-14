plugins {
    id("lelaps.jvm.library")
}

dependencies {
    implementation(project(":core:common"))
    api(project(":core:rules"))
    api(project(":core:link"))
}
