package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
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
                        "de.oceanlabs.mcp:mcp_config:" + version + "@zip"),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(
                        versionCapabilities.javaVersion(), versionCapabilities.javaVersion()),
                ResolvedMcpPlatform.RuntimeLayout.STANDARD,
                ResolvedMcpPlatform.NativeProfile.VANILLA_EXTRACTION,
                new ResolvedMcpPlatform.CompatibilityProfile(false, false, false),
                List.of(ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES),
                mcpMappings);
    }
}
