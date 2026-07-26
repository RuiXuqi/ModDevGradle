package net.neoforged.moddevgradle.mcpforge.internal;

import org.gradle.api.Project;
import org.gradle.api.artifacts.ModuleDependency;

/** Registers and configures Cleanroom's userdev-specific dependency metadata. */
final class CleanroomUserdevSupport {
    private CleanroomUserdevSupport() {}

    /**
     * Resolves the userdev/installer jars as plain (permanently cached) artifacts and registers
     * {@link CleanroomMetadataTransform} with their parsed metadata as rule parameters.
     * Must run after the Cleanroom repository has been added.
     */
    static void configureMetadata(
            Project project,
            NativePlatform platform,
            ResolvedMcpPlatform.LoaderArtifacts artifacts,
            int expectedUserdevSpec) {
        var userdevConfigJson = MetadataBootstrap.readArtifactEntry(
                project, artifacts.userdevArtifactNotation(), "config.json");
        var installerVersionJson = MetadataBootstrap.readArtifactEntry(
                project, artifacts.installerArtifactNotation(), "version.json");

        var userdev = CleanroomMetadata.parseUserdev(userdevConfigJson);
        if (userdev.spec() != expectedUserdevSpec) {
            throw new IllegalStateException("Cleanroom userdev spec " + userdev.spec()
                    + " does not match the resolved platform profile spec " + expectedUserdevSpec);
        }
        var installer = CleanroomMetadata.parseInstaller(installerVersionJson);
        if (installer.libraries().isEmpty()) {
            throw new IllegalStateException("Cleanroom installer contains no libraries: "
                    + artifacts.installerArtifactNotation());
        }

        project.getDependencies().getComponents().withModule(
                "com.cleanroommc:cleanroom",
                CleanroomMetadataTransform.class,
                configuration -> configuration.params(
                        platform.operatingSystem().name(),
                        platform.architecture().name(),
                        userdevConfigJson,
                        installerVersionJson));
        var mcp = CleanroomMetadata.artifact(userdev.mcp());
        var mcpConfigJson = MetadataBootstrap.readArtifactEntry(project, userdev.mcp(), "config.json");
        project.getDependencies().getComponents().withModule(
                mcp.group() + ":" + mcp.name(),
                McpMetadataTransform.class,
                configuration -> configuration.params(mcp.version(), mcpConfigJson));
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
