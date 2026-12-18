package dev.plexusmodloader.compat.forge.adapter;

/**
 * The index entry for Forge's menu factory (ADR-0051 105). The host renames Forge's {@code IContainerFactory} to
 * NeoForge's in a Forge mod's classes, and a mod's class or lambda that implemented Forge's implements {@link
 * ForgeContainerFactory} in its place. No call comes here; the adapter names that interface ({@link #FACTORY}), so the
 * host's check before launch reads it against the release and leaves out the mods naming Forge's factory where it does
 * not link.
 *
 * <p>Thread: stateless.
 */
public final class ContainerFactoryAdapter implements ForgeAdapter {

    /** The interface a Forge mod's menu factory implements on NeoForge. */
    static final Class<?> FACTORY = ForgeContainerFactory.class;

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the host's renaming does the work.
    }
}
