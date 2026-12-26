package dev.plexusmodloader.tools.apireference;

import java.util.stream.Collectors;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;

/**
 * Names of public API elements that stay the same across releases, for {@link ApiSinceMain}: a type by its binary name,
 * a member by its type, name and erased parameter types. Releases before the rename to Plexus Mod Loader used the
 * packages {@code dev.polyloader} and {@code dev.polymodloader}; their names are read as {@code dev.plexusmodloader}.
 * This reads released history only, so it stays when the loader drops the former names (ADR-0036).
 */
final class ApiKeys {

    private static final String[] OLD_PREFIXES = {"dev.polyloader.", "dev.polymodloader."};
    private static final String PREFIX = "dev.plexusmodloader.";

    private ApiKeys() {}

    /** {@code dev.plexusmodloader.api.content.item.ItemDefinition$Builder}. */
    static String type(Elements elements, TypeElement type) {
        return normalize(elements.getBinaryName(type).toString());
    }

    /**
     * {@code <type>#<name>(<erased parameter types>)} for a constructor ({@code <init>}) or method, {@code
     * <type>#<name>} for a field or enum constant.
     */
    static String member(Elements elements, Types types, TypeElement owner, Element member) {
        String type = type(elements, owner);
        if (member instanceof ExecutableElement executable) {
            String name = executable.getKind() == ElementKind.CONSTRUCTOR
                    ? "<init>"
                    : executable.getSimpleName().toString();
            String parameters = executable.getParameters().stream()
                    .map(parameter -> normalize(types.erasure(parameter.asType()).toString()))
                    .collect(Collectors.joining(","));
            return type + "#" + name + "(" + parameters + ")";
        }
        return type + "#" + member.getSimpleName();
    }

    static String normalize(String name) {
        String normalized = name;
        for (String oldPrefix : OLD_PREFIXES) {
            normalized = normalized.replace(oldPrefix, PREFIX);
        }
        // The one API type whose simple name changed with the rename.
        return normalized.replace(PREFIX + "api.system.PolySystem", PREFIX + "api.system.PlexusSystem");
    }
}
