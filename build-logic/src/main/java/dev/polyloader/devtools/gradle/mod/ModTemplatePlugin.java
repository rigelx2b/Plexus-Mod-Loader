package dev.polyloader.devtools.gradle.mod;

import org.gradle.api.Plugin;
import org.gradle.api.Project;

/**
 * Root-project plugin of the PolyLoader repository ({@code poly.mod-template}): registers {@code
 * newPolyMod}, which starts a mod project from {@code templates/poly-mod-template}.
 */
public final class ModTemplatePlugin implements Plugin<Project> {

    @Override
    public void apply(Project project) {
        project.getTasks().register("newPolyMod", NewPolyModTask.class, task -> {
            task.setGroup("poly mod");
            task.setDescription("Creates a new PolyLoader mod project from the template"
                    + " (-PmodId=<mod_id> [-PmodName=<name>] [-PmodPackage=<package>] [-PmodDir=<folder>]).");
            task.getModId().set(project.getProviders().gradleProperty("modId"));
            task.getModName().set(project.getProviders().gradleProperty("modName"));
            task.getModPackage().set(project.getProviders().gradleProperty("modPackage"));
            task.getModDirectory().set(project.getProviders().gradleProperty("modDir"));
            task.getTemplateDirectory().set(project.getLayout().getProjectDirectory().dir("templates/poly-mod-template"));
            task.getRepositoryRoot().set(project.getLayout().getProjectDirectory());
        });
    }
}
