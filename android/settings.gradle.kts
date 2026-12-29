pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // ใช้เฉพาะตัวอ่านตัวหนังสือ (Tesseract)
        maven("https://jitpack.io") {
            content { includeGroupByRegex("cz\\.adaptech.*") }
        }
    }
}
rootProject.name = "jodngern"
include(":app")
