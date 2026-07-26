package net.neoforged.moddevgradle.internal;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Immutable result of separating launch dependencies from discoverable mod outputs. */
record RunClasspathPartition(
        List<Path> launchClasspath,
        List<Path> discoveryPath,
        String discoveryProperty,
        String discoveryValue) {

    private static final Comparator<Path> PATH_ORDER = Comparator.comparing(Path::toString);
    RunClasspathPartition {
        launchClasspath = List.copyOf(launchClasspath);
        discoveryPath = List.copyOf(discoveryPath);
    }

    static RunClasspathPartition create(
            RunClasspathProfile profile,
            Iterable<Path> runtimeClasspath,
            Map<String, ? extends Iterable<Path>> modFolders,
            Iterable<Path> additionalDiscoveryPaths,
            Iterable<Path> additionalLaunchPaths) {
        var normalizedModFolders = new TreeMap<String, List<Path>>();
        var discoveryPaths = new LinkedHashSet<Path>();
        modFolders.forEach((modName, paths) -> {
            var normalizedPaths = new ArrayList<Path>();
            paths.forEach(path -> normalizedPaths.add(normalize(path)));
            normalizedPaths.sort(PATH_ORDER);
            normalizedModFolders.put(modName, List.copyOf(normalizedPaths));
            discoveryPaths.addAll(normalizedPaths);
        });
        var normalizedAdditionalDiscoveryPaths = new LinkedHashSet<Path>();
        additionalDiscoveryPaths.forEach(path -> normalizedAdditionalDiscoveryPaths.add(normalize(path)));
        var normalizedAdditionalLaunchPaths = new LinkedHashSet<Path>();
        additionalLaunchPaths.forEach(path -> normalizedAdditionalLaunchPaths.add(normalize(path)));
        discoveryPaths.removeAll(normalizedAdditionalLaunchPaths);

        var launchClasspath = new LinkedHashSet<Path>();
        runtimeClasspath.forEach(path -> {
            var normalizedPath = normalize(path);
            var belongsOnDiscoveryPath = profile.excludesModOutputs()
                    && (discoveryPaths.contains(normalizedPath)
                            || normalizedAdditionalDiscoveryPaths.contains(normalizedPath));
            if (normalizedAdditionalLaunchPaths.contains(normalizedPath)) {
                launchClasspath.add(normalizedPath);
            } else if (belongsOnDiscoveryPath) {
                discoveryPaths.add(normalizedPath);
            } else {
                launchClasspath.add(normalizedPath);
            }
        });
        launchClasspath.addAll(normalizedAdditionalLaunchPaths);
        var sortedDiscoveryPaths = discoveryPaths.stream().sorted(PATH_ORDER).toList();

        var discoveryValue = switch (profile.layout()) {
            case MOD_FOLDERS -> normalizedModFolders.entrySet().stream()
                    .flatMap(entry -> entry.getValue().stream()
                            .map(path -> entry.getKey() + "%%" + path))
                    .reduce((left, right) -> left + File.pathSeparator + right)
                    .orElse("");
            case ISOLATED_MOD_PATH -> sortedDiscoveryPaths.stream()
                    .map(Path::toString)
                    .reduce((left, right) -> left + File.pathSeparator + right)
                    .orElse("");
        };

        return new RunClasspathPartition(
                List.copyOf(launchClasspath),
                sortedDiscoveryPaths,
                profile.discoveryProperty(),
                discoveryValue);
    }

    String discoveryArgument() {
        return "-D%s=%s".formatted(discoveryProperty, discoveryValue);
    }

    private static Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }
}
