package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
        assertThat(profile.javaProfile().javaVersion()).isEqualTo(8);
        assertThat(profile.javaProfile().minimumProjectJavaVersion()).isEqualTo(0);
        assertThat(profile.runtimeClasspath()).isEqualTo(RunClasspathProfile.modFolders());
        assertThat(profile.nativeProfile()).isEqualTo(ResolvedMcpPlatform.NativeProfile.LEGACY_LWJGL2_EXTRACTION);
        assertThat(profile.userdevProfile().specificationVersion()).isNull();
        assertThat(profile.userdevProfile().suppliesRunEnvironment()).isFalse();
        assertThat(profile.forge1122RunProfile().forgeGroup()).isEqualTo("net.minecraftforge");
        assertThat(profile.forge1122RunProfile().forgeVersion()).isEqualTo("14.23.5.2860");
        assertThat(profile.mixin().configSystemProperty()).isNull();
        assertThat(profile.mixin().configsInJarManifestByDefault()).isFalse();
        assertThat(profile.dependencyCoremods())
                .isEqualTo(ResolvedMcpPlatform.DependencyCoremodDiscovery.MANIFEST_SCAN);
        assertThat(profile.runtimeModsOnDiscoveryPath()).isFalse();
        assertThat(profile.mixinResourcesOnLaunchClasspath()).isFalse();
        assertThat(profile.compatibility().forgeGradle2CacheEnabled()).isTrue();
        assertThat(profile.compatibility().legacyForgeSplashWorkaroundEnabled()).isTrue();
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
        assertThat(profile.javaProfile().javaVersion()).isEqualTo(25);
        assertThat(profile.javaProfile().minimumProjectJavaVersion()).isEqualTo(25);
        assertThat(profile.runtimeClasspath())
                .isEqualTo(RunClasspathProfile.isolated("crl.dev.extrapath"));
        assertThat(profile.nativeProfile())
                .isEqualTo(ResolvedMcpPlatform.NativeProfile.RUNTIME_CLASSPATH_WITH_EXTRACTION);
        assertThat(profile.userdevProfile().specificationVersion()).isEqualTo(2);
        assertThat(profile.userdevProfile().suppliesRunEnvironment()).isTrue();
        assertThat(profile.forge1122RunProfile()).isNull();
        assertThat(profile.mixin().configSystemProperty()).isEqualTo("crl.dev.mixin");
        assertThat(profile.mixin().configsInJarManifestByDefault()).isTrue();
        assertThat(profile.dependencyCoremods())
                .isEqualTo(ResolvedMcpPlatform.DependencyCoremodDiscovery.PLATFORM_NATIVE);
        assertThat(profile.runtimeModsOnDiscoveryPath()).isTrue();
        assertThat(profile.mixinResourcesOnLaunchClasspath()).isTrue();
        assertThat(profile.compatibility().forgeGradle2CacheEnabled()).isFalse();
        assertThat(profile.compatibility().legacyForgeSplashWorkaroundEnabled()).isFalse();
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
        assertThat(profile.mixin().configSystemProperty()).isNull();
        assertThat(profile.mixin().configsInJarManifestByDefault()).isFalse();
        assertThat(profile.dependencyCoremods()).isEqualTo(ResolvedMcpPlatform.DependencyCoremodDiscovery.NONE);
        assertThat(profile.runtimeModsOnDiscoveryPath()).isFalse();
        assertThat(profile.mixinResourcesOnLaunchClasspath()).isFalse();
        assertThat(profile.compatibility().forgeGradle2CacheEnabled()).isTrue();
        assertThat(profile.compatibility().legacyForgeSplashWorkaroundEnabled()).isFalse();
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

    @ParameterizedTest
    @MethodSource("everyPlatform")
    void keepsArtifactsAndRunEnvironmentConsistentWithThePlatformKind(
            McpPlatformRequest request,
            ResolvedMcpPlatform.Kind kind,
            boolean targets1122) {
        var profile = resolver.resolve(request);

        assertThat(profile.kind()).isEqualTo(kind);
        assertThat("1.12.2".equals(profile.minecraftVersion())).isEqualTo(targets1122);
        if (kind == ResolvedMcpPlatform.Kind.VANILLA_MCP) {
            // There is no loader, so neither loader artifacts nor a loader version exist.
            assertThat(profile.artifacts()).isInstanceOf(ResolvedMcpPlatform.VanillaArtifacts.class);
            assertThat(profile.loaderVersion()).isNull();
        } else {
            assertThat(profile.artifacts()).isInstanceOf(ResolvedMcpPlatform.LoaderArtifacts.class);
            assertThat(profile.loaderVersion()).isNotBlank();
        }
        // Only Forge and NeoForge on 1.12.2 launch through the legacy launchwrapper environment.
        assertThat(profile.forge1122RunProfile() != null)
                .as("declares the legacy Forge 1.12.2 launch environment")
                .isEqualTo(targets1122
                        && (kind == ResolvedMcpPlatform.Kind.FORGE || kind == ResolvedMcpPlatform.Kind.NEOFORGE));
    }

    private static Stream<Arguments> everyPlatform() {
        return Stream.of(
                Arguments.of(request("20.4.1-beta", null, null, null), ResolvedMcpPlatform.Kind.NEOFORGE, false),
                Arguments.of(request(null, FORGE_VERSION, null, null), ResolvedMcpPlatform.Kind.FORGE, true),
                Arguments.of(request(null, "1.20.1-47.1.0", null, null), ResolvedMcpPlatform.Kind.FORGE, false),
                Arguments.of(request(null, null, CLEANROOM_VERSION, null), ResolvedMcpPlatform.Kind.CLEANROOM, true),
                Arguments.of(request(null, null, null, "1.20.1"), ResolvedMcpPlatform.Kind.VANILLA_MCP, false),
                Arguments.of(request(null, null, null, "1.12.2"), ResolvedMcpPlatform.Kind.VANILLA_MCP, true));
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
