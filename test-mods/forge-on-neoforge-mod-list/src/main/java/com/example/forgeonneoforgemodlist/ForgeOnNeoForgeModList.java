package com.example.forgeonneoforgemodlist;

import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoader;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.ModLoadingStage;
import net.minecraftforge.fml.ModLoadingWarning;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;

/**
 * Forge on NeoForge: a Forge mod that reads Forge's {@code ModList} and {@code ModLoadingContext} as Forge mods do, in
 * its constructor and when it gets {@code FMLCommonSetupEvent}. Its peer mod ({@code forge_on_neoforge_mod_list_peer})
 * checks for this one the same way, so that whichever FML constructs first sees the other. It also reads Forge's
 * records of the mod files (ADR-0051 38), as Iceberg, Simple Voice Chat and Physics Mod do: its own and its peer's
 * file through {@code ModList} and Forge's loading mod list, its dependencies, a resource of its jar, and Forge's scan
 * data, and a file Forge on NeoForge does not have ({@code forge}).
 */
@Mod(ForgeOnNeoForgeModList.MOD_ID)
public final class ForgeOnNeoForgeModList {

    static final String MOD_ID = "forge_on_neoforge_mod_list";
    static final String PEER = "forge_on_neoforge_mod_list_peer";
    static final String NEOFORGE_MOD = "neoforge_gametest_harness";

    private static final String WARNING = "forge_on_neoforge_mod_list.warning";

    /** The values NeoForge's loading issues hold for {@link #WARNING}, from the third (Forge's {@code {2}}) on. */
    private static List<?> neoForgeWarnings() {
        try {
            Class<?> loader = Class.forName("net.neoforged.fml.ModLoader");
            for (Object issue : (List<?>) loader.getMethod("getLoadingIssues").invoke(null)) {
                Class<?> type = issue.getClass();
                if (WARNING.equals(type.getMethod("translationKey").invoke(issue))) {
                    List<?> values = (List<?>) type.getMethod("translationArgs").invoke(issue);
                    return values.subList(2, values.size());
                }
            }
            return List.of();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // Forge marks ModLoadingContext.get() for removal; Forge mods still call it.
    @SuppressWarnings("removal")
    public ForgeOnNeoForgeModList(FMLJavaModLoadingContext context) {
        Optional<? extends ModContainer> self = ModList.getModContainerById(MOD_ID);
        IModInfo info = self.map(ModContainer::getModInfo).orElse(null);
        System.out.println("[" + MOD_ID + "] ModList.isLoaded(" + PEER + ") = " + ModList.isLoaded(PEER)
                + ", ModList.isLoaded(" + NEOFORGE_MOD + ") = " + ModList.isLoaded(NEOFORGE_MOD) + ", ModList.size() = "
                + ModList.size());
        System.out.println("[" + MOD_ID + "] ModList.getModContainerById(" + MOD_ID + "): "
                + (info == null
                        ? "absent"
                        : info.getModId() + " " + info.getVersion() + " \"" + info.getDisplayName() + "\""));
        // ADR-0051 38: Forge's records of the mod files, as Forge's parser read them.
        IModFileInfo file = ModList.getModFileById(MOD_ID);
        IModFileInfo peer = ModList.getModFileById(PEER);
        System.out.println("[" + MOD_ID + "] ModList.getModFileById: own file "
                + file.getFile().getFileName()
                + " version " + file.versionString() + ", same as LoadingModList's: "
                + (LoadingModList.getModFileById(MOD_ID) == file) + ", peer's mods "
                + peer.getMods().stream().map(IModInfo::getModId).toList() + ", forge: "
                + ModList.getModFileById("forge"));
        System.out.println("[" + MOD_ID + "] own file has mods.toml: "
                + Files.exists(file.getFile().findResource("META-INF", "mods.toml")) + ", container's dependencies: "
                + (info == null
                        ? "absent"
                        : info.getDependencies().stream()
                                .map(dependency -> dependency.getModId() + (dependency.isMandatory() ? "!" : ""))
                                .sorted()
                                .toList()));
        ModLoadingContext loading = ModLoadingContext.get();
        System.out.println("[" + MOD_ID + "] ModLoadingContext.get() in the constructor: active namespace "
                + loading.getActiveNamespace() + ", container "
                + loading.getContainer().getModId());
        FMLCommonSetupEvent.getBus(context.getModBusGroup()).addListener(event -> {
            // ADR-0051 M2: a loading warning and the mod's own properties.
            ModLoader.addWarning(new ModLoadingWarning(info, ModLoadingStage.VALIDATE, WARNING, "first value"));
            System.out.println("[" + MOD_ID + "] NeoForge's loading issues with the warning: " + neoForgeWarnings()
                    + ", properties: " + info.getModProperties());
            System.out.println("[" + MOD_ID + "] ModLoadingContext.get() in common setup: " + "active namespace "
                    + ModLoadingContext.get().getActiveNamespace());
            // ADR-0051 24: the mod infos of the Forge mods' containers, sorted for a stable line.
            System.out.println("[" + MOD_ID + "] ModList.getMods() in common setup: "
                    + ModList.getMods().stream()
                            .map(IModInfo::getModId)
                            .sorted()
                            .toList());
            // ADR-0051 75: the files Forge's own launch lists, which mods look their dependencies up in.
            System.out.println("[" + MOD_ID + "] ModList.getModFileById(minecraft) = "
                    + ModList.getModFileById("minecraft").versionString()
                    + ", ModList.getModFileById(forge) has a version: "
                    + ModList.getModFileById("forge").versionString().matches("\\d+\\.\\d+\\.\\d+"));
            // ADR-0051 38: Forge's scan of the mod files; this mod's class carries Forge's @Mod.
            System.out.println("[" + MOD_ID + "] ModList.getAllScanData() in common setup: "
                    + ModList.getAllScanData().size() + " file(s), this mod's @Mod found: "
                    + ModList.getAllScanData().stream()
                            .flatMap(scan -> scan.getAnnotations().stream())
                            .anyMatch(annotation -> annotation
                                            .annotationType()
                                            .getDescriptor()
                                            .equals("Lnet/minecraftforge/fml/common/Mod;")
                                    && annotation
                                            .clazz()
                                            .getClassName()
                                            .equals(ForgeOnNeoForgeModList.class.getName())));
        });
    }
}
