// M0 spike stack = preserved local toolchain (see M0_REPORT.md).
// AGP 8.10.1 / Kotlin 2.1.21 / Compose BOM 2025.05.01 are what is cached
// locally; upgrade to current stable is a pre-release task, not an M0 blocker.
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21" apply false
}
