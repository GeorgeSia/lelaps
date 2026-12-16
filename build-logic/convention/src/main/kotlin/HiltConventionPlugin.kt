import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.kotlin.dsl.dependencies

class HiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.google.devtools.ksp")
            pluginManager.apply("com.google.dagger.hilt.android")
            dependencies {
                add("implementation", libs.lib("hilt-android"))
                add("ksp", libs.lib("hilt-compiler"))
                add("testImplementation", libs.lib("hilt-android-testing"))
                add("kspTest", libs.lib("hilt-compiler"))
            }
            // One KSP task at a time in the whole build. CI (2026-12-03, -14, -16): KSP running in parallel in
            // several modules once failed ("Context could not be resolved") and twice wrote no files at all, so
            // Hilt's class rewrite then failed ("Error occurred while instrumenting class ...Receiver").
            val kspLock =
                gradle.sharedServices.registerIfAbsent("kspOneAtATime", KspLock::class.java) {
                    maxParallelUsages.set(1)
                }
            tasks
                .matching { it.name.startsWith("ksp") && it.name.endsWith("Kotlin") }
                .configureEach { usesService(kspLock) }
        }
    }
}

/** Has no state; only limits how many KSP tasks run at once. */
abstract class KspLock : BuildService<BuildServiceParameters.None>
