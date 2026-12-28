// kotlinx.serialization compiler plugin. Wrapped here because build-logic is the only place
// that has the plugin on its classpath (see build-logic/convention/build.gradle.kts).
plugins {
    id("org.jetbrains.kotlin.plugin.serialization")
}
