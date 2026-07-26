package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.stream.Stream;
import net.neoforged.moddevgradle.internal.RunClasspathProfile;
import org.gradle.api.InvalidUserCodeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class McpPlatformResolverTest {
    private static final String FORGE_VERSION = "1.12.2-14.23.5.2860";
    private static final String CLEANROOM_VERSION = "0.5.17-alpha";
    private static final String MCP_MAPPINGS = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip";

    private final McpPlatformResolver resolver = new McpPlatformResolver();

    @Test
    void resolvesForge1122WithoutChangingItsLegacyContract() {
        var profile = resolver.resolve(request(null, FORGE_VERSION, null, null));

        assertThat(profile.kind()).isEqualTo(ResolvedMcpPlatform.Kind.FORGE);
        assertThat(profile.minecraftVersion()).isEqualTo("1.12.2");
        assertThat(profile.loaderVersion()).isEqualTo(FORGE_VERSION);
        assertThat(profile.artifacts()).isEqualTo(new ResolvedMcpPlatform.LoaderArtifacts(
                "forge",
                "net.minecraftforge:forge:" + FORGE_VERSION,
                "net.minecraftforge:forge:" + FORGE_VERSION + ":userdev3",
                "net.minecraftforge:forge:" + FORGE_VERSION + ":installer"));
        assertThat(profile.neoFormRuntimeRequirement()).isEqualTo(new ResolvedMcpPlatform.MinimumNeoFormRuntime(
                "Forge 1.12.2", "2.0.20", "2.0.27-legacy", "legacy MCP and Forge userdev3 support"));
        assertThat(profile.javaProfile()).isEqualTo(new ResolvedMcpPlatform.JavaProfile(8, 8, 0));
        assertThat(profile.runtimeClasspath()).isEqualTo(RunClasspathProfile.modFolders());
        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION);
        assertThat(profile.userdevProfile()).isEqualTo(ResolvedMcpPlatform.UserdevProfile.standard());
        assertThat(profile.runProfile())
                .isEqualTo(new ResolvedMcpPlatform.Forge1122RunProfile("net.minecraftforge", "14.23.5.2860"));
        assertThat(profile.behavior()).isEqualTo(ResolvedMcpPlatform.PlatformBehavior.standard(
                ResolvedMcpPlatform.DependencyCoremodDiscovery.MANIFEST_SCAN));
        assertThat(profile.compatibility()).isEqualTo(new ResolvedMcpPlatform.CompatibilityProfile(true, true));
        assertThat(profile.requiredRepositories()).containsExactly(
                ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                ResolvedMcpPlatform.RequiredRepository.FORGE,
                ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE);
    }

    @Test
    void resolvesCleanroom1122WithJava25AndLwjgl3() {
        var profile = resolver.resolve(request(null, null, CLEANROOM_VERSION, null));

        assertThat(profile.kind()).isEqualTo(ResolvedMcpPlatform.Kind.CLEANROOM);
        assertThat(profile.minecraftVersion()).isEqualTo("1.12.2");
        assertThat(profile.loaderVersion()).isEqualTo(CLEANROOM_VERSION);
        assertThat(profile.artifacts()).isEqualTo(new ResolvedMcpPlatform.LoaderArtifacts(
                "cleanroom",
                "com.cleanroommc:cleanroom:" + CLEANROOM_VERSION,
                "com.cleanroommc:cleanroom:" + CLEANROOM_VERSION + ":userdev",
                "com.cleanroommc:cleanroom:" + CLEANROOM_VERSION + ":installer"));
        assertThat(profile.neoFormRuntimeRequirement()).isEqualTo(new ResolvedMcpPlatform.MinimumNeoFormRuntime(
                "Cleanroom 1.12.2",
                "2.0.29",
                "2.0.29-legacy",
                "Cleanroom spec 2, patched-source recompilation, and SRG-to-MCP TSRG support"));
        assertThat(profile.javaProfile()).isEqualTo(new ResolvedMcpPlatform.JavaProfile(25, 25, 25));
        assertThat(profile.runtimeClasspath())
                .isEqualTo(RunClasspathProfile.isolated("crl.dev.extrapath"));
        assertThat(profile.nativeProfile())
                .isEqualTo(ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH_WITH_EXTRACTION);
        assertThat(profile.userdevProfile())
                .isEqualTo(ResolvedMcpPlatform.UserdevProfile.cleanroom(2, true));
        assertThat(profile.runProfile()).isEqualTo(new ResolvedMcpPlatform.StandardRunProfile());
        assertThat(profile.behavior()).isEqualTo(new ResolvedMcpPlatform.PlatformBehavior(
                new ResolvedMcpPlatform.MixinProfile(
                        false,
                        ResolvedMcpPlatform.RuntimeMappingFormat.TSRG,
                        "crl.dev.mixin"),
                ResolvedMcpPlatform.DependencyCoremodDiscovery.PLATFORM_NATIVE,
                new ResolvedMcpPlatform.RunDiscoveryProfile(true, true)));
        assertThat(profile.compatibility()).isEqualTo(new ResolvedMcpPlatform.CompatibilityProfile(false, false));
        assertThat(profile.requiredRepositories()).containsExactly(
                ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                ResolvedMcpPlatform.RequiredRepository.FORGE,
                ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES,
                ResolvedMcpPlatform.RequiredRepository.ARCSEEKERS_RELEASES);
        assertThat(profile.mcpMappings()).isEqualTo(MCP_MAPPINGS);
    }

    @Test
    void preservesNeoForgePlatformResolution() {
        var profile = resolver.resolve(request("20.4.1-beta", null, null, null));

        assertThat(profile.kind()).isEqualTo(ResolvedMcpPlatform.Kind.NEOFORGE);
        assertThat(profile.artifacts()).isInstanceOf(ResolvedMcpPlatform.LoaderArtifacts.class);
        var artifacts = (ResolvedMcpPlatform.LoaderArtifacts) profile.artifacts();
        assertThat(artifacts.platformDependencyNotation())
                .isEqualTo("net.neoforged:forge:20.4.1-beta");
        assertThat(artifacts.userdevArtifactNotation())
                .isEqualTo("net.neoforged:forge:20.4.1-beta:userdev");
    }

    @Test
    void preservesVanillaMcpPlatformResolution() {
        var profile = resolver.resolve(request(null, null, null, "1.20.1"));

        assertThat(profile.kind()).isEqualTo(ResolvedMcpPlatform.Kind.VANILLA_MCP);
        assertThat(profile.minecraftVersion()).isEqualTo("1.20.1");
        assertThat(profile.loaderVersion()).isNull();
        assertThat(profile.artifacts())
                .isEqualTo(new ResolvedMcpPlatform.VanillaArtifacts(
                        "de.oceanlabs.mcp:mcp_config:1.20.1",
                        "de.oceanlabs.mcp:mcp_config:1.20.1@zip"));
        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.VANILLA_EXTRACTION);
        assertThat(profile.behavior()).isEqualTo(ResolvedMcpPlatform.PlatformBehavior.standard(
                ResolvedMcpPlatform.DependencyCoremodDiscovery.NONE));
        assertThat(profile.compatibility()).isEqualTo(new ResolvedMcpPlatform.CompatibilityProfile(true, false));
        assertThat(profile.requiredRepositories())
                .containsExactly(
                        ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                        ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                        ResolvedMcpPlatform.RequiredRepository.FORGE);
    }

    @Test
    void preservesVanilla1122Lwjgl2Compatibility() {
        var profile = resolver.resolve(request(null, null, null, "1.12.2"));

        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION);
        assertThat(profile.requiredRepositories()).containsExactly(
                ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                ResolvedMcpPlatform.RequiredRepository.FORGE,
                ResolvedMcpPlatform.RequiredRepository.APPLE_SILICON_LWJGL2,
                ResolvedMcpPlatform.RequiredRepository.JAVA_OBJECTIVE_C_BRIDGE);
    }

    @Test
    void includesCleanroomSnapshotsOnlyForSnapshotVersions() {
        var profile = resolver.resolve(request(null, null, "0.5.18-SNAPSHOT", null));

        assertThat(profile.requiredRepositories()).containsExactly(
                ResolvedMcpPlatform.RequiredRepository.MAVEN_CENTRAL,
                ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                ResolvedMcpPlatform.RequiredRepository.FORGE,
                ResolvedMcpPlatform.RequiredRepository.CLEANROOM_SNAPSHOTS,
                ResolvedMcpPlatform.RequiredRepository.ARCSEEKERS_RELEASES);
    }

    @Test
    void rejectsArtifactsThatDoNotMatchThePlatformKind() {
        assertThat(assertThrows(IllegalArgumentException.class, () -> new ResolvedMcpPlatform(
                ResolvedMcpPlatform.Kind.CLEANROOM,
                "1.12.2",
                CLEANROOM_VERSION,
                new ResolvedMcpPlatform.VanillaArtifacts(
                        "de.oceanlabs.mcp:mcp_config:1.12.2",
                        "de.oceanlabs.mcp:mcp_config:1.12.2@zip"),
                new ResolvedMcpPlatform.MinimumNeoFormRuntime(
                        "Cleanroom 1.12.2",
                        "2.0.29",
                        "2.0.29-legacy",
                        "Cleanroom support"),
                net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal.ofMinecraftVersion("1.12.2"),
                new ResolvedMcpPlatform.JavaProfile(25, 25, 25),
                RunClasspathProfile.isolated("crl.dev.extrapath"),
                ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH,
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
                List.of(ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES),
                MCP_MAPPINGS)))
                        .hasMessage("CLEANROOM requires loader artifacts");
    }

    @Test
    void rejectsCleanroomProfilesWithoutAMinimumRuntimeRequirement() {
        var cleanroomProfile = resolver.resolve(request(null, null, CLEANROOM_VERSION, null));

        assertThat(assertThrows(IllegalArgumentException.class, () -> new ResolvedMcpPlatform(
                cleanroomProfile.kind(),
                cleanroomProfile.minecraftVersion(),
                cleanroomProfile.loaderVersion(),
                cleanroomProfile.artifacts(),
                new ResolvedMcpPlatform.StandardNeoFormRuntime(),
                cleanroomProfile.versionCapabilities(),
                cleanroomProfile.javaProfile(),
                cleanroomProfile.runtimeClasspath(),
                cleanroomProfile.nativeProfile(),
                cleanroomProfile.userdevProfile(),
                cleanroomProfile.runProfile(),
                cleanroomProfile.behavior(),
                cleanroomProfile.compatibility(),
                cleanroomProfile.requiredRepositories(),
                cleanroomProfile.mcpMappings())))
                        .hasMessage("CLEANROOM 1.12.2 requires a minimum NeoFormRuntime requirement");
    }

    @Test
    void mcpMappingsDoesNotSelectAPlatform() {
        var profile = resolver.resolve(new McpPlatformRequest(
                null, null, CLEANROOM_VERSION, null, MCP_MAPPINGS));

        assertThat(profile.kind()).isEqualTo(ResolvedMcpPlatform.Kind.CLEANROOM);
    }

    @Test
    void rejectsMissingPlatformVersion() {
        var error = assertThrows(InvalidUserCodeException.class, () -> resolver.resolve(
                new McpPlatformRequest(null, null, null, null, MCP_MAPPINGS)));

        assertThat(error).hasMessage(
                "Exactly one of neoForgeVersion, forgeVersion, cleanroomVersion, or mcpVersion must be specified.");
    }

    @Test
    void rejectsBlankPlatformVersion() {
        var error = assertThrows(InvalidUserCodeException.class, () -> resolver.resolve(
                request(null, null, " ", null)));

        assertThat(error).hasMessage("cleanroomVersion must not be blank.");
    }

    @ParameterizedTest
    @MethodSource("conflictingPlatforms")
    void rejectsConflictingPlatforms(McpPlatformRequest request, String fields) {
        var error = assertThrows(InvalidUserCodeException.class, () -> resolver.resolve(request));

        assertThat(error).hasMessage("Platform versions are mutually exclusive; found: " + fields + ".");
    }

    private static Stream<Arguments> conflictingPlatforms() {
        return Stream.of(
                Arguments.of(request(null, FORGE_VERSION, CLEANROOM_VERSION, null), "forgeVersion, cleanroomVersion"),
                Arguments.of(request("20.4.1-beta", null, CLEANROOM_VERSION, null), "neoForgeVersion, cleanroomVersion"),
                Arguments.of(request(null, null, CLEANROOM_VERSION, "1.12.2"), "cleanroomVersion, mcpVersion"),
                Arguments.of(request(null, FORGE_VERSION, null, "1.12.2"), "forgeVersion, mcpVersion"),
                Arguments.of(request("20.4.1-beta", FORGE_VERSION, null, null), "neoForgeVersion, forgeVersion"),
                Arguments.of(request("20.4.1-beta", null, null, "1.20.1"), "neoForgeVersion, mcpVersion"),
                Arguments.of(request("20.4.1-beta", FORGE_VERSION, CLEANROOM_VERSION, "1.12.2"),
                        "neoForgeVersion, forgeVersion, cleanroomVersion, mcpVersion"));
    }

    private static McpPlatformRequest request(
            String neoForgeVersion, String forgeVersion, String cleanroomVersion, String mcpVersion) {
        return new McpPlatformRequest(
                neoForgeVersion, forgeVersion, cleanroomVersion, mcpVersion, MCP_MAPPINGS);
    }
}
