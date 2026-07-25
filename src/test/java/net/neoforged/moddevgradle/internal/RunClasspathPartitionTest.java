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
                RunClasspathLayout.STANDARD,
                List.of(classes, dependency, resources),
                Map.of("example", List.of(classes, resources)),
                List.of());

        assertThat(partition.launchClasspath()).containsExactly(classes, dependency, resources);
        assertThat(partition.discoveryPath()).containsExactly(classes, resources);
        assertThat(partition.discoveryArgument())
                .isEqualTo("-Dfml.modFolders=example%%" + classes
                        + File.pathSeparator + "example%%" + resources);
    }

    @Test
    void cleanroomLayoutRemovesOnlyKnownModOutputs(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");
        var resources = tempDir.resolve("resources");
        var directoryDependency = tempDir.resolve("directory-dependency");
        var dependency = tempDir.resolve("dependency.jar");

        var partition = RunClasspathPartition.create(
                RunClasspathLayout.CLEANROOM_EXTRA_PATH,
                List.of(classes, directoryDependency, dependency, resources),
                Map.of("example", List.of(classes, resources)),
                List.of());

        assertThat(partition.launchClasspath()).containsExactly(directoryDependency, dependency);
        assertThat(partition.discoveryPath()).containsExactly(classes, resources);
        assertThat(partition.discoveryArgument())
                .isEqualTo("-Dcrl.dev.extrapath=" + classes + File.pathSeparator + resources);
    }

    @Test
    void cleanroomMovesRuntimeModJarsOffTheLaunchClasspath(@TempDir Path tempDir) {
        var classes = tempDir.resolve("classes");
        var coremod = tempDir.resolve("dependency-coremod.jar");
        var library = tempDir.resolve("library.jar");

        var partition = RunClasspathPartition.create(
                RunClasspathLayout.CLEANROOM_EXTRA_PATH,
                List.of(classes, coremod, library),
                Map.of("example", List.of(classes)),
                List.of(coremod));

        assertThat(partition.launchClasspath()).containsExactly(library);
        assertThat(partition.discoveryPath()).containsExactly(classes, coremod);
        assertThat(partition.discoveryArgument())
                .isEqualTo("-Dcrl.dev.extrapath=" + classes + File.pathSeparator + coremod);
    }

}
