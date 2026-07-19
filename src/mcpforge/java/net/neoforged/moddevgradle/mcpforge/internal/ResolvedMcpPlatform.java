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
        NeoFormRuntimeRequirement neoFormRuntimeRequirement,
        VersionCapabilitiesInternal versionCapabilities,
        JavaProfile javaProfile,
        RuntimeLayout runtimeLayout,
        NativeProfile nativeProfile,
        RunProfile runProfile,
        CompatibilityProfile compatibility,
        List<RequiredRepository> requiredRepositories,
        @Nullable String mcpMappings) {

    ResolvedMcpPlatform {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(minecraftVersion, "minecraftVersion");
        Objects.requireNonNull(artifacts, "artifacts");
        Objects.requireNonNull(neoFormRuntimeRequirement, "neoFormRuntimeRequirement");
        Objects.requireNonNull(versionCapabilities, "versionCapabilities");
        Objects.requireNonNull(javaProfile, "javaProfile");
        Objects.requireNonNull(runtimeLayout, "runtimeLayout");
        Objects.requireNonNull(nativeProfile, "nativeProfile");
        Objects.requireNonNull(runProfile, "runProfile");
        Objects.requireNonNull(compatibility, "compatibility");
        requiredRepositories = List.copyOf(requiredRepositories);

        var loaderPlatform = kind != Kind.VANILLA_MCP;
        if (loaderPlatform && (loaderVersion == null || loaderVersion.isBlank())) {
            throw new IllegalArgumentException(kind + " requires a loader version");
        }
        if (!loaderPlatform && loaderVersion != null) {
            throw new IllegalArgumentException(kind + " cannot have a loader version");
        }
        if (loaderPlatform && !(artifacts instanceof LoaderArtifacts)) {
            throw new IllegalArgumentException(kind + " requires loader artifacts");
        }
        if (!loaderPlatform && !(artifacts instanceof VanillaArtifacts)) {
            throw new IllegalArgumentException(kind + " requires vanilla artifacts");
        }
        if ((kind == Kind.CLEANROOM || kind == Kind.FORGE || kind == Kind.NEOFORGE)
                && "1.12.2".equals(minecraftVersion)
                && !(neoFormRuntimeRequirement instanceof MinimumNeoFormRuntime)) {
            throw new IllegalArgumentException(kind + " 1.12.2 requires a minimum NeoFormRuntime requirement");
        }
        if (kind == Kind.CLEANROOM && !(runProfile instanceof CleanroomRunProfile)) {
            throw new IllegalArgumentException("CLEANROOM requires the Cleanroom run profile");
        }
        if (runProfile instanceof CleanroomRunProfile && kind != Kind.CLEANROOM) {
            throw new IllegalArgumentException(kind + " cannot use the Cleanroom run profile");
        }
        if (runProfile instanceof Forge1122RunProfile
                && (kind == Kind.CLEANROOM || kind == Kind.VANILLA_MCP || !"1.12.2".equals(minecraftVersion))) {
            throw new IllegalArgumentException(kind + " cannot use the Forge 1.12.2 run profile");
        }
        if ((kind == Kind.FORGE || kind == Kind.NEOFORGE)
                && "1.12.2".equals(minecraftVersion)
                && !(runProfile instanceof Forge1122RunProfile)) {
            throw new IllegalArgumentException(kind + " 1.12.2 requires the Forge 1.12.2 run profile");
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
            String artifactNamePrefix,
            String platformDependencyNotation,
            String userdevArtifactNotation,
            String installerArtifactNotation) implements Artifacts {
        LoaderArtifacts {
            Objects.requireNonNull(artifactNamePrefix, "artifactNamePrefix");
            Objects.requireNonNull(platformDependencyNotation, "platformDependencyNotation");
            Objects.requireNonNull(userdevArtifactNotation, "userdevArtifactNotation");
            Objects.requireNonNull(installerArtifactNotation, "installerArtifactNotation");
        }
    }

    record VanillaArtifacts(
            String neoFormDependencyNotation,
            String neoFormArtifactNotation) implements Artifacts {
        VanillaArtifacts {
            Objects.requireNonNull(neoFormDependencyNotation, "neoFormDependencyNotation");
            Objects.requireNonNull(neoFormArtifactNotation, "neoFormArtifactNotation");
        }
    }

    sealed interface NeoFormRuntimeRequirement
            permits StandardNeoFormRuntime, MinimumNeoFormRuntime {}

    record StandardNeoFormRuntime() implements NeoFormRuntimeRequirement {}

    record MinimumNeoFormRuntime(
            String platformName,
            String minimumVersion,
            String recommendedVersion,
            String requiredCapability) implements NeoFormRuntimeRequirement {
        MinimumNeoFormRuntime {
            Objects.requireNonNull(platformName, "platformName");
            Objects.requireNonNull(minimumVersion, "minimumVersion");
            Objects.requireNonNull(recommendedVersion, "recommendedVersion");
            Objects.requireNonNull(requiredCapability, "requiredCapability");
        }
    }

    record JavaProfile(int toolsJavaVersion, int runtimeJavaVersion, int minimumProjectJavaVersion) {
        JavaProfile {
            if (toolsJavaVersion < 0 || runtimeJavaVersion < 0 || minimumProjectJavaVersion < 0) {
                throw new IllegalArgumentException("Java profile versions must not be negative");
            }
        }
    }

    enum RuntimeLayout {
        STANDARD,
        CLEANROOM_EXTRA_PATH
    }

    enum NativeProfile {
        VANILLA_EXTRACTION,
        LEGACY_LWJGL2_EXTRACTION,
        CLEANROOM_LWJGL3_RUNTIME_CLASSPATH
    }

    sealed interface RunProfile permits StandardRunProfile, Forge1122RunProfile, CleanroomRunProfile {}

    record StandardRunProfile() implements RunProfile {}

    record Forge1122RunProfile(String forgeGroup, String forgeVersion) implements RunProfile {
        Forge1122RunProfile {
            Objects.requireNonNull(forgeGroup, "forgeGroup");
            Objects.requireNonNull(forgeVersion, "forgeVersion");
        }
    }

    record CleanroomRunProfile() implements RunProfile {}

    record CompatibilityProfile(
            boolean forgeGradle2CacheEnabled,
            boolean coremodDiscoveryEnabled,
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
