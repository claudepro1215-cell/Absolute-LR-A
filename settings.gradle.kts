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
    ":core:hole",
    ":core:wall",
    ":core:sysinfo",
    ":core:media",
    ":apps:launcher",
    ":apps:center",
    ":apps:cameraprobe",
    ":apps:camera",
    ":apps:system",
)

// Only for the emulator tests of LR System.
if (System.getenv("LR_FAKEMIUI") != null) include(":tools:fakemiui")
if (System.getenv("LR_FAKERECORDER") != null) include(":tools:fakerecorder")
if (System.getenv("LR_FAKEISLAND") != null) include(":tools:fakeisland")
