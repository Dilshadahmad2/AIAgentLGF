plugins {
    id("aiagent.jvm.library")
    id("aiagent.kotlin.serialization")
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
}
