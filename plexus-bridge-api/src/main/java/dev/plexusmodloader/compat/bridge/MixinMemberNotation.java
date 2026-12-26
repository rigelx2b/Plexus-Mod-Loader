package dev.plexusmodloader.compat.bridge;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * The two ways Mixin's {@code MemberInfo} reads a member's owner (ADR-0051 86): {@code Lowner;name(arguments)return} and
 * {@code owner.name(arguments)return}, where the owner may be separated by dots or slashes. Mixin drops every white space
 * first. GlitchCore writes the second form.
 *
 * <p>Thread: stateless.
 */
@ApiStability(StabilityLevel.INTERNAL)
public final class MixinMemberNotation {

    private MixinMemberNotation() {}

    /** {@code member} in the form {@code Lowner;name...}, without white space; a member without an owner stays without one. */
    public static String canonical(String member) {
        String text = member.replaceAll("\\s", "");
        // MemberInfo.parse: the last dot of the whole text ends the owner; descriptors hold no dots.
        int dot = text.lastIndexOf('.');
        if (dot <= 0 || text.startsWith("/") || text.contains("{")) {
            return text;
        }
        return "L" + text.substring(0, dot).replace('.', '/') + ";" + text.substring(dot + 1);
    }
}
