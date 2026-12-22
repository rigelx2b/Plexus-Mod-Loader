package dev.plexusmodloader.compat.forge.fml;

import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.ModLoadingWarning;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * Forge on NeoForge (ADR-0051 M2): a warning a Forge mod adds with Forge's {@code ModLoader.addWarning}, as a warning of
 * NeoForge's loading issues, which NeoForge lists on its own screen once the game has loaded. Called by Forge's class as
 * {@code ForgeLoadingWarningPatch} changes it.
 *
 * <p>Forge translates the message key with the mod, the loading stage and then the warning's own values, so {@code {2}}
 * is the first of those; NeoForge starts with the issue's own. The issue is therefore given all of Forge's.
 *
 * <p>Thread: any, as NeoForge's {@code ModLoader.addLoadingIssue}.
 */
public final class ForgeLoadingWarnings {

    private ForgeLoadingWarnings() {}

    /** Adds {@code warning} to NeoForge's loading issues, with the mod it names when NeoForge's list has it. */
    public static void added(ModLoadingWarning warning) {
        IModInfo mod = warning.modInfo() == null
                ? null
                : ModList.get()
                        .getModContainerById(warning.modInfo().getModId())
                        .map(ModContainer::getModInfo)
                        .orElse(null);
        List<Object> values = new ArrayList<>();
        values.add(mod == null ? "" : mod);
        values.add(String.valueOf(warning.warningStage()));
        values.addAll(warning.context());
        ModLoadingIssue issue = ModLoadingIssue.warning(warning.i18nMessage(), values.toArray());
        ModLoader.addLoadingIssue(mod == null ? issue : issue.withAffectedMod(mod));
    }
}
