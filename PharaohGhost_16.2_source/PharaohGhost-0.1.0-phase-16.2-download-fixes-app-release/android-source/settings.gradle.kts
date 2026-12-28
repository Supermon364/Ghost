pluginManagement {
    repositories {
        // Preserved local cache first (owner instruction: keep build tools/libraries),
        // then official repos for anything not cached.
        maven { url = uri("file:///home/hatch/workspace/tools/local-maven") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("file:///home/hatch/workspace/tools/local-maven") }
        google()
        mavenCentral()
    }
}
rootProject.name = "PharaohGhost"
include(":app")
