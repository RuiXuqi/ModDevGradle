package net.neoforged.moddevgradle.mcpforge.internal;

import org.gradle.api.Project;

/**
 * Registers the component metadata rules that turn the platform's own modules into resolvable Gradle components.
 *
 * <p>Those rules take the platform's config JSONs as rule parameters, so registering them means reading the
 * userdev/installer/mcp_config archives first. Reading them only works once the repositories that host them exist,
 * which is why registration takes the declared {@link McpForgeRepositories} and reads through it. For Cleanroom that
 * ordering is not optional: its metadata lives in the Cleanroom repository, which is not declared by default.
 */
final class PlatformMetadataRules {
    private PlatformMetadataRules() {}

    static void register(Project project, ResolvedMcpPlatform profile, McpForgeRepositories repositories) {
        switch (profile.kind()) {
            case NEOFORGE, FORGE -> {
                var loaderArtifacts = (ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts();
                var platformNotation = loaderArtifacts.platformDependencyNotation();
                var forgeModule = platformNotation.substring(0, platformNotation.lastIndexOf(':'));
                var userdevConfigJson = repositories.readArtifactEntry(
                        loaderArtifacts.userdevArtifactNotation(), "config.json");
                project.getDependencies().getComponents().withModule(
                        forgeModule,
                        LegacyForgeMetadataTransform.class,
                        configuration -> configuration.params(profile.loaderVersion(), userdevConfigJson));
                registerMcpConfigRule(project, repositories, profile.minecraftVersion());
            }
            case VANILLA_MCP -> registerMcpConfigRule(project, repositories, profile.minecraftVersion());
            case CLEANROOM -> registerCleanroomRules(
                    project,
                    repositories,
                    NativePlatform.current(),
                    (ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts(),
                    profile.userdevProfile().specificationVersion());
        }
    }

    private static void registerMcpConfigRule(
            Project project,
            McpForgeRepositories repositories,
            String mcpConfigVersion) {
        var configJson = repositories.readArtifactEntry(
                "de.oceanlabs.mcp:mcp_config:" + mcpConfigVersion + "@zip", "config.json");
        project.getDependencies().getComponents().withModule(
                "de.oceanlabs.mcp:mcp_config",
                McpMetadataTransform.class,
                configuration -> configuration.params(mcpConfigVersion, configJson));
    }

    /**
     * Registers Cleanroom's own metadata rules: the userdev/installer metadata that describes its runtime libraries
     * and natives, the mcp_config version it is built against, and the LWJGL modules it replaces.
     */
    private static void registerCleanroomRules(
            Project project,
            McpForgeRepositories repositories,
            NativePlatform platform,
            ResolvedMcpPlatform.LoaderArtifacts artifacts,
            int expectedUserdevSpec) {
        var userdevConfigJson = repositories.readArtifactEntry(
                artifacts.userdevArtifactNotation(), "config.json");
        var installerVersionJson = repositories.readArtifactEntry(
                artifacts.installerArtifactNotation(), "version.json");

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
        var mcpConfigJson = repositories.readArtifactEntry(userdev.mcp(), "config.json");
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
}
