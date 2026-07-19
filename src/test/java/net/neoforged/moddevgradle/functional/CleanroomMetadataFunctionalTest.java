package net.neoforged.moddevgradle.functional;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;

class CleanroomMetadataFunctionalTest extends AbstractFunctionalTest {
    @Test
    void resolvesCleanroomVariantsFromStructuredMetadata() throws IOException {
        var repository = testProjectDir.toPath().resolve("repository");
        writeCleanroomArtifacts(repository);

        writeGroovyBuildScript("""
                plugins {
                    id 'net.neoforged.moddev.mcpforge'
                }

                repositories {
                    maven { url = uri('{0}') }
                }

                java {
                    toolchain.languageVersion = JavaLanguageVersion.of(25)
                }

                neoFormRuntime.version = '2.0.29-legacy'

                mcpForge {
                    enable {
                        cleanroomVersion = '0.0.0-test'
                        mcpMappings = 'de.oceanlabs.mcp:mcp_config:1.12.2-test@zip'
                    }
                }

                tasks.register('verifyCleanroomMetadata') {
                    doLast {
                        def bundle = configurations.neoFormRuntimeDependenciesNeoForgeClasses.resolve()*.name
                        def sources = configurations.neoFormRuntimeDependenciesNeoForgeSources.resolve()*.name
                        def compile = configurations.neoFormRuntimeDependenciesCompileClasspath.resolve()*.name
                        def runtime = configurations.neoFormRuntimeDependenciesRuntimeClasspath.resolve()*.name
                        assert bundle.contains('cleanroom-0.0.0-test-userdev.jar')
                        assert sources == ['cleanroom-0.0.0-test-sources.jar']
                        assert compile.contains('lwjglx-1.0.0.jar')
                        assert runtime.contains('cleanroom-0.0.0-test-universal.jar')
                        assert !runtime.contains('cleanroom-0.0.0-test.jar')
                        assert !runtime.contains('lwjglx-1.0.0.jar')
                    }
                }
                """, repository);

        var result = GradleRunner.create()
                .withPluginClasspath()
                .withProjectDir(testProjectDir)
                .withArguments("verifyCleanroomMetadata")
                .build();

        assertThat(result.getOutput()).contains("BUILD SUCCESSFUL");
    }

    private void writeCleanroomArtifacts(Path repository) throws IOException {
        var version = "0.0.0-test";
        var moduleDir = repository.resolve("com/cleanroommc/cleanroom/" + version);
        writeText(moduleDir.resolve("cleanroom-" + version + ".pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>com.cleanroommc</groupId><artifactId>cleanroom</artifactId><version>0.0.0-test</version>
                </project>
                """);
        writeJar(moduleDir.resolve("cleanroom-" + version + ".jar"));
        writeJar(moduleDir.resolve("cleanroom-" + version + "-universal.jar"));
        writeJar(moduleDir.resolve("cleanroom-" + version + "-sources.jar"));
        writeJar(moduleDir.resolve("cleanroom-" + version + "-userdev.jar"), "config.json", """
                {
                  "notchObf": true,
                  "mcp": "de.oceanlabs.mcp:mcp_config:1.12.2-test@zip",
                  "universal": "com.cleanroommc:cleanroom:0.0.0-test:universal@jar",
                  "sources": "com.cleanroommc:cleanroom:0.0.0-test:sources@jar",
                  "libraries": ["example:runtime:1.0"],
                  "spec": 2
                }
                """);
        writeJar(moduleDir.resolve("cleanroom-" + version + "-installer.jar"), "version.json", """
                {"libraries": [{"name": "example:runtime:1.0"}]}
                """);

        writeSimpleModule(repository, "example", "runtime", "1.0");
        writeSimpleModule(repository, "com.cleanroommc", "lwjglx", "1.0.0");
        var mcpDir = repository.resolve("de/oceanlabs/mcp/mcp_config/1.12.2-test");
        writeText(mcpDir.resolve("mcp_config-1.12.2-test.pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>de.oceanlabs.mcp</groupId><artifactId>mcp_config</artifactId><version>1.12.2-test</version>
                </project>
                """);
        writeJar(mcpDir.resolve("mcp_config-1.12.2-test.zip"), "config.json", """
                {"java_target": 8, "functions": {}, "libraries": {"joined": []}}
                """);
    }

    private void writeSimpleModule(Path repository, String group, String name, String version) throws IOException {
        var moduleDir = repository.resolve(group.replace('.', '/') + "/" + name + "/" + version);
        writeText(moduleDir.resolve(name + "-" + version + ".pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version>
                </project>
                """.formatted(group, name, version));
        writeJar(moduleDir.resolve(name + "-" + version + ".jar"));
    }

    private void writeText(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private void writeJar(Path file, String... entryAndContent) throws IOException {
        Files.createDirectories(file.getParent());
        try (var output = new ZipOutputStream(Files.newOutputStream(file))) {
            for (int i = 0; i < entryAndContent.length; i += 2) {
                output.putNextEntry(new ZipEntry(entryAndContent[i]));
                output.write(entryAndContent[i + 1].getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
    }
}
