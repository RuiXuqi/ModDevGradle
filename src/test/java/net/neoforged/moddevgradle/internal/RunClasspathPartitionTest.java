package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunClasspathPartitionTest {
    @Test
    void standardLayoutPreservesClasspathAndNamesModOutputs(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");
        var resources = tempDir.resolve("resources");
        var dependency = tempDir.resolve("dependency.jar");

        var partition = RunClasspathPartition.create(
                RunClasspathProfile.modFolders(),
                List.of(classes, dependency, resources),
                Map.of("example", List.of(classes, resources)),
                List.of(),
                List.of());

        assertThat(partition.launchClasspath()).containsExactly(classes, dependency, resources);
        assertThat(partition.discoveryPath()).containsExactly(classes, resources);
        assertThat(partition.discoveryArgument())
                .isEqualTo("-Dfml.modFolders=example%%" + classes
                        + File.pathSeparator + "example%%" + resources);
    }

    @Test
    void isolatedLayoutRemovesOnlyKnownModOutputs(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");
        var resources = tempDir.resolve("resources");
        var directoryDependency = tempDir.resolve("directory-dependency");
        var dependency = tempDir.resolve("dependency.jar");

        var partition = RunClasspathPartition.create(
                RunClasspathProfile.isolated("test.discovery.path"),
                List.of(classes, directoryDependency, dependency, resources),
                Map.of("example", List.of(classes, resources)),
                List.of(),
                List.of());

        assertThat(partition.launchClasspath()).containsExactly(directoryDependency, dependency);
        assertThat(partition.discoveryPath()).containsExactly(classes, resources);
        assertThat(partition.discoveryArgument())
                .isEqualTo("-Dtest.discovery.path=" + classes + File.pathSeparator + resources);
    }

    @Test
    void isolatedLayoutMovesRuntimeModJarsOffTheLaunchClasspath(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");
        var coremod = tempDir.resolve("dependency-coremod.jar");
        var library = tempDir.resolve("library.jar");

        var partition = RunClasspathPartition.create(
                RunClasspathProfile.isolated("test.discovery.path"),
                List.of(classes, coremod, library),
                Map.of("example", List.of(classes)),
                List.of(coremod),
                List.of());

        assertThat(partition.launchClasspath()).containsExactly(library);
        assertThat(partition.discoveryPath()).containsExactly(classes, coremod);
        assertThat(partition.discoveryArgument())
                .isEqualTo("-Dtest.discovery.path=" + classes + File.pathSeparator + coremod);
    }

    @Test
    void isolatedLayoutKeepsAdditionalLaunchResourcesOutOfTheDiscoveryPath(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");
        var earlyResources = tempDir.resolve("mixin-run-resources");
        var library = tempDir.resolve("library.jar");

        var partition = RunClasspathPartition.create(
                RunClasspathProfile.isolated("test.discovery.path"),
                List.of(classes, library),
                Map.of("example", List.of(classes)),
                List.of(),
                List.of(earlyResources, earlyResources));

        assertThat(partition.launchClasspath()).containsExactly(library, earlyResources);
        assertThat(partition.discoveryPath()).containsExactly(classes);
        assertThat(partition.discoveryArgument()).isEqualTo("-Dtest.discovery.path=" + classes);
    }

    @Test
    void additionalLaunchPathWinsWhenItOverlapsAModOutput(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");

        var partition = RunClasspathPartition.create(
                RunClasspathProfile.isolated("test.discovery.path"),
                List.of(classes),
                Map.of("example", List.of(classes)),
                List.of(),
                List.of(classes));

        assertThat(partition.launchClasspath()).containsExactly(classes);
        assertThat(partition.discoveryPath()).isEmpty();
        assertThat(partition.discoveryArgument()).isEqualTo("-Dtest.discovery.path=");
    }
}
