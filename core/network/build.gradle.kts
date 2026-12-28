plugins {
    id("aiagent.android.library")
    id("aiagent.android.hilt")
    id("aiagent.kotlin.serialization")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}
