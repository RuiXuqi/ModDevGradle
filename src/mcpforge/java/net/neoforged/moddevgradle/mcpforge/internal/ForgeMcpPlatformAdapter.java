package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.jetbrains.annotations.Nullable;

final class ForgeMcpPlatformAdapter implements McpPlatformAdapter {
    private final ResolvedMcpPlatform.Kind kind;
    private final String groupId;

    ForgeMcpPlatformAdapter(ResolvedMcpPlatform.Kind kind, String groupId) {
        this.kind = kind;
        this.groupId = groupId;
    }

    @Override
    public ResolvedMcpPlatform resolve(String version, @Nullable String mcpMappings) {
        var versionCapabilities = VersionCapabilitiesInternal.ofForgeVersion(version);
        var module = groupId + ":forge:" + version;
        return new ResolvedMcpPlatform(
                kind,
                versionCapabilities.minecraftVersion(),
                version,
                new ResolvedMcpPlatform.LoaderArtifacts(
                        module,
                        LegacyForgeArtifacts.userdevNotation(groupId, version, versionCapabilities),
                        module + ":installer"),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(
                        versionCapabilities.javaVersion(), versionCapabilities.javaVersion()),
                ResolvedMcpPlatform.RuntimeLayout.STANDARD,
                ResolvedMcpPlatform.NativeProfile.FORGE_LWJGL2_EXTRACTION,
                new ResolvedMcpPlatform.CompatibilityProfile(
                        mcpMappings != null,
                        !versionCapabilities.modLocatorRework(),
                        "1.12.2".equals(versionCapabilities.minecraftVersion())),
                List.of(
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE),
                mcpMappings);
    }
}
