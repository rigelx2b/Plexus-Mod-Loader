package dev.plexusmodloader.runtime.system;

import dev.plexusmodloader.api.runtime.GameSide;
import dev.plexusmodloader.api.system.brand.GameBrandExtension;
import dev.plexusmodloader.api.system.brand.GameBrandSystem;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** The systems Plexus Mod Loader defines. New systems are added here together with their default provider. */
public final class BuiltInSystems {

    private static final Pattern BRAND = Pattern.compile("[\\x21-\\x7e](?:[\\x20-\\x7e]{0,62}[\\x21-\\x7e])?");
    private static final String BRAND_RULE =
            "expected 1-64 printable ASCII characters without leading or trailing " + "spaces";

    private BuiltInSystems() {}

    /** All built-in system definitions. */
    public static List<SystemDefinition<?>> definitions() {
        return List.of(gameBrand());
    }

    static SystemDefinition<GameBrandSystem> gameBrand() {
        return new SystemDefinition<>(
                GameBrandSystem.ID,
                "Game Brand",
                GameBrandSystem.class,
                true,
                new PlexusGameBrandProvider(),
                BuiltInSystems::validateBrand,
                List.of(SystemPointDefinition.extendable(
                        GameBrandSystem.POINT,
                        GameBrandSystem.class,
                        BuiltInSystems::validateBrand,
                        GameBrandExtension.class,
                        BuiltInSystems::composeBrand)),
                List.of());
    }

    private static Optional<String> validateBrand(GameBrandSystem system) {
        for (GameSide side : GameSide.values()) {
            String brand = system.brand(side);
            if (!validBrand(brand)) {
                return Optional.of("brand(" + side + ") returned " + quoted(brand) + "; " + BRAND_RULE);
            }
        }
        return Optional.empty();
    }

    /** The active brand, then each enabled extension in order; a broken extension is skipped and disabled. */
    static GameBrandSystem composeBrand(GameBrandSystem active, List<ExtensionSlot<GameBrandExtension>> extensions) {
        return side -> {
            String brand = active.brand(side);
            for (ExtensionSlot<GameBrandExtension> slot : extensions) {
                if (!slot.enabled()) {
                    continue;
                }
                String next;
                try {
                    next = slot.extension().brand(side, brand);
                } catch (RuntimeException | LinkageError e) {
                    slot.disable("threw " + e + " for " + side, e);
                    continue;
                }
                if (!validBrand(next)) {
                    slot.disable("returned " + quoted(next) + " for " + side + "; " + BRAND_RULE, null);
                    continue;
                }
                brand = next;
            }
            return brand;
        };
    }

    private static boolean validBrand(String brand) {
        return brand != null && BRAND.matcher(brand).matches();
    }

    private static String quoted(String value) {
        return value == null ? "null" : "'" + value + "'";
    }
}
