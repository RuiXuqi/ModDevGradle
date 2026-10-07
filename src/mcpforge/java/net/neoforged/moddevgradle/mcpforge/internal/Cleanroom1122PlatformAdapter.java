package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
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
        return new ResolvedMcpPlatform(
                ResolvedMcpPlatform.Kind.CLEANROOM,
                MINECRAFT_VERSION,
                version,
                new ResolvedMcpPlatform.LoaderArtifacts(
                        "cleanroom",
                        module,
                        module + ":userdev",
                        module + ":installer"),
                versionCapabilities,
                new ResolvedMcpPlatform.JavaProfile(25, 25),
                RunClasspathProfile.isolated("crl.dev.extrapath"),
                ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH_WITH_EXTRACTION,
                new ResolvedMcpPlatform.UserdevProfile(2, true),
                null, // Cleanroom's own launcher does not need the legacy Forge launch environment
                new ResolvedMcpPlatform.MixinProfile(
                        "crl.dev.mixin",
                        true),
                ResolvedMcpPlatform.DependencyCoremodDiscovery.PLATFORM_NATIVE,
                true,
                true,
                new ResolvedMcpPlatform.CompatibilityProfile(false, false),
                List.of(
                        ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE,
                        version.endsWith("-SNAPSHOT")
                                ? ResolvedMcpPlatform.RequiredRepository.CLEANROOM_SNAPSHOTS
                                : ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES,
                        ResolvedMcpPlatform.RequiredRepository.ARCSEEKERS_RELEASES),
                mcpMappings);
    }
}
