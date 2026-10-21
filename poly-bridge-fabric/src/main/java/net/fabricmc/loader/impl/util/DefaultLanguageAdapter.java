package net.fabricmc.loader.impl.util;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.LanguageAdapter;
import net.fabricmc.loader.api.LanguageAdapterException;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.impl.FabricLoaderImpl;

/**
 * PolyLoader's stand-in for Fabric Loader's default language adapter, which {@code LanguageAdapter.getDefault()}
 * returns. A value is a class name ({@code a.Main}, created with its no-argument constructor), a static field
 * ({@code a.Main::INSTANCE}), or a static method turned into the requested functional interface
 * ({@code a.Main::init}); classes are loaded with the game class loader, as Fabric loads them with its target
 * class loader. Instance methods are not supported.
 */
public final class DefaultLanguageAdapter implements LanguageAdapter {

    /** The instance {@code LanguageAdapter.getDefault()} returns. */
    public static final DefaultLanguageAdapter INSTANCE = new DefaultLanguageAdapter();

    private DefaultLanguageAdapter() {}

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        String[] parts = value.split("::");
        if (parts.length >= 3) {
            throw new LanguageAdapterException("Invalid handle format: " + value);
        }
        Class<?> owner;
        try {
            owner = Class.forName(
                    parts[0],
                    true,
                    FabricLoaderImpl.INSTANCE.polyLoaderRuntime().gameClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            throw new LanguageAdapterException(e);
        }
        if (parts.length == 1) {
            if (!type.isAssignableFrom(owner)) {
                throw new LanguageAdapterException(
                        "Class " + owner.getName() + " cannot be cast to " + type.getName() + "!");
            }
            try {
                return type.cast(owner.getDeclaredConstructor().newInstance());
            } catch (ReflectiveOperationException e) {
                throw new LanguageAdapterException(e);
            }
        }
        String member = parts[1];
        List<Method> methods = new ArrayList<>();
        for (Method method : owner.getDeclaredMethods()) {
            if (method.getName().equals(member)) {
                methods.add(method);
            }
        }
        try {
            Field field = owner.getDeclaredField(member);
            if (!methods.isEmpty()) {
                throw new LanguageAdapterException("Ambiguous " + value + " - refers to both field and method!");
            }
            if (!Modifier.isStatic(field.getModifiers())) {
                throw new LanguageAdapterException("Field " + value + " must be static!");
            }
            field.setAccessible(true);
            Object instance = field.get(null);
            if (!type.isInstance(instance)) {
                throw new LanguageAdapterException("Field " + value + " cannot be cast to " + type.getName() + "!");
            }
            return type.cast(instance);
        } catch (NoSuchFieldException e) {
            // Not a field: a method.
        } catch (IllegalAccessException e) {
            throw new LanguageAdapterException("Field " + value + " cannot be accessed!", e);
        }
        if (!type.isInterface()) {
            throw new LanguageAdapterException(
                    "Cannot proxy method " + value + " to non-interface type " + type.getName() + "!");
        }
        if (methods.size() != 1) {
            throw new LanguageAdapterException(
                    methods.isEmpty()
                            ? "Could not find " + value + "!"
                            : "Found multiple method entries of name " + value + "!");
        }
        Method method = methods.getFirst();
        if (!Modifier.isStatic(method.getModifiers())) {
            throw new LanguageAdapterException("PolyLoader supports static methods only: " + value);
        }
        try {
            method.setAccessible(true);
            MethodHandle handle = MethodHandles.lookup().unreflect(method);
            return MethodHandleProxies.asInterfaceInstance(type, handle);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new LanguageAdapterException(e);
        }
    }
}
