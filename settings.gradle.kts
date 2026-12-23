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

rootProject.name = "absolute-lr"

include(
    ":core:designsystem",
    ":core:sysinfo",
    ":core:media",
    ":apps:launcher",
    ":apps:center",
    ":apps:cameraprobe",
    ":apps:camera",
    ":apps:gaming",
)

// Only for the emulator tests of LR Gaming.
if (System.getenv("LR_TESTGAME") != null) include(":tools:testgame")
