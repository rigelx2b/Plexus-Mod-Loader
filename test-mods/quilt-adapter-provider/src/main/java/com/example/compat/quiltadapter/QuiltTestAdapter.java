package com.example.compat.quiltadapter;

import org.quiltmc.loader.api.LanguageAdapter;
import org.quiltmc.loader.api.LanguageAdapterException;
import org.quiltmc.loader.api.ModContainer;

/** Creates an entrypoint by calling the static {@code create()} of the named class. */
public final class QuiltTestAdapter implements LanguageAdapter {

    @Override
    public <T> T create(ModContainer mod, String value, Class<T> type) throws LanguageAdapterException {
        try {
            Class<?> owner = Class.forName(value, true, QuiltTestAdapter.class.getClassLoader());
            return type.cast(owner.getMethod("create").invoke(null));
        } catch (ReflectiveOperationException | ClassCastException e) {
            throw new LanguageAdapterException("quilt_test adapter cannot create " + value, e);
        }
    }
}
