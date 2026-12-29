plugins {
    id("aiagent.android.library")
    id("aiagent.android.hilt")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:network"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.onnxruntime.android)
}
