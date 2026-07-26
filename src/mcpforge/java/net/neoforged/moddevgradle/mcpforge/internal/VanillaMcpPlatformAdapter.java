package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import net.neoforged.moddevgradle.internal.RunClasspathProfile;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.jetbrains.annotations.Nullable;

final class VanillaMcpPlatformAdapter implements McpPlatformAdapter {
    VanillaMcpPlatformAdapter() {}

    @Override
    public ResolvedMcpPlatform resolve(String version, @Nullable String mcpMappings) {
        var versionCapabilities = VersionCapabilitiesInternal.ofMinecraftVersion(version);
        return new ResolvedMcpPlatform(
                ResolvedMcpPlatform.Kind.VANILLA_MCP,
                versionCapabilities.minecraftVersion(),
                null,
                new ResolvedMcpPlatform.VanillaArtifacts(
                        "de.oceanlabs.mcp:mcp_config:" + version,
                        "de.oceanlabs.mcp:mcp_config:" + version + "@zip"),
                new ResolvedMcpPlatform.StandardNeoFormRuntime(),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(
                        versionCapabilities.javaVersion(), versionCapabilities.javaVersion(), 0),
                RunClasspathProfile.modFolders(),
                "1.12.2".equals(versionCapabilities.minecraftVersion())
                        ? ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION
                        : ResolvedMcpPlatform.NativeProfile.VANILLA_EXTRACTION,
                ResolvedMcpPlatform.UserdevProfile.standard(),
                new ResolvedMcpPlatform.StandardRunProfile(),
                ResolvedMcpPlatform.PlatformBehavior.standard(
                        ResolvedMcpPlatform.DependencyCoremodDiscovery.NONE),
                new ResolvedMcpPlatform.CompatibilityProfile(mcpMappings != null, false),
                repositories(versionCapabilities, mcpMappings),
                mcpMappings);
    }

    private static List<ResolvedMcpPlatform.RequiredRepository> repositories(
            VersionCapabilitiesInternal versionCapabilities,
            @Nullable String mcpMappings) {
        if (mcpMappings == null) {
            return "1.12.2".equals(versionCapabilities.minecraftVersion())
                    ? List.of(
                            ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                            ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                            ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE)
                    : List.of(ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES);
        }
        return "1.12.2".equals(versionCapabilities.minecraftVersion())
                ? List.of(
                        ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE,
                        ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                        ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE)
                : List.of(
                        ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE);
    }
}
