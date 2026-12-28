import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
val basePackage = providers.gradleProperty("aiagent.basePackage").get()
val appId = providers.gradleProperty("aiagent.applicationId").getOrElse(basePackage)

android {
    namespace = basePackage
    compileSdk =
        libs
            .findVersion("compileSdk")
            .get()
            .requiredVersion
            .toInt()

    defaultConfig {
        applicationId = appId
        minSdk =
            libs
                .findVersion("minSdk")
                .get()
                .requiredVersion
                .toInt()
        targetSdk =
            libs
                .findVersion("targetSdk")
                .get()
                .requiredVersion
                .toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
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
