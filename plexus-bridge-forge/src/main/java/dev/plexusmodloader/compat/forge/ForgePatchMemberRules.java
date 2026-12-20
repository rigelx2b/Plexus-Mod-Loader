package dev.plexusmodloader.compat.forge;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.compat.bridge.ForgePatchMembers;
import dev.plexusmodloader.internal.transform.MethodTarget;
import dev.plexusmodloader.internal.transform.RedirectCall;
import dev.plexusmodloader.internal.transform.TransformFailurePolicy;
import dev.plexusmodloader.internal.transform.TransformRuleDefinition;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Forge on NeoForge (ADR-0051 decision 50): the transform rules that rewrite, in the Forge mods' own classes, each call
 * of a member of {@link ForgePatchMembers#MEMBERS} to its hook in the game layer, which calls NeoForge's member of the
 * same effect. One rule per method that calls a member ({@link ForgePatchMembers#callSites}); it replaces every such
 * call in the method with a three-byte {@code invokestatic} of the same stack effect, so no stack map frame changes,
 * and every method reference to the member in a lambda with a handle of the hook (ADR-0051 141). Rules on one method
 * come one after another, in the order of the table.
 *
 * <p>Thread: stateless.
 */
final class ForgePatchMemberRules {

    private static final Set<GameSide> BOTH = Set.of(GameSide.CLIENT, GameSide.DEDICATED_SERVER);

    private ForgePatchMemberRules() {}

    /** The call sites in {@code forgeModJars}, in the order of the jars. */
    static List<ForgePatchMembers.CallSite> callSites(List<Path> forgeModJars) {
        List<ForgePatchMembers.CallSite> sites = new ArrayList<>();
        for (Path jar : forgeModJars) {
            try {
                sites.addAll(ForgePatchMembers.callSites(jar));
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to read the Forge mod " + jar, e);
            }
        }
        return List.copyOf(sites);
    }

    /** The rules for {@code sites} on {@code gameVersion}, with hooks in {@code gameLayerPackage}'s hook class. */
    static List<TransformRuleDefinition> rules(
            String gameVersion, String gameLayerPackage, List<ForgePatchMembers.CallSite> sites) {
        List<TransformRuleDefinition> rules = new ArrayList<>();
        // The planner combines rules on one method only in a declared order: each comes after the method's last one.
        Map<MethodTarget, String> lastOnMethod = new HashMap<>();
        for (ForgePatchMembers.CallSite site : sites) {
            ForgePatchMembers.Member member = site.member();
            MethodTarget target = new MethodTarget(site.className(), site.methodName(), site.methodDescriptor());
            String id = "plexus:forge_patch_member/" + (rules.size() + 1) + "/" + idPart(member.name());
            String earlier = lastOnMethod.put(target, id);
            // Planning reads the jar. Late redirects see the descriptor FML gave the enclosing method (ADR-0051 141).
            String renamed = ForgeFluidRenames.methodDescriptor(target.descriptor());
            rules.add(new TransformRuleDefinition(
                    id,
                    "plexus",
                    gameVersion,
                    BOTH,
                    target,
                    new RedirectCall(
                            new MethodTarget(member.owner(), member.name(), member.descriptor()),
                            RedirectCall.ALL,
                            gameLayerPackage + "/" + ForgePatchMembers.HOOKS,
                            member.hook(),
                            true,
                            renamed.equals(target.descriptor()) ? Optional.empty() : Optional.of(renamed)),
                    TransformFailurePolicy.DISABLE_RULE,
                    earlier == null ? List.of() : List.of(earlier)));
        }
        return List.copyOf(rules);
    }

    /** {@code name} in the characters a rule ID's path allows. */
    private static String idPart(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
    }
}
