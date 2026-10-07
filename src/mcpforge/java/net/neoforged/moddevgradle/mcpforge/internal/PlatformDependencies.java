package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import net.neoforged.moddevgradle.internal.ArtifactNamingStrategy;
import net.neoforged.moddevgradle.internal.ModdingDependencies;
import org.gradle.api.artifacts.ModuleDependency;
import org.gradle.api.artifacts.dsl.DependencyFactory;

/**
 * What the modding artifacts of the selected platform are built from.
 *
 * @param dependencies           The platform, userdev and game library dependencies.
 * @param artifactNamingStrategy Names given to the artifacts produced for the platform.
 */
record PlatformDependencies(
        ModdingDependencies dependencies,
        ArtifactNamingStrategy artifactNamingStrategy) {
    static PlatformDependencies create(DependencyFactory dependencyFactory, ResolvedMcpPlatform profile) {
        // The MinecraftMachina LWJGL2 build replaces Mojang's x86_64-only LWJGL2 on Apple Silicon.
        List<ModuleDependency> additionalGameLibraries = List.of();
        List<ModdingDependencies.ModuleExclusion> gameLibraryExclusions = List.of();
        if (profile.nativeProfile().configuresLegacyLwjgl2Natives()) {
            additionalGameLibraries = Lwjgl2Natives.replacementGameLibraries(dependencyFactory, profile.minecraftVersion());
            gameLibraryExclusions = Lwjgl2Natives.replacedGameLibraries(profile.minecraftVersion());
        }

        if (profile.artifacts() instanceof ResolvedMcpPlatform.LoaderArtifacts loaderArtifacts) {
            var loaderVersion = profile.loaderVersion();
            if (loaderVersion == null) {
                throw new IllegalStateException(profile.kind() + " is missing its loader version");
            }
            var loaderDependency = dependencyFactory.create(loaderArtifacts.platformDependencyNotation());
            if (profile.userdevProfile().specificationVersion() != null) {
                // A platform with its own userdev spec (Cleanroom) supersedes a set of vanilla-era 1.12.2 libraries
                // that its POM still depends on; they must not reach a development classpath through the loader.
                CleanroomLibraryOverrides.excludeObsoleteTransitives(loaderDependency);
            }
            var dependencies = ModdingDependencies.create(
                    loaderDependency,
                    loaderArtifacts.userdevArtifactNotation(),
                    null,
                    null,
                    profile.versionCapabilities(),
                    additionalGameLibraries,
                    gameLibraryExclusions);
            var artifactNamingStrategy = ArtifactNamingStrategy.createNeoForge(
                    profile.versionCapabilities(), loaderArtifacts.artifactNamePrefix(), loaderVersion);
            return new PlatformDependencies(dependencies, artifactNamingStrategy);
        }

        var vanillaArtifacts = (ResolvedMcpPlatform.VanillaArtifacts) profile.artifacts();
        var neoFormDependency = dependencyFactory.create(vanillaArtifacts.neoFormDependencyNotation());
        return new PlatformDependencies(
                ModdingDependencies.createVanillaOnly(
                        neoFormDependency,
                        vanillaArtifacts.neoFormArtifactNotation(),
                        additionalGameLibraries,
                        gameLibraryExclusions),
                ArtifactNamingStrategy.createVanilla(profile.minecraftVersion()));
    }
}
