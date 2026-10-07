package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.CRC32;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExtractDependencyAccessTransformersTest {
    @TempDir
    Path tempDir;

    @Test
    void removesRulesFromDependenciesThatAreNoLongerPresent() throws IOException {
        var dependency = createAtJar("dependency.jar", "dependency_at.cfg", "public example.Target field_1_name\n");
        var task = createTask();
        task.getDependencies().from(dependency);

        task.extract();
        assertThat(task.getOutputFile().get().getAsFile()).hasContent("public example.Target field_1_name\n");

        task.getDependencies().setFrom();
        task.extract();

        assertThat(task.getOutputFile().get().getAsFile()).hasContent("");
    }

    @Test
    void mergesAccessTransformersFromDependenciesWithTheSameFileName() throws IOException {
        var first = createAtJar(
                tempDir.resolve("first/dependency.jar"),
                "dependency_at.cfg",
                Map.of("dependency_at.cfg", "public example.Target field_1_first\n"));
        var second = createAtJar(
                tempDir.resolve("second/dependency.jar"),
                "dependency_at.cfg",
                Map.of("dependency_at.cfg", "public example.Target field_2_second\n"));
        var task = createTask();
        task.getDependencies().from(first, second);

        task.extract();

        assertThat(task.getOutputFile().get().getAsFile())
                .content()
                .contains("field_1_first", "field_2_second");
    }

    @Test
    void readsAllSpaceSeparatedFmlatNames() throws IOException {
        var dependency = createAtJar(
                tempDir.resolve("dependency.jar"),
                "first.cfg  second.cfg",
                Map.of(
                        "first.cfg", "public example.Target field_1_first\n",
                        "second.cfg", "public example.Target field_2_second\n"));
        var task = createTask();
        task.getDependencies().from(dependency);

        task.extract();

        assertThat(task.getOutputFile().get().getAsFile())
                .content()
                .contains("field_1_first", "field_2_second");
    }

    @Test
    void producesTheSameOutputWhenDependencyJarsAreRenamed() throws IOException {
        var firstA = createAtJar(
                tempDir.resolve("first/z.jar"), "a.cfg", Map.of("a.cfg", "public example.A\n"));
        var firstB = createAtJar(
                tempDir.resolve("first/a.jar"), "b.cfg", Map.of("b.cfg", "public example.B\n"));
        var secondA = createAtJar(
                tempDir.resolve("second/a.jar"), "a.cfg", Map.of("a.cfg", "public example.A\n"));
        var secondB = createAtJar(
                tempDir.resolve("second/z.jar"), "b.cfg", Map.of("b.cfg", "public example.B\n"));
        var task = createTask();
        task.getDependencies().from(firstA, firstB);
        task.extract();
        var beforeRename = Files.readString(task.getOutputFile().get().getAsFile().toPath());

        task.getDependencies().setFrom(secondA, secondB);
        task.extract();

        assertThat(task.getOutputFile().get().getAsFile()).hasContent(beforeRename);
    }

    @Test
    void separatesRulesWhenAnInputHasNoTrailingNewline() throws IOException {
        var dependency = createAtJar(
                tempDir.resolve("dependency.jar"),
                "first.cfg second.cfg",
                Map.of(
                        "first.cfg", "public example.First",
                        "second.cfg", "public example.Second"));
        var task = createTask();
        task.getDependencies().from(dependency);

        task.extract();

        assertThat(task.getOutputFile().get().getAsFile())
                .hasContent("public example.First\npublic example.Second\n");
    }

    @Test
    void failsWhenADeclaredAccessTransformerIsMissing() throws IOException {
        var dependency = createAtJar(
                tempDir.resolve("dependency.jar"),
                "missing.cfg",
                Map.of("present.cfg", "public example.Target field_1_present\n"));
        var task = createTask();
        task.getDependencies().from(dependency);

        assertThatThrownBy(task::extract)
                .isInstanceOf(InvalidUserCodeException.class)
                .hasMessageContaining("dependency.jar!META-INF/missing.cfg");
    }

    @Test
    void propagatesFailuresWhileReadingADeclaredAccessTransformer() throws IOException {
        var dependency = createCorruptAtJar();
        var task = createTask();
        task.getDependencies().from(dependency);

        assertThatThrownBy(task::extract).isInstanceOf(IOException.class);
    }

    @Test
    void propagatesFailuresWhileWritingTheMergedAccessTransformer() throws IOException {
        var dependency = createAtJar("dependency.jar", "dependency_at.cfg", "public example.Target\n");
        var task = createTask();
        Files.createDirectories(task.getOutputFile().get().getAsFile().toPath());
        task.getDependencies().from(dependency);

        assertThatThrownBy(task::extract).isInstanceOf(IOException.class);
    }

    @Test
    void ignoresFilesWithAJarExtensionThatAreNotZipArchives() throws IOException {
        var notAJar = tempDir.resolve("not-a-jar.jar");
        Files.writeString(notAJar, "plain text", StandardCharsets.UTF_8);
        var task = createTask();
        task.getDependencies().from(notAJar);

        task.extract();

        assertThat(task.getOutputFile().get().getAsFile()).hasContent("");
    }

    private ExtractDependencyAccessTransformers createTask() {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        var task = project.getTasks()
                .register("extractDependencyAccessTransformers", ExtractDependencyAccessTransformers.class)
                .get();
        task.getOutputFile().set(tempDir.resolve("output/merged.cfg").toFile());
        return task;
    }

    private Path createAtJar(String fileName, String atName, String content) throws IOException {
        return createAtJar(tempDir.resolve(fileName), atName, Map.of(atName, content));
    }

    private Path createAtJar(Path jar, String fmlAt, Map<String, String> accessTransformers) throws IOException {
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLAT", fmlAt);
        Files.createDirectories(jar.getParent());
        try (var output = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            for (var entry : accessTransformers.entrySet()) {
                output.putNextEntry(new JarEntry("META-INF/" + entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return jar;
    }

    private Path createCorruptAtJar() throws IOException {
        var content = "public example.Target field_1_corrupt\n".getBytes(StandardCharsets.UTF_8);
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLAT", "corrupt.cfg");
        var jar = tempDir.resolve("corrupt.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            var crc = new CRC32();
            crc.update(content);
            var entry = new JarEntry("META-INF/corrupt.cfg");
            entry.setMethod(JarEntry.STORED);
            entry.setSize(content.length);
            entry.setCompressedSize(content.length);
            entry.setCrc(crc.getValue());
            output.putNextEntry(entry);
            output.write(content);
            output.closeEntry();
        }

        var jarBytes = Files.readAllBytes(jar);
        var contentOffset = indexOf(jarBytes, content);
        var localHeaderOffset = lastIndexOf(jarBytes, new byte[] { 0x50, 0x4b, 0x03, 0x04 }, contentOffset);
        jarBytes[localHeaderOffset] = 0;
        Files.write(jar, jarBytes);
        return jar;
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (var i = 0; i <= haystack.length - needle.length; i++) {
            for (var j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        throw new IllegalStateException("Expected jar entry payload was not found");
    }

    private static int lastIndexOf(byte[] haystack, byte[] needle, int before) {
        outer:
        for (var i = before - needle.length; i >= 0; i--) {
            for (var j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        throw new IllegalStateException("Expected jar local header was not found");
    }
}
