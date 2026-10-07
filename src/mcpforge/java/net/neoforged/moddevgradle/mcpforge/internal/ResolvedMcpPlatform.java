package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import net.neoforged.moddevgradle.internal.RunClasspathProfile;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.jetbrains.annotations.Nullable;

/**
 * All information required to configure the selected platform.
 *
 * @param kind                            Selected platform. Artifacts, run environment and metadata handling all
 *                                        follow from it.
 * @param minecraftVersion                Minecraft version the platform targets.
 * @param loaderVersion                   Version of the mod loader, or {@code null} for the vanilla MCP platform,
 *                                        which has no loader.
 * @param artifacts                       Coordinates of the platform's own artifacts.
 * @param versionCapabilities             Capabilities of the targeted Minecraft version.
 * @param javaProfile                     Java versions the tools, the runs and the project have to use.
 * @param runtimeClasspath                How the development mod outputs are handed to the game loader.
 * @param nativeProfile                   Where the native libraries of a run come from.
 * @param userdevProfile                  How the platform's userdev metadata is interpreted.
 * @param forge1122RunProfile             Coordinates exported to the legacy Forge 1.12.2 launch environment, or
 *                                        {@code null} for platforms whose runs need no legacy launch variables.
 * @param mixin                           How Mixin is wired into the runs.
 * @param dependencyCoremods              How coremods declared by dependencies are discovered.
 * @param runtimeModsOnDiscoveryPath      Whether mods on the runtime mod classpath are added to the run's mod
 *                                        discovery path, which loaders with an isolated mod path need.
 * @param mixinResourcesOnLaunchClasspath Whether the early Mixin run classpath is added to the launch classpath.
 * @param compatibility                   Workarounds kept for compatibility with legacy tooling.
 * @param requiredRepositories            Repositories the platform's artifacts have to be resolved from.
 * @param mcpMappings                     MCP mappings coordinate requested by the user, or {@code null} for none.
 */
record ResolvedMcpPlatform(
        Kind kind,
        String minecraftVersion,
        @Nullable String loaderVersion,
        Artifacts artifacts,
        VersionCapabilitiesInternal versionCapabilities,
        JavaProfile javaProfile,
        RunClasspathProfile runtimeClasspath,
        NativeProfile nativeProfile,
        UserdevProfile userdevProfile,
        @Nullable Forge1122RunProfile forge1122RunProfile,
        MixinProfile mixin,
        DependencyCoremodDiscovery dependencyCoremods,
        boolean runtimeModsOnDiscoveryPath,
        boolean mixinResourcesOnLaunchClasspath,
        CompatibilityProfile compatibility,
        List<RequiredRepository> requiredRepositories,
        @Nullable String mcpMappings) {
    enum Kind {
        NEOFORGE,
        FORGE,
        CLEANROOM,
        VANILLA_MCP
    }

    /** Loader platforms and the vanilla MCP platform are assembled from completely different artifacts. */
    sealed interface Artifacts permits LoaderArtifacts, VanillaArtifacts {}

    /**
     * @param artifactNamePrefix         Prefix of the names given to the artifacts produced for the platform.
     * @param platformDependencyNotation Coordinate of the loader itself.
     * @param userdevArtifactNotation    Coordinate of the userdev archive carrying the platform metadata.
     * @param installerArtifactNotation  Coordinate of the installer archive carrying the runtime library list.
     */
    record LoaderArtifacts(
            String artifactNamePrefix,
            String platformDependencyNotation,
            String userdevArtifactNotation,
            String installerArtifactNotation) implements Artifacts {}

    /**
     * @param neoFormDependencyNotation Coordinate of the MCP config module that takes NeoForm's place.
     * @param neoFormArtifactNotation   Coordinate of the MCP config archive itself.
     */
    record VanillaArtifacts(
            String neoFormDependencyNotation,
            String neoFormArtifactNotation) implements Artifacts {}

    /**
     * @param javaVersion               Java version used to run the modding tools and the game. The platform can
     *                                  require a newer JVM than the Minecraft version implies: Cleanroom runs 1.12.2
     *                                  on Java 25, which {@link VersionCapabilitiesInternal} cannot express.
     * @param minimumProjectJavaVersion Lowest Java version the project toolchain may use, or {@code 0} if the platform
     *                                  puts no constraint on it.
     */
    record JavaProfile(int javaVersion, int minimumProjectJavaVersion) {}

    enum NativeProfile {
        VANILLA_EXTRACTION(true, true),
        LEGACY_LWJGL2_EXTRACTION(true, true),
        RUNTIME_CLASSPATH(false, false),
        RUNTIME_CLASSPATH_WITH_EXTRACTION(true, false);

        private final boolean extractsNatives;
        private final boolean usesVanillaNativeLibraries;

        NativeProfile(boolean extractsNatives, boolean usesVanillaNativeLibraries) {
            this.extractsNatives = extractsNatives;
            this.usesVanillaNativeLibraries = usesVanillaNativeLibraries;
        }

        boolean configuresLegacyLwjgl2Natives() {
            return this == LEGACY_LWJGL2_EXTRACTION;
        }

        boolean usesNativeExtraction() {
            return extractsNatives;
        }

        boolean usesVanillaNativeLibraries() {
            return usesVanillaNativeLibraries;
        }
    }

    /**
     * @param specificationVersion   Specification version of the platform's own userdev and installer metadata, or
     *                               {@code null} if the platform ships standard userdev metadata.
     * @param suppliesRunEnvironment Whether that metadata also supplies the run environment.
     */
    record UserdevProfile(@Nullable Integer specificationVersion, boolean suppliesRunEnvironment) {
        static UserdevProfile standard() {
            return new UserdevProfile(null, false);
        }
    }

    /**
     * @param forgeGroup   Group of the Forge artifact, exported to the legacy launch environment.
     * @param forgeVersion Forge version without the Minecraft prefix, exported to the legacy launch environment.
     */
    record Forge1122RunProfile(String forgeGroup, String forgeVersion) {}

    /**
     * @param configSystemProperty          System property the loader reads the Mixin configs from, or {@code null} if
     *                                      they have to be passed as program arguments instead.
     * @param configsInJarManifestByDefault Whether the declared configs are written to the {@code MixinConfigs} jar
     *                                      manifest attribute unless the build says otherwise. Only the Cleanroom
     *                                      loader reads that attribute.
     */
    record MixinProfile(
            @Nullable String configSystemProperty,
            boolean configsInJarManifestByDefault) {
        static MixinProfile standard() {
            return new MixinProfile(null, false);
        }
    }

    enum DependencyCoremodDiscovery {
        NONE,
        MANIFEST_SCAN,
        PLATFORM_NATIVE;

        boolean enabled() {
            return this != NONE;
        }
    }

    /**
     * @param forgeGradle2CacheEnabled           Whether the MCP data is mirrored into the ForgeGradle 2 cache layout.
     * @param legacyForgeSplashWorkaroundEnabled Whether the 1.12.2 Forge splash screen is disabled for client runs.
     */
    record CompatibilityProfile(
            boolean forgeGradle2CacheEnabled,
            boolean legacyForgeSplashWorkaroundEnabled) {}

    enum RequiredRepository {
        MOJANG_LIBRARIES("https://libraries.minecraft.net/", true),
        FORGE("https://maven.minecraftforge.net/", true),
        MAVEN_CENTRAL("https://repo.maven.apache.org/maven2/", true),
        CLEANROOM_RELEASES("https://repo.cleanroommc.com/releases", true),
        CLEANROOM_SNAPSHOTS("https://repo.cleanroommc.com/snapshots", true),
        ARCSEEKERS_RELEASES("https://maven.arcseekers.com/releases", true),
        APPLE_SILICON_LWJGL2(
                "https://github.com/MinecraftMachina/lwjgl/releases/download/2.9.4-20150209-mmachina.2/", false),
        JAVA_OBJECTIVE_C_BRIDGE(
                "https://github.com/MinecraftMachina/Java-Objective-C-Bridge/releases/download/1.1.0-mmachina.1/", false);

        private final String url;
        private final boolean usedByNeoFormRuntime;

        RequiredRepository(String url, boolean usedByNeoFormRuntime) {
            this.url = url;
            this.usedByNeoFormRuntime = usedByNeoFormRuntime;
        }

        String url() {
            return url;
        }

        boolean usedByNeoFormRuntime() {
            return usedByNeoFormRuntime;
        }
    }
}
