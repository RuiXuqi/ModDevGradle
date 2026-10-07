package net.neoforged.moddevgradle.mcpforge.internal;

import java.util.List;
import java.util.Map;
import org.gradle.api.GradleException;
import org.jetbrains.annotations.Nullable;

/**
 * A library of Cleanroom's installer profile, seen through the rules that decide whether it applies to the host
 * platform.
 *
 * @param artifact The library's coordinate.
 * @param rules    Platform rules deciding whether the library applies, empty if it always applies.
 * @param natives  Native classifiers per launcher operating system name, empty for non-native libraries.
 */
record InstallerCandidate(
        CleanroomMetadata.Artifact artifact,
        List<CleanroomMetadata.Rule> rules,
        Map<String, String> natives) {
    static InstallerCandidate of(CleanroomMetadata.InstallerLibrary library) {
        return new InstallerCandidate(
                CleanroomMetadata.artifact(library.name()),
                library.rules(),
                library.natives());
    }

    /** The host platform's native variant of this library, or {@code null} if the profile maps none for it. */
    @Nullable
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

    /** Whether the profile's rules let this library apply to the host platform; the last matching rule decides. */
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

    /** Whether this is Cleanroom itself, which reaches the classpaths as the platform dependency instead. */
    boolean isLoader() {
        return artifact.group().equals("com.cleanroommc") && artifact.name().equals("cleanroom");
    }
}
