package dev.polyloader.devtools.gradle.mod;

import java.nio.file.Path;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * {@code ./gradlew newPolyMod -PmodId=ruby_tools [-PmodName="Ruby Tools"] [-PmodPackage=io.github.you.rubytools]
 * [-PmodDir=../ruby-tools]}: creates a ready-to-build mod project with {@link ModProjectScaffolder}.
 */
@DisableCachingByDefault(because = "Creates a project outside the build")
public abstract class NewPolyModTask extends DefaultTask {

    @Input
    @Optional
    public abstract Property<String> getModId();

    /** Display name; defaults to the mod ID in title case. */
    @Input
    @Optional
    public abstract Property<String> getModName();

    /** Java package; defaults to {@code com.example.<mod ID without _>}. */
    @Input
    @Optional
    public abstract Property<String> getModPackage();

    /** Where to create the project; defaults to a folder next to the PolyLoader repository. */
    @Input
    @Optional
    public abstract Property<String> getModDirectory();

    @Internal
    public abstract DirectoryProperty getTemplateDirectory();

    @Internal
    public abstract DirectoryProperty getRepositoryRoot();

    @TaskAction
    public void create() {
        if (!getModId().isPresent()) {
            throw new GradleException("Usage: ./gradlew newPolyMod -PmodId=<mod_id> [-PmodName=\"<Name>\"]"
                    + " [-PmodPackage=<java.package>] [-PmodDir=<folder>]");
        }
        String modId = getModId().get();
        ModProjectScaffolder.ModNames names;
        try {
            names = new ModProjectScaffolder.ModNames(
                    modId,
                    getModName().getOrElse(titleCase(modId)),
                    getModPackage().getOrElse("com.example." + modId.replace("_", "")));
        } catch (IllegalArgumentException e) {
            throw new GradleException(e.getMessage(), e);
        }
        Path root = getRepositoryRoot().get().getAsFile().toPath();
        Path target = getModDirectory().isPresent()
                ? root.resolve(getModDirectory().get()).normalize()
                : root.resolveSibling(names.projectName()).normalize();
        List<Path> created;
        try {
            created = ModProjectScaffolder.scaffold(getTemplateDirectory().get().getAsFile().toPath(), target, names);
        } catch (IllegalArgumentException e) {
            throw new GradleException(e.getMessage(), e);
        }
        getLogger()
                .lifecycle(
                        """
                        Created the mod {} ("{}", {} files) in {}
                          entry point: {}.{}
                        Next (the first time, publish PolyLoader locally in this repository:
                        ./gradlew publishToMavenLocal and ./gradlew -p build-logic publishToMavenLocal):
                          cd {}
                          ./gradlew build        compiles, checks poly.mod.json and the resources
                          ./gradlew runClient    starts the game with the mod""",
                        names.modId(),
                        names.modName(),
                        created.size(),
                        target,
                        names.javaPackage(),
                        names.className(),
                        target);
    }

    private static String titleCase(String modId) {
        StringBuilder name = new StringBuilder();
        for (String part : modId.split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return name.toString();
    }
}
