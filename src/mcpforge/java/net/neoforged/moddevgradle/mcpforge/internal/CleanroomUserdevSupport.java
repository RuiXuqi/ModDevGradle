package net.neoforged.moddevgradle.mcpforge.internal;

import org.gradle.api.Project;
import org.gradle.api.artifacts.ModuleDependency;

/** Registers and configures Cleanroom's userdev-specific dependency metadata. */
final class CleanroomUserdevSupport {
    private CleanroomUserdevSupport() {}

    static void configureMetadata(Project project, NativePlatform platform, int expectedUserdevSpec) {
        project.getDependencies().getComponents().withModule(
                "com.cleanroommc:cleanroom",
                CleanroomMetadataTransform.class,
                configuration -> configuration.params(
                        platform.operatingSystem().name(),
                        platform.architecture().name(),
                        expectedUserdevSpec));
        for (var moduleName : CleanroomLwjglMetadataRule.MODULE_NAMES) {
            project.getDependencies().getComponents().withModule(
                    "org.lwjgl:" + moduleName,
                    CleanroomLwjglMetadataRule.class,
                    configuration -> configuration.params(platform.classifier()));
        }
        for (var module : CleanroomNativeMetadataRule.MODULES) {
            project.getDependencies().getComponents().withModule(
                    module,
                    CleanroomNativeMetadataRule.class);
        }
    }

    static void configureLoaderDependency(ModuleDependency dependency) {
        CleanroomRuntimeLibrarySelector.excludeObsoleteTransitives(dependency);
    }
}
