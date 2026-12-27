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
    ":core:sysinfo",
    ":core:media",
    ":core:capabilities",
    ":core:settingsdata",
    ":core:engine",
    ":core:adaptive",
    ":core:link",
    ":apps:launcher",
    ":apps:center",
    ":apps:cameraprobe",
    ":apps:camera",
    ":apps:system",
    ":apps:optimizer",
)

// Only for the emulator tests of LR System.
if (System.getenv("LR_FAKEMIUI") != null) include(":tools:fakemiui")
if (System.getenv("LR_FAKERECORDER") != null) include(":tools:fakerecorder")
