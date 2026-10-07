package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.neoforged.moddevgradle.internal.utils.FileUtils;
import net.neoforged.moddevgradle.internal.utils.StringUtils;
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

        assertEquals(List.of("-Done=1", "two words", "escaped\\path"), RunUtils.readProgramArgFile(argFile.toFile()));
    }

    @Test
    void readsVmArgumentFileInTheEncodingItIsWrittenIn(@TempDir Path tempDir) throws Exception {
        var argFile = tempDir.resolve("vmArgs.txt");
        // Escaped rather than literal so this file stays ASCII: the bytes under test are what the encoding decides.
        var nonAsciiArgument = "-Dlog4j2.configurationFile=C:\\Benutzer\\Gr\u00fcn\\log4j2.xml";
        // Exactly how PrepareRunOrTest and CreateLaunchScriptTask write it: escaped, and in the encoding the JVM
        // expands the arg file in. Reading it back as UTF-8 mangles the argument on any host that is not UTF-8.
        FileUtils.writeLinesSafe(
                argFile, List.of(RunUtils.escapeJvmArg(nonAsciiArgument)), StringUtils.getNativeCharset());

        assertEquals(List.of(nonAsciiArgument), RunUtils.readVmArgFile(argFile.toFile()));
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

    @Test
    void resolvesAssetPlaceholdersInEnvironmentValues(@TempDir Path tempDir) throws Exception {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        var assetProperties = tempDir.resolve("assets.properties");
        Files.writeString(assetProperties, """
                asset_index=1.12
                assets_root=/game/assets
                """, StandardCharsets.ISO_8859_1);
        var environment = new LinkedHashMap<String, String>();
        environment.put("assetIndex", "{asset_index}");
        environment.put("assetDirectory", "{assets_root}");
        environment.put("MC_VERSION", "1.12.2");

        var resolved = RunUtils.resolveAssetPlaceholders(
                environment,
                project.getLayout().file(project.provider(assetProperties::toFile)));

        // The values are substituted in place, so the environment keeps the order the run model declared it in.
        assertThat(resolved).containsExactly(
                entry("assetIndex", "1.12"),
                entry("assetDirectory", "/game/assets"),
                entry("MC_VERSION", "1.12.2"));
    }

    @Test
    void keepsEnvironmentsWithoutAssetPlaceholdersWithoutReadingTheAssetProperties() {
        var project = ProjectBuilder.builder().build();
        var environment = Map.of("MC_VERSION", "1.12.2");
        var unreadable = project.getLayout().file(project.provider(() -> {
            throw new AssertionError("The asset properties must not be read without an asset placeholder");
        }));

        assertThat(RunUtils.resolveAssetPlaceholders(environment, unreadable)).isSameAs(environment);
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
        modFolders.getExcludesModOutputs().set(classpath.excludesModOutputs());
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
