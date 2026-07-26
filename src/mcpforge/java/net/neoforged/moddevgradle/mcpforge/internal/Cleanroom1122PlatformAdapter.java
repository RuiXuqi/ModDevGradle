package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import net.neoforged.moddevgradle.internal.RunClasspathProfile;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.jetbrains.annotations.Nullable;

final class Cleanroom1122PlatformAdapter implements McpPlatformAdapter {
    private static final String MINECRAFT_VERSION = "1.12.2";

    Cleanroom1122PlatformAdapter() {}

    @Override
    public ResolvedMcpPlatform resolve(String version, @Nullable String mcpMappings) {
        var versionCapabilities = VersionCapabilitiesInternal.ofMinecraftVersion(MINECRAFT_VERSION);
        var module = "com.cleanroommc:cleanroom:" + version;
        var repositories = new ArrayList<ResolvedMcpPlatform.RequiredRepository>();
        repositories.add(ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL);
        repositories.add(ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES);
        repositories.add(ResolvedMcpPlatform.RequiredRepository.FORGE);
        repositories.add(version.endsWith("-SNAPSHOT")
                ? ResolvedMcpPlatform.RequiredRepository.CLEANROOM_SNAPSHOTS
                : ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES);
        repositories.add(ResolvedMcpPlatform.RequiredRepository.ARCSEEKERS_RELEASES);
        return new ResolvedMcpPlatform(
                ResolvedMcpPlatform.Kind.CLEANROOM,
                MINECRAFT_VERSION,
                version,
                new ResolvedMcpPlatform.LoaderArtifacts(
                        "cleanroom",
                        module,
                        module + ":userdev",
                        module + ":installer"),
                new ResolvedMcpPlatform.MinimumNeoFormRuntime(
                        "Cleanroom 1.12.2",
                        "2.0.29",
                        "2.0.29-legacy",
                        "Cleanroom spec 2, patched-source recompilation, and SRG-to-MCP TSRG support"),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(25, 25, 25),
                RunClasspathProfile.isolated("crl.dev.extrapath"),
                ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH_WITH_EXTRACTION,
                ResolvedMcpPlatform.UserdevProfile.cleanroom(2, true),
                new ResolvedMcpPlatform.StandardRunProfile(),
                new ResolvedMcpPlatform.PlatformBehavior(
                        new ResolvedMcpPlatform.MixinProfile(
                                false,
                                ResolvedMcpPlatform.RuntimeMappingFormat.TSRG,
                                "crl.dev.mixin"),
                        ResolvedMcpPlatform.DependencyCoremodDiscovery.PLATFORM_NATIVE,
                        new ResolvedMcpPlatform.RunDiscoveryProfile(true, true)),
                new ResolvedMcpPlatform.CompatibilityProfile(false, false),
                repositories,
                mcpMappings);
    }
}
