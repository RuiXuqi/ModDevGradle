package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.Serializable;
import java.util.Locale;
import java.util.Map;
import net.neoforged.moddevgradle.internal.utils.OperatingSystem;
import org.gradle.api.GradleException;

/**
 * Normalized host platform used by Cleanroom's installer metadata selector.
 */
record NativePlatform(OperatingSystem operatingSystem, Architecture architecture) implements Serializable {
    enum Architecture {
        X86_64("", "64"),
        ARM64("-arm64", "64");

        /** Appended to LWJGL 3 native classifiers; the x86_64 builds carry no suffix. */
        private final String classifierSuffix;
        /** Substituted for {@code ${arch}} in a launcher {@code natives} map, which only knows 32 vs 64 bit. */
        private final String launcherArch;

        Architecture(String classifierSuffix, String launcherArch) {
            this.classifierSuffix = classifierSuffix;
            this.launcherArch = launcherArch;
        }
    }

    /**
     * The platform this build is running on. Unsupported operating systems are rejected by
     * {@link OperatingSystem#current()}; only the architecture is read from the system properties here.
     */
    static NativePlatform current() {
        return from(OperatingSystem.current(), System.getProperty("os.arch"));
    }

    /**
     * @param osArch a raw {@code os.arch} value, or the name of an {@link Architecture} constant, since
     *               {@link PlatformMetadataRules} passes both dimensions to {@link CleanroomMetadataTransform}
     *               as enum names
     */
    static NativePlatform from(OperatingSystem operatingSystem, String osArch) {
        var normalizedArch = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        var architecture = switch (normalizedArch) {
            case "amd64", "x86_64", "x64" -> Architecture.X86_64;
            case "aarch64", "arm64" -> Architecture.ARM64;
            default -> throw new GradleException(
                    "Unsupported Cleanroom host architecture: " + osArch);
        };
        return new NativePlatform(operatingSystem, architecture);
    }

    String classifier() {
        return "natives-" + classifierOsName() + architecture.classifierSuffix;
    }

    String mappedNativeClassifier(Map<String, String> nativeClassifiers) {
        var classifier = nativeClassifiers.get(launcherOsName());
        return classifier == null ? null : classifier.replace("${arch}", architecture.launcherArch);
    }

    boolean matches(CleanroomMetadata.OperatingSystem rule) {
        if (rule == null) {
            return true;
        }
        var ruleName = rule.name();
        if (ruleName != null && !ruleName.isBlank()) {
            var normalizedRuleName = ruleName.toLowerCase(Locale.ROOT);
            if (normalizedRuleName.endsWith("-arm64")) {
                if (architecture != Architecture.ARM64) {
                    return false;
                }
                normalizedRuleName = normalizedRuleName.substring(0, normalizedRuleName.length() - 6);
            }
            if (!launcherOsName().equals(normalizedRuleName)) {
                return false;
            }
        }
        var ruleArch = rule.arch();
        return ruleArch == null || ruleArch.isBlank() || ruleArch.equalsIgnoreCase(architecture.name());
    }

    /** The OS name used by Mojang-style launcher metadata, which predates the LWJGL 3 spelling of macOS. */
    private String launcherOsName() {
        return switch (operatingSystem) {
            case WINDOWS -> "windows";
            case LINUX -> "linux";
            case MACOS -> "osx";
        };
    }

    /** The OS name used by LWJGL 3 native classifiers. */
    private String classifierOsName() {
        return switch (operatingSystem) {
            case WINDOWS -> "windows";
            case LINUX -> "linux";
            case MACOS -> "macos";
        };
    }
}
