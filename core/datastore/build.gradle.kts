plugins {
    id("aiagent.android.library")
    id("aiagent.android.hilt")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:security"))
    implementation(libs.androidx.datastore.preferences)
}
