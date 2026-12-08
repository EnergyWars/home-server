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
    }
}

rootProject.name = "HomeServer"
include(":shared")
include(":core")
include(":server")
include(":app")

val baseProjectDir: File = providers.gradleProperty("wafflehqBaseProjectDir")
    .map { File(it) }
    .orElse(File(settingsDir, "../base-project"))
    .get()
    .canonicalFile

val baseLibDir = File(baseProjectDir, "lib")
check(baseLibDir.isDirectory) { "WaffleHQ base project lib directory not found: $baseLibDir" }

listOf(
    "ui-core",
    "navigation",
    "database",
    "backupcore",
    "settings",
    "gemini",
    "quickpicker",
    "astronomy",
).forEach { module ->
    include(":lib:$module")
    project(":lib:$module").projectDir = File(baseLibDir, module)
}
project(":lib").projectDir = baseLibDir
