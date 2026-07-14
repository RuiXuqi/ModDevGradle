package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import java.util.Objects;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.jetbrains.annotations.Nullable;

record ResolvedMcpPlatform(
        Kind kind,
        String minecraftVersion,
        @Nullable String loaderVersion,
        Artifacts artifacts,
        VersionCapabilitiesInternal versionCapabilities,
        JavaProfile javaProfile,
        RuntimeLayout runtimeLayout,
        NativeProfile nativeProfile,
        CompatibilityProfile compatibility,
        List<RequiredRepository> requiredRepositories,
        @Nullable String mcpMappings) {

    ResolvedMcpPlatform {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(minecraftVersion, "minecraftVersion");
        Objects.requireNonNull(artifacts, "artifacts");
        Objects.requireNonNull(versionCapabilities, "versionCapabilities");
        Objects.requireNonNull(javaProfile, "javaProfile");
        Objects.requireNonNull(runtimeLayout, "runtimeLayout");
        Objects.requireNonNull(nativeProfile, "nativeProfile");
        Objects.requireNonNull(compatibility, "compatibility");
        requiredRepositories = List.copyOf(requiredRepositories);

        var loaderPlatform = kind != Kind.VANILLA_MCP;
        if (loaderPlatform && !(artifacts instanceof LoaderArtifacts)) {
            throw new IllegalArgumentException(kind + " requires loader artifacts");
        }
        if (!loaderPlatform && !(artifacts instanceof VanillaArtifacts)) {
            throw new IllegalArgumentException(kind + " requires vanilla artifacts");
        }
    }
    enum Kind {
        NEOFORGE,
        FORGE,
        CLEANROOM,
        VANILLA_MCP
    }

    sealed interface Artifacts permits LoaderArtifacts, VanillaArtifacts {}

    record LoaderArtifacts(
            String platformDependencyNotation,
            String userdevArtifactNotation,
            String installerArtifactNotation) implements Artifacts {
        LoaderArtifacts {
            Objects.requireNonNull(platformDependencyNotation, "platformDependencyNotation");
            Objects.requireNonNull(userdevArtifactNotation, "userdevArtifactNotation");
            Objects.requireNonNull(installerArtifactNotation, "installerArtifactNotation");
        }
    }

    record VanillaArtifacts(String neoFormArtifactNotation) implements Artifacts {
        VanillaArtifacts {
            Objects.requireNonNull(neoFormArtifactNotation, "neoFormArtifactNotation");
        }
    }

    record JavaProfile(int toolsJavaVersion, int runtimeJavaVersion) {}

    enum RuntimeLayout {
        STANDARD,
        CLEANROOM_EXTRA_PATH
    }

    enum NativeProfile {
        VANILLA_EXTRACTION,
        FORGE_LWJGL2_EXTRACTION,
        CLEANROOM_LWJGL3_RUNTIME_CLASSPATH
    }

    record CompatibilityProfile(
            boolean forgeGradle2CacheEnabled,
            boolean coremodDiscoveryEnabled,
            boolean legacyForgeSplashWorkaroundEnabled) {}

    enum RequiredRepository {
        MOJANG_LIBRARIES("https://libraries.minecraft.net/"),
        FORGE("https://maven.minecraftforge.net/"),
        CLEANROOM_RELEASES("https://repo.cleanroommc.com/releases"),
        CLEANROOM_SNAPSHOTS("https://repo.cleanroommc.com/snapshots"),
        ARCSEEKERS_RELEASES("https://maven.arcseekers.com/releases");

        private final String url;

        RequiredRepository(String url) {
            this.url = url;
        }

        String url() {
            return url;
        }
    }
}
