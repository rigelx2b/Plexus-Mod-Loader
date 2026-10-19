package dev.voidmodloader.runtime.metadata;

/**
 * One entry of {@code replacesSystems} in {@code void.mod.json}.
 *
 * @param systemId ID of the system to replace, e.g. {@code vml:game_brand}
 * @param providerClass fully qualified class implementing {@code SystemProvider}
 * @param override true when this mod intentionally overrides a replacement from a mod it depends on
 */
public record SystemReplacementDeclaration(String systemId, String providerClass, boolean override) {}
