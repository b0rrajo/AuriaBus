// Las versiones de los plugins están en settings.gradle.kts (pluginManagement).
// Se declaran aquí una sola vez para que todos los módulos compartan el mismo plugin de Kotlin.
plugins {
    id("com.android.application") apply false
    id("org.jetbrains.kotlin.android") apply false
    id("org.jetbrains.kotlin.jvm") apply false
    id("org.jetbrains.kotlin.plugin.compose") apply false
    id("com.google.devtools.ksp") apply false
}
