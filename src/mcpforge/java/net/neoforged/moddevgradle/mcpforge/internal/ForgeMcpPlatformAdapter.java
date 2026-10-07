package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import net.neoforged.moddevgradle.internal.RunClasspathProfile;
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
                        "forge",
                        module,
                        LegacyForgeArtifacts.userdevNotation(groupId, version, versionCapabilities),
                        module + ":installer"),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(versionCapabilities.javaVersion(), 0),
                RunClasspathProfile.modFolders(),
                ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION,
                ResolvedMcpPlatform.UserdevProfile.standard(),
                createForge1122RunProfile(versionCapabilities, version),
                ResolvedMcpPlatform.MixinProfile.standard(),
                versionCapabilities.modLocatorRework()
                        ? ResolvedMcpPlatform.DependencyCoremodDiscovery.NONE
                        : ResolvedMcpPlatform.DependencyCoremodDiscovery.MANIFEST_SCAN,
                false,
                false,
                new ResolvedMcpPlatform.CompatibilityProfile(
                        mcpMappings != null,
                        versionCapabilities.legacyFmlLaunch()),
                List.of(
                        ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE,
                        ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                        ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE),
                mcpMappings);
    }

    private @Nullable ResolvedMcpPlatform.Forge1122RunProfile createForge1122RunProfile(
            VersionCapabilitiesInternal versionCapabilities,
            String version) {
        if (!versionCapabilities.legacyFmlLaunch()) {
            return null;
        }
        var separator = version.indexOf('-');
        var forgeVersion = separator >= 0 ? version.substring(separator + 1) : version;
        return new ResolvedMcpPlatform.Forge1122RunProfile(groupId, forgeVersion);
    }
}
