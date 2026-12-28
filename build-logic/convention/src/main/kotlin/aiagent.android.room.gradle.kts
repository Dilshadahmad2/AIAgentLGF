import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

// Apply AFTER aiagent.android.library. Exported schemas go to <module>/schemas.
plugins {
    id("com.google.devtools.ksp")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

ksp {
    arg(
        "room.schemaLocation",
        layout.projectDirectory
            .dir("schemas")
            .asFile.path,
    )
    arg("room.generateKotlin", "true")
}

dependencies {
    add("implementation", libs.findLibrary("androidx-room-runtime").get())
    add("implementation", libs.findLibrary("androidx-room-ktx").get())
    add("ksp", libs.findLibrary("androidx-room-compiler").get())
}
