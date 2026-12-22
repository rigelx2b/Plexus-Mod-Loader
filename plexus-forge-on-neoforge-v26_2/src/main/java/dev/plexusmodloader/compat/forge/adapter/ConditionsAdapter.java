package dev.plexusmodloader.compat.forge.adapter;

import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraftforge.registries.DeferredRegister;
import net.neoforged.neoforge.common.conditions.ConditionContext;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Forge's resource conditions read as NeoForge's (ADR-0051 103). The host renames Forge's {@code ICondition} and its
 * {@code IContext} to NeoForge's in a Forge mod's classes, and turns these Forge uses into calls of this class ({@code
 * ForgeMemberCalls} in the bridge API):
 *
 * <ul>
 *   <li>reads of {@code ForgeRegistries.CONDITION_SERIALIZERS} and {@code ForgeRegistries.Keys.CONDITION_SERIALIZERS}:
 *       NeoForge's condition codec registry, so a Forge mod registers its condition codecs there, through Forge's
 *       {@code RegisterEvent} for that registry, and NeoForge's {@code ICondition.CODEC} reads them;
 *   <li>{@code ConditionCodec.getContext(ops)}: the context NeoForge's {@link ConditionalOps} carries, which NeoForge's
 *       loaders (recipes among them) read with; Forge's reads it from a member MinecraftForge's patch adds to the ops,
 *       which NeoForge's game does not have;
 *   <li>{@code condition.test(context, ops)}: Forge's test of a Forge mod's condition ({@link ForgeCondition}), or
 *       NeoForge's test of NeoForge's, which takes no ops;
 *   <li>{@code context.getTag(tag)}: what the tag being loaded holds (ADR-0051 164).
 * </ul>
 *
 * <p>Conditions are found by NeoForge's names: data written for MinecraftForge that names Forge's own conditions ({@code
 * forge:mod_loaded} and the like) does not read here.
 *
 * <p>Thread: any; the holder is made once.
 */
public final class ConditionsAdapter implements ForgeAdapter {

    private static final String REGISTRY_HOOKS = "dev.plexusmodloader.compat.forge.fml.ForgeRegistryHooks";

    private static final Object LOCK = new Object();

    /** NeoForge's {@code IContext.getTag}, or null on 26.1 and 26.1.1. */
    private static final Method CONTEXT_TAG = contextTag();

    private static volatile DeferredRegister.RegistryHolder<MapCodec<? extends ICondition>> conditionSerializers;

    @Override
    public void install(AdapterHost host) {
        // Nothing to listen to: the reads and calls come here.
    }

    /** In place of Forge's {@code ForgeRegistries.Keys.CONDITION_SERIALIZERS}: NeoForge's condition codec registry key. */
    public static ResourceKey<Registry<MapCodec<? extends ICondition>>> conditionSerializersKey() {
        return NeoForgeRegistries.Keys.CONDITION_CODECS;
    }

    /**
     * In place of Forge's {@code ForgeRegistries.CONDITION_SERIALIZERS}: a holder whose registry is the host's view of
     * NeoForge's condition codec registry ({@code ForgeRegistryHooks.gameRegistry} in the Forge bridge's host), the same
     * view Forge's {@code RegisterEvent.getForgeRegistry()} answers for that registry.
     *
     * @throws IllegalStateException when the holder or the view cannot be made
     */
    public static DeferredRegister.RegistryHolder<MapCodec<? extends ICondition>> conditionSerializers() {
        DeferredRegister.RegistryHolder<MapCodec<? extends ICondition>> holder = conditionSerializers;
        if (holder != null) {
            return holder;
        }
        synchronized (LOCK) {
            if (conditionSerializers == null) {
                conditionSerializers = registryHolder();
            }
            return conditionSerializers;
        }
    }

    /**
     * In place of Forge's {@code ConditionCodec.getContext(ops)}: the context of NeoForge's {@link ConditionalOps}, or
     * {@link ICondition.IContext#EMPTY} for other ops, as Forge answers ops without a context.
     */
    public static <T> ICondition.IContext getContext(DynamicOps<T> ops) {
        if (ops instanceof ConditionalOps<T>) {
            return ConditionalOps.retrieveContext()
                    .codec()
                    .parse(ops, ops.emptyMap())
                    .result()
                    .orElse(ICondition.IContext.EMPTY);
        }
        return ICondition.IContext.EMPTY;
    }

    /**
     * In place of Forge's {@code condition.test(context, ops)}: a Forge mod's condition tests itself with both, any other
     * (NeoForge's own, read by NeoForge's codec) with the context.
     */
    public static boolean test(ICondition condition, ICondition.IContext context, DynamicOps<?> ops) {
        if (condition instanceof ForgeCondition forge) {
            return forge.test(context, ops);
        }
        return condition.test(context);
    }

    /**
     * In place of Forge's {@code context.getTag(tag)}: the tag's entries, or none for a tag that is not loaded.
     * NeoForge's context has the method from 26.1.2 on; before, its {@link ConditionContext} holds the tags being loaded
     * in a private map, which this reads.
     *
     * @throws IllegalStateException if the context has neither, but says that the tag is loaded
     */
    @SuppressWarnings("unchecked")
    public static <T> Collection<Holder<T>> getTag(ICondition.IContext context, TagKey<T> tag) {
        try {
            if (CONTEXT_TAG != null) {
                return (Collection<Holder<T>>) CONTEXT_TAG.invoke(context, tag);
            }
            if (!context.isTagLoaded(tag)) {
                return List.of();
            }
            if (context instanceof ConditionContext) {
                Field pending = ConditionContext.class.getDeclaredField("pendingTags");
                pending.setAccessible(true);
                HolderLookup.RegistryLookup<T> lookup =
                        (HolderLookup.RegistryLookup<T>) ((Map<?, ?>) pending.get(context)).get(tag.registry());
                return lookup.getOrThrow(tag).stream().toList();
            }
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException unchecked) {
                throw unchecked;
            }
            throw new IllegalStateException("Cannot read the tag " + tag.location(), e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read the tag " + tag.location(), e);
        }
        throw new IllegalStateException("Cannot read the tag " + tag.location() + " from " + context.getClass());
    }

    private static Method contextTag() {
        try {
            return ICondition.IContext.class.getMethod("getTag", TagKey.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static DeferredRegister.RegistryHolder<MapCodec<? extends ICondition>> registryHolder() {
        ResourceKey<Registry<MapCodec<? extends ICondition>>> key = NeoForgeRegistries.Keys.CONDITION_CODECS;
        try {
            Constructor<?> constructor =
                    DeferredRegister.RegistryHolder.class.getDeclaredConstructor(ResourceKey.class);
            constructor.setAccessible(true);
            @SuppressWarnings("unchecked")
            DeferredRegister.RegistryHolder<MapCodec<? extends ICondition>> holder =
                    (DeferredRegister.RegistryHolder<MapCodec<? extends ICondition>>) constructor.newInstance(key);
            // The view implements the IForgeRegistry of this class's loader, as the hook looks it up from its caller.
            Object view = Class.forName(REGISTRY_HOOKS, true, ConditionsAdapter.class.getClassLoader())
                    .getMethod("gameRegistry", Object.class)
                    .invoke(null, key);
            Field registry = DeferredRegister.RegistryHolder.class.getDeclaredField("registry");
            registry.setAccessible(true);
            registry.set(holder, view);
            return holder;
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(
                    "Forge's ForgeRegistries.CONDITION_SERIALIZERS as NeoForge's " + key + ": " + e.getCause(),
                    e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "Forge's ForgeRegistries.CONDITION_SERIALIZERS as NeoForge's " + key + ": " + e, e);
        }
    }
}
