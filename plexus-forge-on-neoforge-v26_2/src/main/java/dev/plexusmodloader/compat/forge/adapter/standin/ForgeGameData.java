package dev.plexusmodloader.compat.forge.adapter.standin;

import net.minecraftforge.registries.RegisterEvent;

/**
 * Stands in for Forge's {@code GameData.postRegisterEvents()} (ADR-0051 106), which never runs next to NeoForge. A Forge
 * mod's mixin into that method, which injects after Forge applies its object holders for a registry and reads the
 * registry event Forge stores in a local, is moved here whole by the rule {@code STAND_IN} ({@code
 * ForgeOnNeoForgeMixinRetargets}): its selector names {@link #postRegisterEvents()}, its injection points name {@link
 * #objectHoldersApplied}, and the local is the one this method stores.
 *
 * <p>Forge on NeoForge calls {@link #post} once for each registry, when every Forge mod got that registry's event. This
 * class must not be loaded before Mixin selected the mods' configurations; only that call loads it.
 *
 * <p>Thread: the thread NeoForge sends registry events on.
 */
public final class ForgeGameData {

    private static RegisterEvent current;

    private ForgeGameData() {}

    /** Runs {@link #postRegisterEvents()} for {@code event}, the registry event every Forge mod got. */
    public static void post(RegisterEvent event) {
        current = event;
        try {
            postRegisterEvents();
        } finally {
            current = null;
        }
    }

    /** The method the moved mixins select: stores the event in a local, then marks where object holders are applied. */
    public static void postRegisterEvents() {
        RegisterEvent registerEvent = current;
        objectHoldersApplied(registerEvent);
    }

    /** Where Forge applies its object holders for {@code event}'s registry; the moved injections go after this call. */
    public static void objectHoldersApplied(RegisterEvent event) {
        // A marker for the injection points; Forge's own object holders are not applied here.
    }
}
