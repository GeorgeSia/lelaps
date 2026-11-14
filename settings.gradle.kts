pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "lelaps"

include(":app")
include(
    ":core:common",
    ":core:ui",
    ":core:data",
    ":core:rules",
    ":core:lists",
    ":core:link",
    ":core:text",
    ":core:alerts",
    ":core:community",
)
include(
    ":feature:dns",
    ":feature:wifi",
    ":feature:calls",
    ":feature:messages",
    ":feature:device",
    ":feature:breach",
    ":feature:privacy",
    ":feature:help",
    ":feature:donate",
)
include(":tools:list-builder")
include(":tools:msg-corpus")
include(":server")
