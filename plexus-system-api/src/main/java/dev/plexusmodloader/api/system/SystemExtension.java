package dev.plexusmodloader.api.system;

import dev.plexusmodloader.api.stability.ApiStability;
import dev.plexusmodloader.api.stability.StabilityLevel;

/**
 * Marker for the extension contract of one system point (ADR-0056). Extending keeps the active implementation and
 * adds behaviour around it, so any number of mods may extend the same point. Replacing a point
 * ({@code replacesSystems}) swaps the implementation and allows only one winner.
 *
 * <p>A mod declares an extension in {@code plexus.mod.json} under {@code extendsSystems} and requests the capability
 * {@code system.provider.extend}:
 *
 * <pre>{@code
 * "capabilities": ["system.provider.extend"],
 * "extendsSystems": [
 *   { "system": "plexus:game_brand", "point": "brand", "extension": "com.example.BrandSuffix",
 *     "after": ["other_mod"] }
 * ]
 * }</pre>
 *
 * <p>The extension class implements the point's extension contract (for {@code plexus:game_brand}, {@link
 * dev.plexusmodloader.api.system.brand.GameBrandExtension}) and has a public no-argument constructor.
 *
 * <ul>
 *   <li><b>Timing:</b> Plexus Mod Loader creates every extension once on the main thread, right after the active
 *       implementation of its point and before any mod entrypoint runs.
 *   <li><b>Order:</b> fixed before start. {@code before} and {@code after} name mod IDs; the remaining order follows
 *       mod dependencies, then mod ID. Names of mods that do not extend the same point are ignored. A cycle stops the
 *       launch ({@code PLEXUS-SYSTEM-009}).
 *   <li><b>Belongs to the system:</b> the registry calls the extensions around whichever implementation is active, so
 *       a replacement cannot drop extensions that other mods added.
 *   <li><b>Failure:</b> an extension that cannot be created stops the launch ({@code PLEXUS-SYSTEM-010}). One that
 *       throws or breaks its contract while the game runs is disabled and logged once ({@code PLEXUS-SYSTEM-011}),
 *       and the system goes on without it.
 *   <li><b>Threading:</b> stated by each point's extension contract.
 * </ul>
 */
@ApiStability(StabilityLevel.PREVIEW)
public interface SystemExtension {}
