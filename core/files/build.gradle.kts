plugins {
    id("aiagent.android.library")
    id("aiagent.android.hilt")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.text.recognition.devanagari)
    implementation(libs.pdfbox.android)
}
