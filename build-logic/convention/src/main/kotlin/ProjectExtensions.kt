import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.lib(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias).orElseThrow { IllegalArgumentException("No library '$alias' in libs.versions.toml") }

internal fun VersionCatalog.pluginId(alias: String): String =
    findPlugin(alias).orElseThrow { IllegalArgumentException("No plugin '$alias'") }.get().pluginId

/** Shared Android SDK levels. */
object LelapsSdk {
    const val COMPILE = 37
    const val TARGET = 36
    const val MIN = 29
}

/** Module namespace from its Gradle path, e.g. :core:link -> eu.lelaps.core.link */
internal fun Project.lelapsNamespace(): String = "eu.lelaps" + path.replace(':', '.').replace('-', '_')
