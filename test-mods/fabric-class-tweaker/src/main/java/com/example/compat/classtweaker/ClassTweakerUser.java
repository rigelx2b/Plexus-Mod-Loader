package com.example.compat.classtweaker;

import java.lang.reflect.Modifier;
import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Mth;
import net.minecraft.util.datafix.fixes.OptionsAmbientOcclusionFix;

/**
 * Reads a private field and calls a private method of Minecraft (in every supported version). Both only work when the mod's class
 * tweaker was applied; without it the JVM throws {@link IllegalAccessError}.
 */
public final class ClassTweakerUser implements ModInitializer {

    @Override
    public void onInitialize() {
        float[] table = Mth.SIN;
        String answer = OptionsAmbientOcclusionFix.updateValue("2");
        boolean isFinal;
        try {
            isFinal = Modifier.isFinal(Mth.class.getDeclaredField("SIN").getModifiers());
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException("Mth.SIN is missing", e);
        }
        System.out.println("[fabric_class_tweaker] Mth.SIN has " + table.length + " entries, private method answers "
                + answer + ", SIN final: " + isFinal);
    }
}
