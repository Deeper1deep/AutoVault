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

rootProject.name = "AutoVault"

include(":app")
include(":core:security")
include(":core:crypto")
include(":core:storage")
include(":core:database")
include(":core:common")
include(":core:designsystem")
include(":feature:authentication")
include(":feature:dashboard")
include(":feature:gallery")
include(":feature:albums")
include(":feature:player")
include(":feature:filemanager")
include(":feature:backup")
include(":feature:recovery")
include(":feature:documents")
include(":feature:notes")
include(":feature:security")
include(":feature:activity")
include(":feature:settings")
