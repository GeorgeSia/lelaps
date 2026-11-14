plugins {
    id("lelaps.jvm.library")
    alias(libs.plugins.kotlin.serialization)
    application
}

application {
    mainClass.set("eu.lelaps.tools.msgcorpus.MainKt")
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:lists"))
    implementation(project(":core:rules"))
    implementation(project(":core:link"))
    implementation(project(":core:text"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)
}

// PC-only commands (Phase 22). Run from the repo root so relative paths work.
fun registerCommand(
    name: String,
    command: String,
    info: String,
) = tasks.register<JavaExec>(name) {
    group = "lelaps"
    description = info
    mainClass.set("eu.lelaps.tools.msgcorpus.MainKt")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir = rootDir
    args(
        listOf(command) +
            (project.findProperty("msgArgs")?.toString()?.split(" ")?.filter { it.isNotBlank() } ?: emptyList()),
    )
    maxHeapSize = "2g"
}

registerCommand("buildCorpus", "build", "Downloads the public sets and writes build/msg-corpus/corpus.jsonl")
registerCommand(
    "evaluateMessages",
    "evaluate",
    "Runs the message check on the test split; -PmsgArgs=--check compares with tools/msg-corpus/baseline.json",
)
registerCommand("trainTextModel", "train", "Trains the text model and writes build/msg-corpus/text-model.bin")
