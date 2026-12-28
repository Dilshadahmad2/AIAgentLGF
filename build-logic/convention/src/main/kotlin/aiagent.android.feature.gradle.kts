// Standard setup for every feature:* module.
// Features depend only on core:data, core:designsystem and core:model, never on each other.
// Cross-feature navigation goes through route objects wired up in :app.
// Enforced by ./gradlew checkModuleBoundaries.
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

plugins {
    id("aiagent.android.library")
    id("aiagent.android.compose")
    id("aiagent.android.hilt")
    id("aiagent.kotlin.serialization")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    add("implementation", project(":core:data"))
    add("implementation", project(":core:designsystem"))
    add("implementation", project(":core:model"))
    add("implementation", libs.findLibrary("androidx-lifecycle-runtime-compose").get())
    add("implementation", libs.findLibrary("androidx-lifecycle-viewmodel-compose").get())
    add("implementation", libs.findLibrary("androidx-navigation-compose").get())
    add("implementation", libs.findLibrary("androidx-hilt-navigation-compose").get())
    add("implementation", libs.findLibrary("kotlinx-serialization-json").get())

    add("testImplementation", project(":core:testing"))
    add("testImplementation", libs.findLibrary("kotlinx-coroutines-test").get())
}
