package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * A launcher-style native jar of Cleanroom's installer profile that has to be extracted to disk instead of reaching a
 * classpath.
 *
 * @param baseNotation {@code group:name:version} of the module the native belongs to.
 * @param classifier   Classifier of the native jar for the host platform.
 */
record ExtractedNativeDependency(String baseNotation, String classifier) {
    /** The natives the host platform needs on disk, in the order the installer profile lists them. */
    static List<ExtractedNativeDependency> forPlatform(
            List<InstallerCandidate> installerCandidates,
            NativePlatform platform) {
        return List.copyOf(installerCandidates.stream()
                .filter(candidate -> candidate.allowed(platform))
                .filter(candidate -> CleanroomNativeMetadataRule.supports(candidate.artifact()))
                .filter(candidate -> !CleanroomLibraryOverrides.drops(candidate.artifact()))
                .filter(candidate -> !candidate.isLoader())
                .map(candidate -> candidate.mappedNative(platform))
                .filter(Objects::nonNull)
                .map(artifact -> new ExtractedNativeDependency(
                        artifact.withoutClassifier().moduleNotation(),
                        artifact.classifier()))
                .collect(Collectors.toCollection(LinkedHashSet::new)));
    }
}
