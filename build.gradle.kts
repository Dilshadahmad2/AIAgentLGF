import org.gradle.api.artifacts.ProjectDependency

plugins {
    base
    alias(libs.plugins.spotless)
}

spotless {
    kotlin {
        target("**/*.kt")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
    }
}

// ---------------------------------------------------------------------------
// Module boundary rules (see CLAUDE.md). Run: ./gradlew checkModuleBoundaries
// ---------------------------------------------------------------------------
val featureAllowedDeps = setOf(":core:data", ":core:designsystem", ":core:model", ":core:testing")

fun violatesBoundary(
    from: String,
    to: String,
): String? =
    when {
        to == ":app" -> "nothing may depend on :app"
        from.startsWith(":feature:") && to.startsWith(":feature:") -> "features must never depend on each other"
        from.startsWith(":feature:") && to !in featureAllowedDeps ->
            "features may only depend on core:data, core:designsystem and core:model"
        from.startsWith(":core:") && to.startsWith(":feature:") -> "core modules must not depend on feature modules"
        from == ":core:model" -> "core:model is pure Kotlin and depends on no other module"
        else -> null
    }

val checkModuleBoundaries by tasks.registering {
    group = "verification"
    description = "Fails if the module dependency rules are violated."
    // Resolved at configuration time so doLast only captures strings (configuration-cache safe).
    val violations: List<String> =
        subprojects
            .flatMap { module ->
                module.configurations
                    .flatMap { it.dependencies.withType(ProjectDependency::class.java) }
                    .map { module.path to it.path }
            }.distinct()
            .filter { (from, to) -> from != to }
            .mapNotNull { (from, to) -> violatesBoundary(from, to)?.let { "$from -> $to: $it" } }
    doLast {
        if (violations.isNotEmpty()) {
            throw GradleException("Module boundary violations:\n" + violations.joinToString("\n"))
        }
    }
}

tasks.named("check") {
    dependsOn(checkModuleBoundaries)
}
