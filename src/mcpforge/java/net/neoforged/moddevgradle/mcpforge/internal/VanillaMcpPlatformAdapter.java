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
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(versionCapabilities.javaVersion(), 0),
                RunClasspathProfile.modFolders(),
                versionCapabilities.legacyLwjgl2Natives()
                        ? ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION
                        : ResolvedMcpPlatform.NativeProfile.VANILLA_EXTRACTION,
                ResolvedMcpPlatform.UserdevProfile.standard(),
                null, // There is no loader, so no legacy Forge launch environment either
                ResolvedMcpPlatform.MixinProfile.standard(),
                ResolvedMcpPlatform.DependencyCoremodDiscovery.NONE,
                false,
                false,
                new ResolvedMcpPlatform.CompatibilityProfile(mcpMappings != null, false),
                repositories(versionCapabilities, mcpMappings),
                mcpMappings);
    }

    private static List<ResolvedMcpPlatform.RequiredRepository> repositories(
            VersionCapabilitiesInternal versionCapabilities,
            @Nullable String mcpMappings) {
        if (mcpMappings == null) {
            return versionCapabilities.legacyLwjgl2Natives()
                    ? List.of(
                            ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                            ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                            ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE)
                    : List.of(ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES);
        }
        return versionCapabilities.legacyLwjgl2Natives()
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
