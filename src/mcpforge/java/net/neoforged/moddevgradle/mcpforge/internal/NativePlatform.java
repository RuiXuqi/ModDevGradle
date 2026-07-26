package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.Serializable;
import java.util.Locale;
import java.util.Map;

/** Normalized host platform used by Cleanroom's installer metadata selector. */
record NativePlatform(OperatingSystem operatingSystem, Architecture architecture) implements Serializable {
    enum OperatingSystem {
        WINDOWS("windows", "windows"),
        LINUX("linux", "linux"),
        MACOS("osx", "macos");

        private final String ruleName;
        private final String classifierName;

        OperatingSystem(String ruleName, String classifierName) {
            this.ruleName = ruleName;
            this.classifierName = classifierName;
        }
    }

    enum Architecture {
        X86_64("", "64"),
        ARM64("-arm64", "64");

        private final String classifierSuffix;
        private final String launcherArch;

        Architecture(String classifierSuffix, String launcherArch) {
            this.classifierSuffix = classifierSuffix;
            this.launcherArch = launcherArch;
        }
    }

    static NativePlatform current() {
        return from(System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    static NativePlatform from(String osName, String osArch) {
        var normalizedOs = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        OperatingSystem operatingSystem;
        if (normalizedOs.startsWith("windows")) {
            operatingSystem = OperatingSystem.WINDOWS;
        } else if (normalizedOs.startsWith("linux")) {
            operatingSystem = OperatingSystem.LINUX;
        } else if (normalizedOs.startsWith("mac") || normalizedOs.startsWith("darwin")) {
            operatingSystem = OperatingSystem.MACOS;
        } else {
            throw new IllegalArgumentException("Unsupported Cleanroom host operating system: " + osName);
        }

        var normalizedArch = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        var architecture = switch (normalizedArch) {
            case "amd64", "x86_64", "x64" -> Architecture.X86_64;
            case "aarch64", "arm64" -> Architecture.ARM64;
            default -> throw new IllegalArgumentException(
                    "Unsupported Cleanroom host architecture: " + osArch);
        };
        return new NativePlatform(operatingSystem, architecture);
    }

    String classifier() {
        return "natives-" + operatingSystem.classifierName + architecture.classifierSuffix;
    }

    String mappedNativeClassifier(Map<String, String> nativeClassifiers) {
        var classifier = nativeClassifiers.get(operatingSystem.ruleName);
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
            if (!operatingSystem.ruleName.equals(normalizedRuleName)) {
                return false;
            }
        }
        var ruleArch = rule.arch();
        return ruleArch == null || ruleArch.isBlank() || ruleArch.equalsIgnoreCase(architecture.name());
    }
}
