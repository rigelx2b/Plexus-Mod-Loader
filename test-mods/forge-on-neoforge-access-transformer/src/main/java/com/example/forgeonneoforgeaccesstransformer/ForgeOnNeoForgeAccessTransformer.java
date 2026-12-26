package com.example.forgeonneoforgeaccesstransformer;

import java.lang.reflect.Member;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import net.minecraft.DetectedVersion;
import net.minecraft.server.Bootstrap;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge on NeoForge: a Forge mod whose access transformer widens three members of game classes; its constructor reads
 * whether they are public by reflection, so that the same mod also runs without the access transformer.
 */
@Mod(ForgeOnNeoForgeAccessTransformer.MOD_ID)
public final class ForgeOnNeoForgeAccessTransformer {

    static final String MOD_ID = "forge_on_neoforge_access_transformer";

    public ForgeOnNeoForgeAccessTransformer() throws NoSuchFieldException, NoSuchMethodException {
        boolean field = isPublic(Bootstrap.class.getDeclaredField("isBootstrapped"));
        boolean method = isPublic(Bootstrap.class.getDeclaredMethod("wrapStreams"));
        boolean other = Arrays.stream(DetectedVersion.class.getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals("createFromJson"))
                .allMatch(ForgeOnNeoForgeAccessTransformer::isPublic);
        System.out.println("[" + MOD_ID + "] Bootstrap.isBootstrapped public: " + field
                + ", Bootstrap.wrapStreams public: " + method + ", DetectedVersion.createFromJson public: " + other);
    }

    private static boolean isPublic(Member member) {
        return Modifier.isPublic(member.getModifiers());
    }
}
