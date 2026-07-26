package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RunUtilsTest {
    @ParameterizedTest
    @CsvSource(textBlock = """
            ""|\\"\\"
            |
            a b|"a b"
            a" b|"a\\" b"
            a\\b|a\\\\b
            """, delimiter = '|')
    public void testEscape(String unescaped, String escaped) {
        escaped = escaped == null ? "" : escaped;
        unescaped = unescaped == null ? "" : unescaped;

        assertEquals(escaped, RunUtils.escapeJvmArg(unescaped));
    }

    @Test
    void readsPreparedArgumentFile(@TempDir Path tempDir) throws Exception {
        var argFile = tempDir.resolve("args.txt");
        Files.writeString(argFile, """
                # comment
                -Done=1
                "two words"
                escaped\\\\path

                """, StandardCharsets.UTF_8);

        assertEquals(List.of("-Done=1", "two words", "escaped\\path"), RunUtils.readArgFile(argFile.toFile()));
    }

    @Test
    void modFoldersLayoutKeepsTheRuntimeClasspath(@TempDir Path tempDir) {
        var fixture = createLayoutFixture(tempDir, RunClasspathProfile.modFolders());

        assertThat(fixture.launchClasspath().getFiles())
                .containsExactlyInAnyOrderElementsOf(java.util.stream.Stream.concat(
                        fixture.runtimeFiles().stream(), java.util.stream.Stream.of(fixture.earlyLaunchResources()))
                        .toList());
        assertThat(fixture.modFolders().getArgument())
                .isEqualTo("-Dfml.modFolders=test%%" + fixture.modClasses().getAbsolutePath()
                        + File.pathSeparator + "test%%" + fixture.modResources().getAbsolutePath());
    }

    @Test
    void isolatedLayoutSeparatesOnlyKnownModOutputs(@TempDir Path tempDir) {
        var fixture = createLayoutFixture(tempDir, RunClasspathProfile.isolated("test.discovery.path"));

        assertThat(fixture.launchClasspath().getFiles())
                .containsExactlyInAnyOrder(
                        fixture.dependencyJar(), fixture.unrelatedDirectory(), fixture.earlyLaunchResources())
                .doesNotContain(fixture.modClasses(), fixture.modResources(), fixture.runtimeModJar());
        assertThat(fixture.modFolders().getArgument())
                .isEqualTo("-Dtest.discovery.path=" + List.of(
                        fixture.modClasses(), fixture.modResources(), fixture.runtimeModJar())
                        .stream()
                        .map(File::getAbsolutePath)
                        .sorted()
                        .collect(java.util.stream.Collectors.joining(File.pathSeparator)));
    }

    private static LayoutFixture createLayoutFixture(Path tempDir, RunClasspathProfile classpath) {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(JavaPlugin.class);
        var sourceSet = project.getExtensions().getByType(SourceSetContainer.class).getByName("main");

        var modClasses = tempDir.resolve("mod-classes").toFile();
        var modResources = tempDir.resolve("mod-resources").toFile();
        var unrelatedDirectory = tempDir.resolve("unrelated-directory-dependency").toFile();
        var dependencyJar = tempDir.resolve("dependency.jar").toFile();
        var runtimeModJar = tempDir.resolve("runtime-mod.jar").toFile();
        var absentModJar = tempDir.resolve("absent-mod.jar").toFile();
        var earlyLaunchResources = tempDir.resolve("early-launch-resources").toFile();
        var runtimeFiles = List.of(modClasses, modResources, unrelatedDirectory, dependencyJar, runtimeModJar);
        sourceSet.setRuntimeClasspath(project.files(runtimeFiles));

        var modFolder = project.getObjects().newInstance(ModFolder.class);
        modFolder.getFolders().from(modClasses, modResources);
        var modFolders = project.getObjects().newInstance(ModFoldersProvider.class);
        modFolders.getModFolders().set(Map.of("test", modFolder));
        modFolders.getLayout().set(classpath.layout());
        modFolders.getDiscoveryProperty().set(classpath.discoveryProperty());
        modFolders.getAdditionalDiscoveryPaths().from(runtimeModJar, absentModJar);
        modFolders.getAdditionalLaunchPaths().from(earlyLaunchResources);
        modFolders.getRuntimeClasspath().from(sourceSet.getRuntimeClasspath());

        var launchClasspath = RunUtils.getLaunchClasspath(
                project,
                project.provider(() -> sourceSet),
                modFolders);
        return new LayoutFixture(
                runtimeFiles,
                modClasses,
                modResources,
                unrelatedDirectory,
                dependencyJar,
                runtimeModJar,
                earlyLaunchResources,
                modFolders,
                launchClasspath);
    }

    private record LayoutFixture(
            List<File> runtimeFiles,
            File modClasses,
            File modResources,
            File unrelatedDirectory,
            File dependencyJar,
            File runtimeModJar,
            File earlyLaunchResources,
            ModFoldersProvider modFolders,
            org.gradle.api.file.FileCollection launchClasspath) {}
}
