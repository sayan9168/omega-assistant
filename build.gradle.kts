// Top-level build file.
// Plugin versions are declared once here with `apply false`, so the :app
// module can apply them without repeating (and possibly mismatching) versions.
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    // Kotlin 2.x ships the Compose compiler as a separate Gradle plugin whose
    // version must track the Kotlin version.
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
    // Phase 2: generates serializers for the strict JSON model replies.
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.20" apply false
}
