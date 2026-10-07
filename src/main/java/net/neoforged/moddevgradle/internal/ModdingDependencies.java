package net.neoforged.moddevgradle.internal;

import java.util.List;
import java.util.Map;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.gradle.api.artifacts.ModuleDependency;
import org.jetbrains.annotations.Nullable;

/**
 * @param additionalGameLibraries Dependencies that have to be added next to {@link #gameLibrariesDependency()} in
 *                                every configuration that provides the game's libraries.
 * @param gameLibraryExclusions   Modules that have to be excluded from every dependency of those configurations, so
 *                                that {@link #additionalGameLibraries()} can replace them.
 */
public record ModdingDependencies(
        @Nullable ModuleDependency neoForgeDependency,
        @Nullable String neoForgeDependencyNotation,
        @Nullable ModuleDependency neoFormDependency,
        @Nullable String neoFormDependencyNotation,
        ModuleDependency gameLibrariesDependency,
        @Nullable ModuleDependency modulePathDependency,
        @Nullable ModuleDependency runTypesConfigDependency,
        @Nullable ModuleDependency testFixturesDependency,
        List<ModuleDependency> additionalGameLibraries,
        List<ModuleExclusion> gameLibraryExclusions) {
    /**
     * @param group  Group of the excluded module.
     * @param module Name of the excluded module.
     */
    public record ModuleExclusion(String group, String module) {}

    public static ModdingDependencies create(ModuleDependency neoForge,
            String neoForgeNotation,
            @Nullable ModuleDependency neoForm,
            @Nullable String neoFormNotation,
            VersionCapabilitiesInternal versionCapabilities) {
        return create(neoForge, neoForgeNotation, neoForm, neoFormNotation, versionCapabilities, List.of(), List.of());
    }

    public static ModdingDependencies create(ModuleDependency neoForge,
            String neoForgeNotation,
            @Nullable ModuleDependency neoForm,
            @Nullable String neoFormNotation,
            VersionCapabilitiesInternal versionCapabilities,
            List<ModuleDependency> additionalGameLibraries,
            List<ModuleExclusion> gameLibraryExclusions) {
        var runTypesDataDependency = neoForge.copy()
                .capabilities(caps -> caps.requireCapability("net.neoforged:neoforge-moddev-config"));
        var modulePathDependency = neoForge.copy()
                .capabilities(caps -> caps.requireCapability("net.neoforged:neoforge-moddev-module-path"))
                // TODO: this is ugly; maybe make the configuration transitive in neoforge, or fix the SJH dep.
                .exclude(Map.of("group", "org.jetbrains", "module", "annotations"));
        var librariesDependency = neoForge.copy()
                .capabilities(c -> c.requireCapability("net.neoforged:neoforge-dependencies"));

        ModuleDependency testFixturesDependency = null;
        if (versionCapabilities.testFixtures()) {
            testFixturesDependency = neoForge.copy()
                    .capabilities(caps -> caps.requireCapability("net.neoforged:neoforge-moddev-test-fixtures"));
        }

        return new ModdingDependencies(
                neoForge,
                neoForgeNotation,
                neoForm,
                neoFormNotation,
                librariesDependency,
                modulePathDependency,
                runTypesDataDependency,
                testFixturesDependency,
                additionalGameLibraries,
                gameLibraryExclusions);
    }

    public static ModdingDependencies createVanillaOnly(ModuleDependency neoForm, String neoFormNotation) {
        return createVanillaOnly(neoForm, neoFormNotation, List.of(), List.of());
    }

    public static ModdingDependencies createVanillaOnly(ModuleDependency neoForm,
            String neoFormNotation,
            List<ModuleDependency> additionalGameLibraries,
            List<ModuleExclusion> gameLibraryExclusions) {
        var librariesDependency = neoForm.copy()
                .capabilities(c -> c.requireCapability("net.neoforged:neoform-dependencies"));

        return new ModdingDependencies(
                null,
                null,
                neoForm,
                neoFormNotation,
                librariesDependency,
                null,
                null,
                null,
                additionalGameLibraries,
                gameLibraryExclusions);
    }
}
