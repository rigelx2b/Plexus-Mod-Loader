package dev.plexusmodloader.compat.forge.adapter;

import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;

/**
 * Where an adapter adds its listeners.
 *
 * @param game NeoForge's game bus
 * @param mod the mod bus of the first Forge mod constructed, on which NeoForge posts its mod bus events once
 * @param client whether this is a client game
 * @param log Plexus Mod Loader's log
 */
record AdapterHost(IEventBus game, IEventBus mod, boolean client, Consumer<String> log) {}
