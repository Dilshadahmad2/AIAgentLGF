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

rootProject.name = "AIAgent"

include(":app")

include(
    ":core:model",
    ":core:privacy",
    ":core:security",
    ":core:designsystem",
    ":core:network",
    ":core:files",
    ":core:names",
    ":core:database",
    ":core:datastore",
    ":core:data",
    ":core:testing",
)

include(
    ":feature:auth",
    ":feature:chat",
    ":feature:settings",
)
