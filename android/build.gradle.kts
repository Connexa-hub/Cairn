plugins {
    // Version set chosen as a mutually-compatible whole, not independently:
    // the 2026 dependency set (Compose BOM 2026.06.01, kotlinx-serialization
    // 1.11, Room 2.8.4) is compiled with Kotlin 2.3 metadata, which a
    // Kotlin 2.1 compiler cannot read ("binary version of its metadata is
    // 2.3.0, expected version is 2.1.0" — verified by a real local build).
    // So Kotlin is 2.3.20, KSP is the matching 2.3.x line, and AGP is
    // 8.13.2 (latest 8.x; AGP 9 is a large breaking migration and Hilt
    // 2.57.2 predates its AGP-9 gate). Gradle 8.14.9 (see
    // gradle-wrapper.properties; CI pins the same version).
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.3.20" apply false
    // Compose compiler lives in the Kotlin repo (2.0+) via this plugin.
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
    // Hilt pinned to 2.57.2: 2.59.x introduced a hard "requires AGP 9.0.0+"
    // gate. 2.57.2 works cleanly with AGP 8.x.
    id("com.google.dagger.hilt.android") version "2.57.2" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.3.20" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
}
