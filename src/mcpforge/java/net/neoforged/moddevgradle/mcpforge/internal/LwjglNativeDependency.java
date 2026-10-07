package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.gradle.api.GradleException;
import org.jetbrains.annotations.Nullable;

/**
 * An LWJGL module Cleanroom declares, together with the single native jar chosen for the host platform.
 *
 * @param baseNotation   {@code group:name:version} of the module, without a classifier.
 * @param baseClassifier Classifier of the module's own jar, {@code null} for the plain jar.
 * @param classifier     Classifier of the native jar chosen for the host platform.
 */
record LwjglNativeDependency(String baseNotation, @Nullable String baseClassifier, String classifier) {

    private static final String LWJGL_GROUP = "org.lwjgl";

    /** Whether a library contributes a native jar of its own instead of reaching the classpaths as a plain jar. */
    static boolean covers(CleanroomMetadata.Artifact artifact) {
        return artifact.group().equals(LWJGL_GROUP);
    }

    /** The module and native jar pair of every LWJGL module the userdev metadata declares. */
    static List<LwjglNativeDependency> forPlatform(
            List<CleanroomMetadata.Artifact> userdevArtifacts,
            List<InstallerCandidate> installerCandidates,
            NativePlatform platform) {
        var candidatesByModule = nativeCandidates(userdevArtifacts, installerCandidates);
        var dependencies = new ArrayList<LwjglNativeDependency>();
        for (var userdevArtifact : userdevArtifacts) {
            if (!covers(userdevArtifact)) {
                continue;
            }
            var module = NativeModuleKey.of(userdevArtifact);
            var candidates = candidatesByModule.getOrDefault(module, List.of());
            var nativeArtifact = selectNative(module, candidates, platform);
            dependencies.add(new LwjglNativeDependency(
                    userdevArtifact.withoutClassifier().moduleNotation(),
                    userdevArtifact.classifier(),
                    nativeArtifact.classifier()));
        }
        return List.copyOf(dependencies);
    }

    /** The installer's native artifacts for the LWJGL modules userdev declares, grouped by module. */
    private static Map<NativeModuleKey, List<InstallerCandidate>> nativeCandidates(
            List<CleanroomMetadata.Artifact> userdevArtifacts,
            List<InstallerCandidate> installerCandidates) {
        return installerCandidates.stream()
                .filter(candidate -> covers(candidate.artifact()))
                .filter(candidate -> candidate.artifact().classifier() != null
                        && candidate.artifact().classifier().startsWith("natives-"))
                .filter(candidate -> userdevArtifacts.stream()
                        .anyMatch(userdevArtifact -> NativeModuleKey.of(userdevArtifact)
                                .equals(NativeModuleKey.of(candidate.artifact()))))
                .collect(Collectors.groupingBy(
                        candidate -> NativeModuleKey.of(candidate.artifact()),
                        LinkedHashMap::new,
                        Collectors.toList()));
    }

    /**
     * A run needs exactly one native per module, so an ambiguous or missing one is reported instead of picked: the
     * classifiers the installer offers are part of the message because the platform Cleanroom does not cover is what
     * the user has to act on.
     */
    private static CleanroomMetadata.Artifact selectNative(
            NativeModuleKey module,
            List<InstallerCandidate> candidates,
            NativePlatform platform) {
        var expectedClassifier = platform.classifier();
        var matching = candidates.stream()
                .filter(candidate -> candidate.artifact().classifier().equals(expectedClassifier))
                .filter(candidate -> candidate.allowed(platform))
                .map(InstallerCandidate::artifact)
                .distinct()
                .sorted(Comparator.comparing(CleanroomMetadata.Artifact::moduleNotation))
                .toList();
        if (matching.size() != 1) {
            var available = candidates.stream()
                    .map(candidate -> candidate.artifact().classifier())
                    .distinct()
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw new GradleException("Cleanroom has no unique native for " + module + " on "
                    + platform + "; expected " + expectedClassifier + ", available: " + available);
        }
        return matching.get(0);
    }
    /** An LWJGL module at one version, which is what a userdev entry and its native artifacts have in common. */
    private record NativeModuleKey(String group, String name, String version) {
        static NativeModuleKey of(CleanroomMetadata.Artifact artifact) {
            return new NativeModuleKey(artifact.group(), artifact.name(), artifact.version());
        }
    }
}
