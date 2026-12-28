import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
val basePackage = providers.gradleProperty("aiagent.basePackage").get()

android {
    // :core:designsystem -> <basePackage>.core.designsystem
    namespace = basePackage + project.path.replace(":", ".")
    compileSdk =
        libs
            .findVersion("compileSdk")
            .get()
            .requiredVersion
            .toInt()

    defaultConfig {
        minSdk =
            libs
                .findVersion("minSdk")
                .get()
                .requiredVersion
                .toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    add("testImplementation", libs.findLibrary("junit").get())
}
