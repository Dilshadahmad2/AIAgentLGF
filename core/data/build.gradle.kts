plugins {
    id("aiagent.android.library")
    id("aiagent.android.hilt")
    id("aiagent.kotlin.serialization")
}

android {
    // Overridden by :app; AppAuth's manifest needs a value in every module that sees it.
    defaultConfig.manifestPlaceholders["appAuthRedirectScheme"] = "com.aiagent.app"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:privacy"))
    implementation(project(":core:security"))
    implementation(project(":core:files"))
    implementation(project(":core:names"))
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.play.services.auth)
    implementation(libs.appauth)
}
