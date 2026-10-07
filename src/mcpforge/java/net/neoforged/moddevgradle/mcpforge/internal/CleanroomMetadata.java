package net.neoforged.moddevgradle.mcpforge.internal;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;
import org.gradle.api.InvalidUserCodeException;
import org.jetbrains.annotations.Nullable;

/** Structured view of the Cleanroom userdev and installer metadata contracts. */
final class CleanroomMetadata {
    private static final Gson GSON = new Gson();
    private static final Pattern MAVEN_ARTIFACT = Pattern.compile(
            "^([^:]+):([^:]+):([^:@]+)(?::([^:@]+))?(?:@([^:@]+))?$");

    private CleanroomMetadata() {}

    /**
     * Parses the {@code config.json} of a Cleanroom userdev archive. Optional arrays are filled in here so that the
     * records below stay plain data carriers, and a broken document is reported to the user instead of failing with a
     * {@link NullPointerException} somewhere downstream.
     */
    static Userdev parseUserdev(String json) {
        var userdev = GSON.fromJson(json, Userdev.class);
        if (userdev == null
                || userdev.mcp() == null
                || userdev.universal() == null
                || userdev.sources() == null) {
            throw new InvalidUserCodeException(
                    "The userdev metadata of the selected Cleanroom version is incomplete: its config.json has to "
                            + "declare 'mcp', 'universal' and 'sources'. Set cleanroomVersion to a different version.");
        }
        return new Userdev(
                userdev.notchObf(),
                userdev.mcp(),
                userdev.universal(),
                userdev.sources(),
                copyOrEmpty(userdev.ats()),
                copyOrEmpty(userdev.libraries()),
                userdev.spec());
    }

    /** Parses the {@code version.json} of a Cleanroom installer archive, see {@link #parseUserdev(String)}. */
    static Installer parseInstaller(String json) {
        var installer = GSON.fromJson(json, Installer.class);
        if (installer == null) {
            throw invalidInstaller();
        }
        var libraries = new ArrayList<InstallerLibrary>();
        for (var library : copyOrEmpty(installer.libraries())) {
            var rules = copyOrEmpty(library.rules());
            if (library.name() == null || rules.stream().anyMatch(rule -> rule.action() == null)) {
                throw invalidInstaller();
            }
            libraries.add(new InstallerLibrary(library.name(), rules, copyOrEmpty(library.natives())));
        }
        return new Installer(List.copyOf(libraries));
    }

    private static InvalidUserCodeException invalidInstaller() {
        return new InvalidUserCodeException(
                "The installer metadata of the selected Cleanroom version is incomplete: every library in its "
                        + "version.json has to declare a name and every rule an action. Set cleanroomVersion to a "
                        + "different version.");
    }

    private static <T> List<T> copyOrEmpty(@Nullable List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    private static Map<String, String> copyOrEmpty(@Nullable Map<String, String> values) {
        return values == null ? Map.of() : Map.copyOf(values);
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

        /** The same artifact without its classifier, so that {@link #moduleNotation()} names the bare module. */
        Artifact withoutClassifier() {
            return classifier == null ? this : new Artifact(group, name, version, null, extension);
        }
    }

    /**
     * @param ats       Access transformers shipped by the platform, empty if it declares none.
     * @param libraries Compile-time libraries declared by the platform, empty if it declares none.
     */
    record Userdev(
            boolean notchObf,
            String mcp,
            String universal,
            String sources,
            List<String> ats,
            List<String> libraries,
            int spec) {}

    record Installer(List<InstallerLibrary> libraries) {}

    /**
     * @param rules   Platform rules deciding whether the library applies, empty if it always applies.
     * @param natives Native classifiers per launcher operating system name, empty for non-native libraries.
     */
    record InstallerLibrary(String name, List<Rule> rules, Map<String, String> natives) {
        InstallerLibrary(String name, List<Rule> rules) {
            this(name, rules, Map.of());
        }
    }

    record Rule(String action, @Nullable OperatingSystem os) {}

    record OperatingSystem(String name, @Nullable String arch) {
        OperatingSystem(String name) {
            this(name, null);
        }
    }
}
