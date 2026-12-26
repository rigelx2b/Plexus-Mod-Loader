plugins {
    id("plexus.java-conventions")
}

description = "Plexus Mod Loader's early loading window: drawn in its own process while the game starts."

// The window's process runs only this module's classes: no dependencies besides the JDK's java.desktop.

tasks.test {
    // EarlyWindowCommandTest skips what needs a display. Without this input the skipped result would stay up to date, or
    // come from the build cache, on a machine that has one.
    inputs.property(
        "displayAvailable",
        dev.plexusmodloader.devtools.gradle.minecraft.GameDisplay.missing().isEmpty,
    )
}
