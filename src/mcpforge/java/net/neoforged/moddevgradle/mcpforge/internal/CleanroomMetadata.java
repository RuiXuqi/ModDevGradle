package net.neoforged.moddevgradle.mcpforge.internal;

import com.google.gson.Gson;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;

/** Structured view of the Cleanroom userdev and installer metadata contracts. */
final class CleanroomMetadata {
    private static final Gson GSON = new Gson();
    private static final Pattern MAVEN_ARTIFACT = Pattern.compile(
            "^([^:]+):([^:]+):([^:@]+)(?::([^:@]+))?(?:@([^:@]+))?$");

    private CleanroomMetadata() {}

    static Userdev parseUserdev(String json) {
        return Objects.requireNonNull(GSON.fromJson(json, Userdev.class), "Cleanroom userdev config");
    }

    static Installer parseInstaller(String json) {
        return Objects.requireNonNull(GSON.fromJson(json, Installer.class), "Cleanroom installer version");
    }

    static Artifact artifact(String notation) {
        var matcher = MAVEN_ARTIFACT.matcher(notation);
        if (!matcher.matches()) {
            throw new GradleException("Invalid Cleanroom artifact coordinate: " + notation);
        }
        return new Artifact(
                matcher.group(1),
                matcher.group(2),
                matcher.group(3),
                matcher.group(4),
                matcher.group(5) == null ? "jar" : matcher.group(5));
    }

    record Artifact(String group, String name, String version, String classifier, String extension) {
        String fileNameFor(String componentGroup, String componentName, String componentVersion) {
            if (!group.equals(componentGroup)
                    || !name.equals(componentName)
                    || !version.equals(componentVersion)) {
                throw new GradleException(
                        "Cleanroom artifact %s:%s:%s does not belong to component %s"
                                .formatted(group, name, version, componentGroup + ":" + componentName + ":" + componentVersion));
            }
            return name + "-" + version + (classifier == null ? "" : "-" + classifier) + "." + extension;
        }

        String moduleNotation() {
            return group + ":" + name + ":" + version + (classifier == null ? "" : ":" + classifier);
        }
    }

    record Userdev(
            boolean notchObf,
            String mcp,
            String universal,
            String sources,
            List<String> ats,
            List<String> libraries,
            int spec) {
        Userdev {
            Objects.requireNonNull(mcp, "mcp");
            Objects.requireNonNull(universal, "universal");
            Objects.requireNonNull(sources, "sources");
            ats = ats == null ? List.of() : List.copyOf(ats);
            libraries = libraries == null ? List.of() : List.copyOf(libraries);
        }
    }

    record Installer(List<InstallerLibrary> libraries) {
        Installer {
            libraries = libraries == null ? List.of() : List.copyOf(libraries);
        }
    }

    record InstallerLibrary(String name, List<Rule> rules, Map<String, String> natives) {
        InstallerLibrary(String name, List<Rule> rules) {
            this(name, rules, Map.of());
        }

        InstallerLibrary {
            Objects.requireNonNull(name, "name");
            rules = rules == null ? List.of() : List.copyOf(rules);
            natives = natives == null ? Map.of() : Map.copyOf(natives);
        }
    }

    record Rule(String action, OperatingSystem os) {
        Rule {
            Objects.requireNonNull(action, "action");
        }
    }

    record OperatingSystem(String name, String arch) {
        OperatingSystem(String name) {
            this(name, null);
        }
    }
}
