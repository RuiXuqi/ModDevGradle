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
                createNeoFormRuntimeRequirement(versionCapabilities),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(
                        versionCapabilities.javaVersion(), versionCapabilities.javaVersion(), 0),
                RunClasspathProfile.modFolders(),
                ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION,
                ResolvedMcpPlatform.UserdevProfile.standard(),
                createRunProfile(versionCapabilities, version),
                ResolvedMcpPlatform.PlatformBehavior.standard(
                        versionCapabilities.modLocatorRework()
                                ? ResolvedMcpPlatform.DependencyCoremodDiscovery.NONE
                                : ResolvedMcpPlatform.DependencyCoremodDiscovery.MANIFEST_SCAN),
                new ResolvedMcpPlatform.CompatibilityProfile(
                        mcpMappings != null,
                        "1.12.2".equals(versionCapabilities.minecraftVersion())),
                List.of(
                        ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE,
                        ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                        ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE),
                mcpMappings);
    }

    private static ResolvedMcpPlatform.NeoFormRuntimeRequirement createNeoFormRuntimeRequirement(
            VersionCapabilitiesInternal versionCapabilities) {
        if (!"1.12.2".equals(versionCapabilities.minecraftVersion())) {
            return new ResolvedMcpPlatform.StandardNeoFormRuntime();
        }
        return new ResolvedMcpPlatform.MinimumNeoFormRuntime(
                "Forge 1.12.2",
                "2.0.20",
                "2.0.27-legacy",
                "legacy MCP and Forge userdev3 support");
    }

    private ResolvedMcpPlatform.RunProfile createRunProfile(
            VersionCapabilitiesInternal versionCapabilities,
            String version) {
        if (!"1.12.2".equals(versionCapabilities.minecraftVersion())) {
            return new ResolvedMcpPlatform.StandardRunProfile();
        }
        var separator = version.indexOf('-');
        var forgeVersion = separator >= 0 ? version.substring(separator + 1) : version;
        return new ResolvedMcpPlatform.Forge1122RunProfile(groupId, forgeVersion);
    }
}
