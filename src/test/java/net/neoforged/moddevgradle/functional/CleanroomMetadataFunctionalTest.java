package net.neoforged.moddevgradle.functional;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.UnexpectedBuildFailure;
import org.junit.jupiter.api.Test;

class CleanroomMetadataFunctionalTest extends AbstractFunctionalTest {
    private static final List<String> NATIVE_CLASSIFIERS = List.of(
            "natives-windows",
            "natives-windows-arm64",
            "natives-windows-x86",
            "natives-linux",
            "natives-linux-arm64",
            "natives-linux-arm32",
            "natives-macos",
            "natives-macos-arm64");

    @Test
    void resolvesCleanroomVariantsFromStructuredMetadata() throws IOException {
        var repository = testProjectDir.toPath().resolve("repository");
        writeCleanroomArtifacts(repository, 2);
        var nativeClassifier = expectedNativeClassifier();

        writeGroovyBuildScript("""
                plugins {
                    id 'net.neoforged.moddev.mcpforge'
                }

                repositories {
                    clear()
                    maven { url = uri('{0}') }
                }

                configurations {
                    plainTextToSpeech {
                        canBeConsumed = false
                        canBeResolved = true
                        attributes {
                            attribute(
                                org.gradle.api.attributes.Usage.USAGE_ATTRIBUTE,
                                objects.named(org.gradle.api.attributes.Usage, org.gradle.api.attributes.Usage.JAVA_RUNTIME))
                        }
                    }
                }

                dependencies {
                    plainTextToSpeech 'com.mojang:text2speech:1.10.3'
                }

                java {
                    toolchain.languageVersion = JavaLanguageVersion.of(25)
                }

                neoFormRuntime.version = '2.0.41-legacy'

                mcpForge {
                    enable {
                        cleanroomVersion = '0.0.0-test'
                        mcpMappings = 'de.oceanlabs.mcp:mcp_config:1.12.2-test@zip'
                    }
                    runs {
                        client {
                            client()
                        }
                    }
                }

                tasks.register('verifyCleanroomMetadata') {
                    doLast {
                        def bundle = configurations.neoFormRuntimeDependenciesNeoForgeClasses.resolve()*.name
                        def sources = configurations.neoFormRuntimeDependenciesNeoForgeSources.resolve()*.name
                        def compile = configurations.neoFormRuntimeDependenciesCompileClasspath.resolve()*.name
                        def runtime = configurations.neoFormRuntimeDependenciesRuntimeClasspath.resolve()*.name
                        def natives = configurations.clientNativeLibraries.resolve()*.name
                        def directTextToSpeech = configurations.plainTextToSpeech.resolve()*.name
                        def obsoleteLibraries = [
                            'lwjgl-2.8.3.jar',
                            'lwjgl-platform-2.8.3.jar',
                            'lwjgl_util-2.8.3.jar',
                            'netty-all-4.1.9.Final.jar',
                            'oshi-core-1.1.jar',
                            'jutils-1.0.0.jar',
                            'patchy-1.3.9.jar',
                            'icu4j-core-mojang-51.2.jar',
                            'platform-3.4.0.jar'
                        ]
                        assert bundle.contains('cleanroom-0.0.0-test-userdev.jar')
                        assert sources == ['cleanroom-0.0.0-test-sources.jar']
                        assert compile.contains('lwjglx-1.0.0.jar')
                        assert !compile.contains('lwjglxx-1.1.21.jar')
                        assert compile.contains('lwjgl-3.4.1-unsafe.jar')
                        assert compile.contains('lwjgl-glfw-3.4.1.jar')
                        assert compile.contains('text2speech-1.10.3.jar')
                        assert compile.findAll { it.startsWith('text2speech-1.10.3-natives-') }.empty
                        assert !compile.contains('lwjgl-3.4.1.jar')
                        assert compile.findAll { it.contains('natives-') }.empty
                        assert runtime.contains('cleanroom-0.0.0-test-universal.jar')
                        assert runtime.contains('lwjglxx-1.1.21.jar')
                        assert runtime.contains('lwjgl-3.4.1-unsafe.jar')
                        assert runtime.contains('lwjgl-glfw-3.4.1.jar')
                        assert runtime.contains('text2speech-1.10.3.jar')
                        assert runtime.findAll { it.startsWith('text2speech-1.10.3-natives-') }.empty
                        assert runtime.contains('installer-flat-1.0.jar')
                        assert compile.intersect(obsoleteLibraries).empty
                        assert runtime.intersect(obsoleteLibraries).empty
                        assert !runtime.contains('lwjgl-3.4.1.jar')
                        assert runtime.findAll { it.contains('natives-') }.toSet() == [
                            'lwjgl-3.4.1-{1}.jar',
                            'lwjgl-glfw-3.4.1-{1}.jar'
                        ].toSet()
                        assert !runtime.contains('cleanroom-0.0.0-test.jar')
                        assert !runtime.contains('lwjglx-1.0.0.jar')
                        assert natives == ['text2speech-1.10.3-{1}.jar']
                        assert directTextToSpeech == ['text2speech-1.10.3.jar']
                    }
                }
                """, repository, nativeClassifier);

        var result = GradleRunner.create()
                .withPluginClasspath()
                .withProjectDir(testProjectDir)
                .withArguments("verifyCleanroomMetadata", "extractClientNatives")
                .build();

        assertThat(result.getOutput()).contains("BUILD SUCCESSFUL");
        assertThat(testProjectDir.toPath().resolve("run/natives/SAPIWrapper.dll")).hasContent("native");
    }

    @Test
    void rejectsUserdevSpecThatDoesNotMatchThePlatformProfile() throws IOException {
        var repository = testProjectDir.toPath().resolve("repository");
        writeCleanroomArtifacts(repository, 3);

        writeGroovyBuildScript("""
                plugins {
                    id 'net.neoforged.moddev.mcpforge'
                }
                repositories {
                    clear()
                    maven { url = uri('{0}') }
                }
                java.toolchain.languageVersion = JavaLanguageVersion.of(25)
                neoFormRuntime.version = '2.0.41-legacy'
                mcpForge {
                    enable {
                        cleanroomVersion = '0.0.0-test'
                        mcpMappings = 'de.oceanlabs.mcp:mcp_config:1.12.2-test@zip'
                    }
                }
                tasks.register('resolveRuntime') {
                    doLast {
                        configurations.neoFormRuntimeDependenciesRuntimeClasspath.resolve()
                    }
                }
                """, repository);

        var failure = org.junit.jupiter.api.Assertions.assertThrows(
                UnexpectedBuildFailure.class,
                () -> GradleRunner.create()
                        .withPluginClasspath()
                        .withProjectDir(testProjectDir)
                        .withArguments("resolveRuntime", "--stacktrace")
                        .build());

        assertThat(failure.getBuildResult().getOutput())
                .contains("Cleanroom userdev spec 3 does not match the resolved platform profile spec 2");
    }

    private void writeCleanroomArtifacts(Path repository, int userdevSpec) throws IOException {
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
                  "libraries": [
                    "example:runtime:1.0",
                    "org.lwjgl:lwjgl:3.4.1:unsafe",
                    "org.lwjgl:lwjgl-glfw:3.4.1",
                    "org.lwjgl.lwjgl:lwjgl-platform:2.8.3",
                    "net.java.jutils:jutils:1.0.0",
                    "com.mojang:patchy:1.3.9",
                    "net.java.dev.jna:platform:3.4.0",
                    "com.cleanroommc:lwjglx:1.0.0",
                    "com.cleanroommc:lwjglxx:1.1.21"
                  ],
                  "spec": %d
                }
                """.formatted(userdevSpec));
        var nativeLibraries = NATIVE_CLASSIFIERS.stream()
                .flatMap(classifier -> List.of("lwjgl", "lwjgl-glfw").stream()
                        .map(module -> "{\"name\":\"org.lwjgl:%s:3.4.1:%s\"}"
                                .formatted(module, classifier)))
                .toList();
        writeJar(moduleDir.resolve("cleanroom-" + version + "-installer.jar"), "version.json", """
                {"libraries": [
                  {"name": "example:runtime:1.0"},
                  {"name": "example:installer-flat:1.0"},
                  {"name": "com.mojang:text2speech:1.10.3"},
                  {
                    "name": "com.mojang:text2speech:1.10.3",
                    "natives": {
                      "windows": "natives-windows",
                      "linux": "natives-linux",
                      "osx": "natives-macos"
                    }
                  },
                  {"name": "org.lwjgl:lwjgl:3.4.1-unsafe"},
                  {"name": "org.lwjgl:lwjgl-glfw:3.4.1"},
                  {"name": "org.lwjgl.lwjgl:lwjgl:2.8.3"},
                  {"name": "org.lwjgl.lwjgl:lwjgl-platform:2.8.3"},
                  {"name": "org.lwjgl.lwjgl:lwjgl_util:2.8.3"},
                  {"name": "io.netty:netty-all:4.1.9.Final"},
                  {"name": "oshi-project:oshi-core:1.1"},
                  {"name": "net.java.jutils:jutils:1.0.0"},
                  {"name": "com.mojang:patchy:1.3.9"},
                  {"name": "com.ibm.icu:icu4j-core-mojang:51.2"},
                  {"name": "net.java.dev.jna:platform:3.4.0"},
                  {"name": "com.cleanroommc:lwjglx:1.0.0"},
                  %s
                ]}
                """.formatted(String.join(",\n", nativeLibraries)));

        writeSimpleModule(repository, "example", "runtime", "1.0");
        writeSimpleModule(repository, "com.mojang", "text2speech", "1.10.3");
        writeClassifierJar(repository, "com.mojang", "text2speech", "1.10.3", "natives-windows");
        writeClassifierJar(repository, "com.mojang", "text2speech", "1.10.3", "natives-linux");
        writeClassifierJar(repository, "com.mojang", "text2speech", "1.10.3", "natives-macos");
        writeModuleWithDependencies(
                repository,
                "example",
                "installer-flat",
                "1.0",
                List.of(
                        "org.lwjgl.lwjgl:lwjgl:2.8.3",
                        "org.lwjgl.lwjgl:lwjgl-platform:2.8.3",
                        "org.lwjgl.lwjgl:lwjgl_util:2.8.3",
                        "io.netty:netty-all:4.1.9.Final",
                        "oshi-project:oshi-core:1.1",
                        "net.java.jutils:jutils:1.0.0",
                        "com.mojang:patchy:1.3.9",
                        "com.ibm.icu:icu4j-core-mojang:51.2",
                        "net.java.dev.jna:platform:3.4.0"));
        writeSimpleModule(repository, "org.lwjgl.lwjgl", "lwjgl", "2.8.3");
        writeSimpleModule(repository, "org.lwjgl.lwjgl", "lwjgl-platform", "2.8.3");
        writeSimpleModule(repository, "org.lwjgl.lwjgl", "lwjgl_util", "2.8.3");
        writeSimpleModule(repository, "io.netty", "netty-all", "4.1.9.Final");
        writeSimpleModule(repository, "oshi-project", "oshi-core", "1.1");
        writeSimpleModule(repository, "net.java.jutils", "jutils", "1.0.0");
        writeSimpleModule(repository, "com.mojang", "patchy", "1.3.9");
        writeSimpleModule(repository, "com.ibm.icu", "icu4j-core-mojang", "51.2");
        writeSimpleModule(repository, "net.java.dev.jna", "platform", "3.4.0");
        writeSimpleModule(repository, "com.cleanroommc", "lwjglx", "1.0.0");
        writeSimpleModule(repository, "com.cleanroommc", "lwjglxx", "1.1.21");
        writeLwjglModule(repository, "lwjgl", true);
        writeLwjglModule(repository, "lwjgl-glfw", false);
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

    private void writeLwjglModule(Path repository, String name, boolean unsafe) throws IOException {
        var moduleDir = repository.resolve("org/lwjgl/" + name + "/3.4.1");
        writeText(moduleDir.resolve(name + "-3.4.1.pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>org.lwjgl</groupId><artifactId>%s</artifactId><version>3.4.1</version>
                </project>
                """.formatted(name));
        writeJar(moduleDir.resolve(name + "-3.4.1.jar"));
        if (unsafe) {
            writeJar(moduleDir.resolve(name + "-3.4.1-unsafe.jar"));
        }
        for (var classifier : NATIVE_CLASSIFIERS) {
            writeJar(moduleDir.resolve(name + "-3.4.1-" + classifier + ".jar"));
        }
    }

    private static String expectedNativeClassifier() {
        var osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        var os = osName.startsWith("windows")
                ? "windows"
                : osName.startsWith("linux") ? "linux" : "macos";
        var archName = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        var arch = switch (archName) {
            case "amd64", "x86_64", "x64" -> "";
            case "aarch64", "arm64" -> "-arm64";
            default -> throw new IllegalStateException("Unsupported test architecture: " + archName);
        };
        return "natives-" + os + arch;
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

    private void writeClassifierJar(
            Path repository,
            String group,
            String name,
            String version,
            String classifier) throws IOException {
        var moduleDir = repository.resolve(group.replace('.', '/') + "/" + name + "/" + version);
        writeJar(
                moduleDir.resolve(name + "-" + version + "-" + classifier + ".jar"),
                "SAPIWrapper.dll",
                "native");
    }

    private void writeModuleWithDependencies(
            Path repository,
            String group,
            String name,
            String version,
            List<String> dependencies) throws IOException {
        var moduleDir = repository.resolve(group.replace('.', '/') + "/" + name + "/" + version);
        var dependencyXml = dependencies.stream()
                .map(dependency -> dependency.split(":"))
                .map(parts -> """
                        <dependency>
                          <groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version>
                        </dependency>
                        """.formatted(parts[0], parts[1], parts[2]))
                .collect(java.util.stream.Collectors.joining());
        writeText(moduleDir.resolve(name + "-" + version + ".pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version>
                  <dependencies>
                    %s
                  </dependencies>
                </project>
                """.formatted(group, name, version, dependencyXml));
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
