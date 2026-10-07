package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.jetbrains.annotations.Nullable;

/**
 * Coremods a run must load from dependency {@code FMLCorePlugin} manifests
 * and the project's {@code coreModPluginPath}/{@code coreModClass} properties.
 */
final class Coremods {
    private static final String COREMOD_PROPERTY = "fml.coreMods.load";
    /** Only runtime mod dependencies can contribute a coremod to a run. */
    private static final List<String> RUNTIME_PARENT_CONFIGURATIONS = List.of(
            JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME,
            JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME,
            JavaPlugin.API_CONFIGURATION_NAME);

    private Coremods() {}

    /**
     * The coremod classes that have to be handed to every run of the platform. Empty for platforms that do not load
     * coremods, and limited to the project's own coremod for platforms whose loader discovers dependency coremods.
     */
    static Provider<String> discover(Project project, ResolvedMcpPlatform profile) {
        var projectCoremod = project.getObjects().property(String.class).convention("");
        var discovery = profile.dependencyCoremods();
        if (!discovery.enabled()) {
            return projectCoremod;
        }

        var initialProjectCoremod = projectCoremodClass(project);
        if (initialProjectCoremod != null) {
            projectCoremod.set(initialProjectCoremod);
        }
        project.afterEvaluate(ignored -> {
            var configuredProjectCoremod = projectCoremodClass(project);
            projectCoremod.set(configuredProjectCoremod == null ? "" : configuredProjectCoremod);
        });

        if (discovery == ResolvedMcpPlatform.DependencyCoremodDiscovery.PLATFORM_NATIVE) {
            return projectCoremod;
        }

        return createScanConfiguration(project)
                .getElements()
                .zip(projectCoremod, (elements, configuredProjectCoremod) -> {
                    var files = new LinkedHashSet<File>();
                    elements.forEach(element -> files.add(element.getAsFile()));
                    var coremods = scanCoremodClasses(files);
                    addCoremodClasses(coremods, configuredProjectCoremod);
                    return String.join(",", coremods);
                });
    }

    /**
     * Merges the coremods discovered in dependencies with the ones configured on the run, keeping the configured ones
     * last and dropping the property entirely if no coremod remains.
     */
    static Provider<Map<String, String>> mergeIntoSystemProperties(
            Provider<String> discoveredCoremods,
            Provider<Map<String, String>> configuredSystemProperties) {
        return discoveredCoremods.zip(configuredSystemProperties, (discovered, configured) -> {
            var result = new LinkedHashMap<>(configured);
            var coremods = new LinkedHashSet<String>();
            addCoremodClasses(coremods, discovered);
            addCoremodClasses(coremods, configured.get(COREMOD_PROPERTY));
            if (coremods.isEmpty()) {
                result.remove(COREMOD_PROPERTY);
            } else {
                result.put(COREMOD_PROPERTY, String.join(",", coremods));
            }
            return result;
        });
    }

    /**
     * Creates the raw runtime-mod view the {@code FMLCorePlugin} manifests are read from.
     */
    private static Configuration createScanConfiguration(Project project) {
        var coremodScan = project.getConfigurations().create("mcpCoremodScan", c -> {
            c.setDescription("Runtime mod dependencies scanned for FMLCorePlugin manifests (raw SRG variant, no remapping)");
            c.setCanBeConsumed(false);
            c.setCanBeResolved(true);
            c.getAttributes().attribute(
                    MinecraftMappings.ATTRIBUTE,
                    project.getObjects().named(MinecraftMappings.class, MinecraftMappings.SRG));
        });
        for (var parentName : RUNTIME_PARENT_CONFIGURATIONS) {
            coremodScan.extendsFrom(project.getConfigurations()
                    .getByName(ModDependencyClasspaths.bucketName(parentName)));
        }
        return coremodScan;
    }

    private static @Nullable String projectCoremodClass(Project project) {
        var coreModPluginPath = project.findProperty("coreModPluginPath");
        if (coreModPluginPath != null) {
            var path = coreModPluginPath.toString().trim();
            if (!path.isEmpty()) {
                return path;
            }
        }
        var coreModClass = project.findProperty("coreModClass");
        if (coreModClass == null) {
            return null;
        }
        var value = coreModClass.toString().trim();
        if (value.isEmpty()) {
            return null;
        }
        var modGroup = project.findProperty("modGroup");
        var prefix = modGroup != null && !modGroup.toString().isBlank()
                ? modGroup.toString().trim()
                : project.getGroup().toString();
        if (prefix.isEmpty()) {
            project.getLogger().warn(
                    "coreModClass '{}' declared but neither 'modGroup' nor a project group is set; using as-is",
                    value);
            return value;
        }
        return prefix + "." + value;
    }

    private static Set<String> scanCoremodClasses(Set<File> files) {
        var coremodClasses = new TreeSet<String>();
        var seen = new HashSet<Path>();
        for (var file : files) {
            if (!seen.add(file.toPath())) {
                continue;
            }
            var coremodClass = CoremodDeclaration.declaredBy(file);
            if (coremodClass != null) {
                coremodClasses.add(coremodClass);
            }
        }
        return coremodClasses;
    }

    private static void addCoremodClasses(Set<String> target, @Nullable String classes) {
        if (classes == null || classes.isBlank()) {
            return;
        }
        for (var coremodClass : classes.split(",")) {
            if (!coremodClass.isBlank()) {
                target.add(coremodClass.trim());
            }
        }
    }
}
