package dev.voidmodloader.runtime.lifecycle;

/**
 * VML's launch phases, in order. Names follow the loading pipeline of design doc §11; phases not
 * implemented yet (system registration, conflict resolution, runtime monitoring) are added when
 * their features exist.
 */
public enum RuntimePhase {
    BOOTSTRAP,
    DISCOVERY,
    METADATA_VALIDATION,
    DEPENDENCY_RESOLUTION,
    TRANSFORMATION_PLANNING,
    LIFECYCLE_INITIALIZATION,
    GAME_LAUNCH,
    SHUTDOWN
}
