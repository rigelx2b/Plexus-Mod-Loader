package dev.plexusmodloader.compat.forge.adapter.standin;

import com.mojang.serialization.Codec;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.tags.ITagManager;

/**
 * Stands in for Forge's {@code ForgeRegistry} (ADR-0051 140), whose {@code add} never runs next to NeoForge: Forge's own
 * registries are never made, and the fields of Forge's {@code ForgeRegistries} hold the host's views of the game's
 * registries instead. A Forge mod's mixin into {@code add(int, Identifier, Object, String)}, an instance method, is
 * moved here whole by the rule {@code STAND_IN} ({@code ForgeOnNeoForgeMixinRetargets}); its handler runs at the end of
 * {@link #add} of this object.
 *
 * <p>So that such a handler can tell the registries apart as on MinecraftForge, by comparing itself with the fields of
 * {@code ForgeRegistries}, the host puts an object of this class in each of those fields ({@link #of}): it answers every
 * member of {@code IForgeRegistry} through the host's view, and is the same object Forge's {@code
 * RegisterEvent.getForgeRegistry()} gives.
 *
 * <p>On MinecraftForge {@code add} runs once for each entry of the registry, the game's own included, as it is added.
 * Here {@link #watchAll} gives {@link #add} each entry the game's registry of the same key has at that point and then,
 * through a NeoForge add callback, each entry added later. The {@code id} is the entry's ID in the game's registry and
 * the {@code owner} its namespace; MinecraftForge passes the requested ID and the active mod's ID. A registry that is not
 * among the game's built-in registries ({@code BuiltInRegistries.REGISTRY}) gets no calls.
 *
 * <p>This class must not be loaded before Mixin selected the mods' configurations; the host loads it when Forge's {@code
 * ForgeRegistries} makes its fields.
 *
 * <p>Thread: {@link #of} on the thread that initializes {@code ForgeRegistries}; {@link #watchAll} on the thread NeoForge
 * sends registry events on; {@link #add} on the thread that adds to the game's registry.
 *
 * @param <V> the registry's entry type
 */
public final class ForgeRegistryStandIn<V> implements IForgeRegistry<V> {

    private static final List<ForgeRegistryStandIn<?>> MADE = new CopyOnWriteArrayList<>();

    private final IForgeRegistry<V> view;
    private final ResourceKey<? extends Registry<V>> key;
    private boolean watched;

    private ForgeRegistryStandIn(IForgeRegistry<V> view, ResourceKey<? extends Registry<V>> key) {
        this.view = view;
        this.key = key;
    }

    /**
     * The object for a field of Forge's {@code ForgeRegistries}: {@code view}, the host's {@code IForgeRegistry} view of
     * the game's registry under {@code key} (a {@code ResourceKey} of a registry), behind this stand-in.
     *
     * @throws ClassCastException when {@code view} is not an {@code IForgeRegistry} or {@code key} not a {@code
     *     ResourceKey}
     */
    @SuppressWarnings("unchecked")
    public static Object of(Object view, Object key) {
        ForgeRegistryStandIn<?> standIn = new ForgeRegistryStandIn<>(
                (IForgeRegistry<Object>) view, (ResourceKey<? extends Registry<Object>>) key);
        MADE.add(standIn);
        return standIn;
    }

    /**
     * Gives {@link #add} of each stand-in made so far every entry its game registry has, and adds a callback that gives it
     * each entry added later. A stand-in already watched is left as it is. Call it after Forge's {@code ForgeRegistries}
     * made its fields, so that a handler that reads them finds this object there.
     *
     * @return the number of existing entries given, for the host's log
     */
    public static int watchAll() {
        int given = 0;
        for (ForgeRegistryStandIn<?> standIn : MADE) {
            given += standIn.watch();
        }
        return given;
    }

    /** Watches this stand-in's registry; the number of existing entries given to {@link #add}. */
    @SuppressWarnings("unchecked")
    private synchronized int watch() {
        if (watched) {
            return 0;
        }
        watched = true;
        Registry<V> registry = (Registry<V>) BuiltInRegistries.REGISTRY.getValue(key.identifier());
        if (registry == null) {
            return 0;
        }
        // The callback first: an entry added while the existing ones are given is then given twice, not missed.
        // Fully named: IForgeRegistry has a member type of the same simple name.
        registry.addCallback(new net.neoforged.neoforge.registries.callback.AddCallback<V>() {
            @Override
            public void onAdd(Registry<V> game, int id, ResourceKey<V> entryKey, V value) {
                add(id, entryKey.identifier(), value, entryKey.identifier().getNamespace());
            }
        });
        int given = 0;
        for (V value : registry) {
            Identifier name = registry.getKey(value);
            add(registry.getId(value), name, value, name.getNamespace());
            given++;
        }
        return given;
    }

    /**
     * The method the moved mixins select, as Forge's {@code ForgeRegistry.add(int, Identifier, Object, String)}: {@code
     * value} was added under {@code name} with {@code id}. It returns {@code id}; the moved handlers run before it
     * returns.
     */
    int add(int id, Identifier name, V value, String owner) {
        added();
        return id;
    }

    /** Where Forge's {@code add} runs its add callbacks; a marker for the rule, which calls nothing. */
    static void added() {
        // Forge's own add callbacks are not run here.
    }

    @Override
    public ResourceKey<Registry<V>> getRegistryKey() {
        return view.getRegistryKey();
    }

    @Override
    public Identifier getRegistryName() {
        return view.getRegistryName();
    }

    @Override
    public void register(String name, V value) {
        view.register(name, value);
    }

    @Override
    public void register(Identifier name, V value) {
        view.register(name, value);
    }

    @Override
    public boolean containsKey(Identifier name) {
        return view.containsKey(name);
    }

    @Override
    public boolean containsValue(V value) {
        return view.containsValue(value);
    }

    @Override
    public boolean isEmpty() {
        return view.isEmpty();
    }

    @Override
    public V getValue(Identifier name) {
        return view.getValue(name);
    }

    @Override
    public Identifier getKey(V value) {
        return view.getKey(value);
    }

    @Override
    public Identifier getDefaultKey() {
        return view.getDefaultKey();
    }

    @Override
    public Optional<ResourceKey<V>> getResourceKey(V value) {
        return view.getResourceKey(value);
    }

    @Override
    public Set<Identifier> getKeys() {
        return view.getKeys();
    }

    @Override
    public Collection<V> getValues() {
        return view.getValues();
    }

    @Override
    public Set<Map.Entry<ResourceKey<V>, V>> getEntries() {
        return view.getEntries();
    }

    @Override
    public Codec<V> getCodec() {
        return view.getCodec();
    }

    @Override
    public Optional<Holder<V>> getHolder(ResourceKey<V> entryKey) {
        return view.getHolder(entryKey);
    }

    @Override
    public Optional<Holder<V>> getHolder(Identifier name) {
        return view.getHolder(name);
    }

    @Override
    public Optional<Holder<V>> getHolder(V value) {
        return view.getHolder(value);
    }

    @Override
    public ITagManager<V> tags() {
        return view.tags();
    }

    @Override
    public Optional<Holder.Reference<V>> getDelegate(ResourceKey<V> entryKey) {
        return view.getDelegate(entryKey);
    }

    @Override
    public Holder.Reference<V> getDelegateOrThrow(ResourceKey<V> entryKey) {
        return view.getDelegateOrThrow(entryKey);
    }

    @Override
    public Optional<Holder.Reference<V>> getDelegate(Identifier name) {
        return view.getDelegate(name);
    }

    @Override
    public Holder.Reference<V> getDelegateOrThrow(Identifier name) {
        return view.getDelegateOrThrow(name);
    }

    @Override
    public Optional<Holder.Reference<V>> getDelegate(V value) {
        return view.getDelegate(value);
    }

    @Override
    public Holder.Reference<V> getDelegateOrThrow(V value) {
        return view.getDelegateOrThrow(value);
    }

    @Override
    public <T> T getSlaveMap(SlaveKey<T> slaveKey) {
        return view.getSlaveMap(slaveKey);
    }

    @Override
    public Iterator<V> iterator() {
        return view.iterator();
    }

    @Override
    public String toString() {
        return view.toString();
    }
}
