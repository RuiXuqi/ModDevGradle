package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.gradle.api.GradleException;
import org.gradle.api.artifacts.ModuleDependency;

/** Selects Cleanroom normal libraries and one native variant for each LWJGL module. */
final class CleanroomRuntimeLibrarySelector {
    private static final String LWJGLX_COMPATIBILITY = "com.cleanroommc:lwjglx:1.0.0";
    private static final ModuleKey LWJGLX = new ModuleKey("com.cleanroommc", "lwjglx");
    private static final ModuleKey LWJGLXX = new ModuleKey("com.cleanroommc", "lwjglxx");
    private static final Set<ModuleKey> OBSOLETE_MODULES = Set.of(
            new ModuleKey("org.lwjgl.lwjgl", "lwjgl"),
            new ModuleKey("org.lwjgl.lwjgl", "lwjgl-platform"),
            new ModuleKey("org.lwjgl.lwjgl", "lwjgl_util"),
            new ModuleKey("io.netty", "netty-all"),
            new ModuleKey("oshi-project", "oshi-core"),
            new ModuleKey("net.java.jutils", "jutils"),
            new ModuleKey("com.mojang", "patchy"),
            new ModuleKey("com.ibm.icu", "icu4j-core-mojang"),
            new ModuleKey("net.java.dev.jna", "platform"));

    private CleanroomRuntimeLibrarySelector() {}

    static RuntimeSelection selectRuntime(
            CleanroomMetadata.Userdev userdev,
            CleanroomMetadata.Installer installer,
            NativePlatform platform) {
        var userdevArtifacts = userdev.libraries().stream()
                .map(CleanroomRuntimeLibrarySelector::parse)
                .filter(artifact -> !isRuntimeExcluded(artifact))
                .toList();
        var userdevModules = userdevArtifacts.stream()
                .map(CleanroomRuntimeLibrarySelector::moduleKey)
                .collect(Collectors.toUnmodifiableSet());
        var installerCandidates = installer.libraries().stream()
                .map(CleanroomRuntimeLibrarySelector::parseLibrary)
                .toList();

        var nativeCandidates = installerCandidates.stream()
                .filter(candidate -> candidate.artifact().group().equals("org.lwjgl"))
                .filter(candidate -> candidate.artifact().classifier() != null
                        && candidate.artifact().classifier().startsWith("natives-"))
                .filter(candidate -> userdevArtifacts.stream()
                        .anyMatch(userdevArtifact -> nativeModuleKey(userdevArtifact)
                                .equals(nativeModuleKey(candidate.artifact()))))
                .collect(Collectors.groupingBy(
                        candidate -> nativeModuleKey(candidate.artifact()),
                        java.util.LinkedHashMap::new,
                        Collectors.toList()));

        var nativeLibraries = new java.util.ArrayList<NativeDependency>();
        for (var userdevArtifact : userdevArtifacts) {
            if (!userdevArtifact.group().equals("org.lwjgl")) {
                continue;
            }
            var module = nativeModuleKey(userdevArtifact);
            var candidates = nativeCandidates.getOrDefault(module, List.of());
            var nativeArtifact = selectNative(module, candidates, platform);
            nativeLibraries.add(new NativeDependency(
                    withoutClassifier(userdevArtifact).moduleNotation(),
                    userdevArtifact.classifier(),
                    nativeArtifact.classifier()));
        }

        var normalArtifacts = new LinkedHashSet<CleanroomMetadata.Artifact>();
        userdevArtifacts.stream()
                .filter(artifact -> !artifact.group().equals("org.lwjgl"))
                .forEach(normalArtifacts::add);
        installerCandidates.stream()
                .filter(candidate -> candidate.artifact().classifier() == null)
                .filter(candidate -> candidate.allowed(platform))
                .filter(candidate -> !userdevModules.contains(moduleKey(candidate.artifact())))
                .filter(candidate -> !isRuntimeExcluded(candidate.artifact()))
                .filter(candidate -> !(candidate.artifact().group().equals("com.cleanroommc")
                        && candidate.artifact().name().equals("cleanroom")))
                .map(InstallerCandidate::artifact)
                .forEach(normalArtifacts::add);
        var runtimeNormalLibraries = normalArtifacts.stream()
                .map(CleanroomMetadata.Artifact::moduleNotation)
                .toList();
        var compileNormalLibraries = normalArtifacts.stream()
                .filter(artifact -> !LWJGLXX.equals(moduleKey(artifact)))
                .map(CleanroomMetadata.Artifact::moduleNotation)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        compileNormalLibraries.add(LWJGLX_COMPATIBILITY);

        var extractedNativeLibraries = new LinkedHashSet<ExtractedNativeDependency>();
        installerCandidates.stream()
                .filter(candidate -> candidate.allowed(platform))
                .filter(candidate -> CleanroomNativeMetadataRule.supports(candidate.artifact()))
                .filter(candidate -> !isRuntimeExcluded(candidate.artifact()))
                .filter(candidate -> !(candidate.artifact().group().equals("com.cleanroommc")
                        && candidate.artifact().name().equals("cleanroom")))
                .map(candidate -> candidate.mappedNative(platform))
                .filter(java.util.Objects::nonNull)
                .map(artifact -> new ExtractedNativeDependency(
                        withoutClassifier(artifact).moduleNotation(),
                        artifact.classifier()))
                .forEach(extractedNativeLibraries::add);

        return new RuntimeSelection(
                runtimeNormalLibraries,
                List.copyOf(compileNormalLibraries),
                List.copyOf(extractedNativeLibraries),
                List.copyOf(nativeLibraries));
    }

    private static boolean isObsolete(CleanroomMetadata.Artifact artifact) {
        return OBSOLETE_MODULES.contains(moduleKey(artifact));
    }

    private static boolean isRuntimeExcluded(CleanroomMetadata.Artifact artifact) {
        return isObsolete(artifact) || LWJGLX.equals(moduleKey(artifact));
    }

    static void excludeObsoleteTransitives(ModuleDependency dependency) {
        for (var module : OBSOLETE_MODULES) {
            dependency.exclude(Map.of("group", module.group(), "module", module.name()));
        }
    }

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
                .sorted(java.util.Comparator.comparing(CleanroomMetadata.Artifact::moduleNotation))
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

    private static CleanroomMetadata.Artifact parse(String notation) {
        return CleanroomMetadata.artifact(notation);
    }

    private static InstallerCandidate parseLibrary(CleanroomMetadata.InstallerLibrary library) {
        return new InstallerCandidate(
                CleanroomMetadata.artifact(library.name()),
                library.rules(),
                library.natives());
    }

    private static ModuleKey moduleKey(CleanroomMetadata.Artifact artifact) {
        return new ModuleKey(artifact.group(), artifact.name());
    }

    private static NativeModuleKey nativeModuleKey(CleanroomMetadata.Artifact artifact) {
        return new NativeModuleKey(artifact.group(), artifact.name(), artifact.version());
    }

    private static CleanroomMetadata.Artifact withoutClassifier(CleanroomMetadata.Artifact artifact) {
        return new CleanroomMetadata.Artifact(
                artifact.group(), artifact.name(), artifact.version(), null, artifact.extension());
    }

    record RuntimeSelection(
            List<String> runtimeNormalLibraries,
            List<String> compileNormalLibraries,
            List<ExtractedNativeDependency> extractedNativeLibraries,
            List<NativeDependency> nativeLibraries) {
        RuntimeSelection {
            runtimeNormalLibraries = List.copyOf(runtimeNormalLibraries);
            compileNormalLibraries = List.copyOf(compileNormalLibraries);
            extractedNativeLibraries = List.copyOf(extractedNativeLibraries);
            nativeLibraries = List.copyOf(nativeLibraries);
        }
    }

    record ExtractedNativeDependency(String baseNotation, String classifier) {
        ExtractedNativeDependency {
            if (classifier == null || classifier.isBlank()) {
                throw new IllegalArgumentException("Extracted native classifier must not be blank");
            }
        }
    }

    record NativeDependency(String baseNotation, String baseClassifier, String classifier) {
        NativeDependency {
            if (baseClassifier != null && baseClassifier.startsWith("natives-")) {
                throw new IllegalArgumentException("LWJGL base classifier must not be a native classifier");
            }
            if (classifier == null || !classifier.startsWith("natives-")) {
                throw new IllegalArgumentException("LWJGL native classifier must start with natives-");
            }
        }
    }

    private record ModuleKey(String group, String name) {}

    private record NativeModuleKey(String group, String name, String version) {}

    private record InstallerCandidate(
            CleanroomMetadata.Artifact artifact,
            List<CleanroomMetadata.Rule> rules,
            Map<String, String> natives) {
        CleanroomMetadata.Artifact mappedNative(NativePlatform platform) {
            var classifier = platform.mappedNativeClassifier(natives);
            if (classifier == null) {
                return null;
            }
            return new CleanroomMetadata.Artifact(
                    artifact.group(),
                    artifact.name(),
                    artifact.version(),
                    classifier,
                    artifact.extension());
        }

        boolean allowed(NativePlatform platform) {
            if (rules.isEmpty()) {
                return true;
            }
            var allowed = false;
            for (var rule : rules) {
                if (platform.matches(rule.os())) {
                    allowed = switch (rule.action()) {
                        case "allow" -> true;
                        case "disallow" -> false;
                        default -> throw new GradleException("Unknown Cleanroom installer rule action: " + rule.action());
                    };
                }
            }
            return allowed;
        }
    }
}
