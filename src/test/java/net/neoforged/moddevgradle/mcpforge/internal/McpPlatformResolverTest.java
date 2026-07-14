package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.stream.Stream;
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
                "net.minecraftforge:forge:" + FORGE_VERSION,
                "net.minecraftforge:forge:" + FORGE_VERSION + ":userdev3",
                "net.minecraftforge:forge:" + FORGE_VERSION + ":installer"));
        assertThat(profile.javaProfile()).isEqualTo(new ResolvedMcpPlatform.JavaProfile(8, 8));
        assertThat(profile.runtimeLayout()).isEqualTo(ResolvedMcpPlatform.RuntimeLayout.STANDARD);
        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.FORGE_LWJGL2_EXTRACTION);
        assertThat(profile.compatibility()).isEqualTo(new ResolvedMcpPlatform.CompatibilityProfile(true, true, true));
        assertThat(profile.requiredRepositories()).containsExactly(
                ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES,
                ResolvedMcpPlatform.RequiredRepository.FORGE);
    }

    @Test
    void resolvesCleanroom1122WithJava25AndLwjgl3() {
        var profile = resolver.resolve(request(null, null, CLEANROOM_VERSION, null));

        assertThat(profile.kind()).isEqualTo(ResolvedMcpPlatform.Kind.CLEANROOM);
        assertThat(profile.minecraftVersion()).isEqualTo("1.12.2");
        assertThat(profile.loaderVersion()).isEqualTo(CLEANROOM_VERSION);
        assertThat(profile.artifacts()).isEqualTo(new ResolvedMcpPlatform.LoaderArtifacts(
                "com.cleanroommc:cleanroom:" + CLEANROOM_VERSION,
                "com.cleanroommc:cleanroom:" + CLEANROOM_VERSION + ":userdev",
                "com.cleanroommc:cleanroom:" + CLEANROOM_VERSION + ":installer"));
        assertThat(profile.javaProfile()).isEqualTo(new ResolvedMcpPlatform.JavaProfile(25, 25));
        assertThat(profile.runtimeLayout()).isEqualTo(ResolvedMcpPlatform.RuntimeLayout.CLEANROOM_EXTRA_PATH);
        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.CLEANROOM_LWJGL3_RUNTIME_CLASSPATH);
        assertThat(profile.compatibility()).isEqualTo(new ResolvedMcpPlatform.CompatibilityProfile(false, false, false));
        assertThat(profile.requiredRepositories()).containsExactly(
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
                        "de.oceanlabs.mcp:mcp_config:1.20.1@zip"));
        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.VANILLA_EXTRACTION);
        assertThat(profile.compatibility()).isEqualTo(new ResolvedMcpPlatform.CompatibilityProfile(false, false, false));
        assertThat(profile.requiredRepositories())
                .containsExactly(ResolvedMcpPlatform.RequiredRepository.MOJANG_LIBRARIES);
    }

    @Test
    void includesCleanroomSnapshotsOnlyForSnapshotVersions() {
        var profile = resolver.resolve(request(null, null, "0.5.18-SNAPSHOT", null));

        assertThat(profile.requiredRepositories()).containsExactly(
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
                new ResolvedMcpPlatform.VanillaArtifacts("de.oceanlabs.mcp:mcp_config:1.12.2@zip"),
                net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal.ofMinecraftVersion("1.12.2"),
                new ResolvedMcpPlatform.JavaProfile(25, 25),
                ResolvedMcpPlatform.RuntimeLayout.CLEANROOM_EXTRA_PATH,
                ResolvedMcpPlatform.NativeProfile.CLEANROOM_LWJGL3_RUNTIME_CLASSPATH,
                new ResolvedMcpPlatform.CompatibilityProfile(false, false, false),
                List.of(ResolvedMcpPlatform.RequiredRepository.CLEANROOM_RELEASES),
                MCP_MAPPINGS)))
                        .hasMessage("CLEANROOM requires loader artifacts");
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
