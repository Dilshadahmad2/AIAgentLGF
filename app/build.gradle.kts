import java.util.Properties

plugins {
    id("aiagent.android.application")
    id("aiagent.android.compose")
    id("aiagent.android.hilt")
    id("aiagent.kotlin.serialization")
}

val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use(::load)
    }

android {
    defaultConfig {
        // Azure "Application (client) ID" for OneDrive. Not a secret. See SETUP.md.
        buildConfigField("String", "MS_CLIENT_ID", "\"${localProperties.getProperty("MS_CLIENT_ID", "")}\"")
        manifestPlaceholders["appAuthRedirectScheme"] = "com.aiagent.app"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:model"))
    implementation(project(":feature:auth"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
}
