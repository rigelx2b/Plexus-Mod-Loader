package dev.plexusmodloader.compat.forge.adapter;

/**
 * One group of Forge API that works next to NeoForge because of listeners on NeoForge's events (ADR-0051 81). Each is
 * listed in {@code META-INF/plexusmodloader/forge-adapters.properties} with the Forge classes it makes work; the NeoForge
 * host installs those whose classes and members this NeoForge and Forge release have, and leaves out the Forge mods that
 * need another.
 *
 * <p>An implementation has a public constructor without arguments.
 */
interface ForgeAdapter {

    /** Adds the adapter's listeners, once in a launch, on FML's construct stage before the first Forge mod's. */
    void install(AdapterHost host);
}
