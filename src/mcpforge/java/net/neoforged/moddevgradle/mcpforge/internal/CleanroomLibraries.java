package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The libraries the selected Cleanroom version contributes, split into the groups the metadata rule declares them in.
 *
 * @param runtimeNormalLibraries   Plain library notations for the runtime classpath.
 * @param compileNormalLibraries   Plain library notations for the compile classpath.
 * @param extractedNativeLibraries Natives that have to be extracted to disk instead of reaching a classpath.
 * @param nativeLibraries          LWJGL modules with the native jar chosen for the host platform.
 */
record CleanroomLibraries(
        List<String> runtimeNormalLibraries,
        List<String> compileNormalLibraries,
        List<ExtractedNativeDependency> extractedNativeLibraries,
        List<LwjglNativeDependency> nativeLibraries) {
    static CleanroomLibraries of(
            CleanroomMetadata.Userdev userdev,
            CleanroomMetadata.Installer installer,
            NativePlatform platform) {
        var userdevArtifacts = userdev.libraries().stream()
                .map(CleanroomMetadata::artifact)
                .filter(artifact -> !CleanroomLibraryOverrides.drops(artifact))
                .toList();
        var installerCandidates = installer.libraries().stream()
                .map(InstallerCandidate::of)
                .toList();

        var nativeLibraries = LwjglNativeDependency.forPlatform(userdevArtifacts, installerCandidates, platform);
        var plainLibraries = plainLibraries(userdevArtifacts, installerCandidates, platform);
        return new CleanroomLibraries(
                plainLibraries.stream().map(CleanroomMetadata.Artifact::moduleNotation).toList(),
                CleanroomLibraryOverrides.compileNotations(plainLibraries),
                ExtractedNativeDependency.forPlatform(installerCandidates, platform),
                nativeLibraries);
    }

    /**
     * The libraries that reach the classpaths as plain jars: what userdev declares beyond the LWJGL modules, plus the
     * installer libraries that apply to the host platform. An installer library is skipped when userdev already
     * declares its module, so that a module userdev pins cannot also arrive through the installer profile.
     */
    private static Set<CleanroomMetadata.Artifact> plainLibraries(
            List<CleanroomMetadata.Artifact> userdevArtifacts,
            List<InstallerCandidate> installerCandidates,
            NativePlatform platform) {
        var userdevModules = userdevArtifacts.stream()
                .map(ModuleKey::of)
                .collect(Collectors.toUnmodifiableSet());
        var plainLibraries = new LinkedHashSet<CleanroomMetadata.Artifact>();
        userdevArtifacts.stream()
                .filter(artifact -> !LwjglNativeDependency.covers(artifact))
                .forEach(plainLibraries::add);
        installerCandidates.stream()
                .filter(candidate -> candidate.artifact().classifier() == null)
                .filter(candidate -> candidate.allowed(platform))
                .filter(candidate -> !userdevModules.contains(ModuleKey.of(candidate.artifact())))
                .filter(candidate -> !CleanroomLibraryOverrides.drops(candidate.artifact()))
                .filter(candidate -> !candidate.isLoader())
                .map(InstallerCandidate::artifact)
                .forEach(plainLibraries::add);
        return plainLibraries;
    }
}
