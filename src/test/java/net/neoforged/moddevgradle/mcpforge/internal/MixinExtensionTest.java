package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Manifest;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import org.gradle.api.tasks.Sync;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.jvm.tasks.Jar;
import org.gradle.language.jvm.tasks.ProcessResources;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MixinExtensionTest {
    @TempDir
    Path tempDir;

    @Test
    void noMixinConfigsExposeNoEarlyResourcesOrLaunchPath() throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, MixinExtension.class);

        var resources = tempDir.resolve("src/main/resources");
        Files.createDirectories(resources);
        Files.writeString(resources.resolve("ordinary-mod-resource.txt"), "ordinary\n");

        var earlyRunClasspath = mixin.getEarlyRunClasspath();
        var earlyResources = project.getTasks().named("prepareMixinRunResources", Sync.class).get();
        assertThat(earlyResources.getSource().getFiles()).isEmpty();
        assertThat(earlyRunClasspath.getFiles()).isEmpty();
    }

    @Test
    void generatedRefmapIsAResourceAndMixinConfigsAreWrittenToTheJarManifest() throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, MixinExtension.class);

        var resources = tempDir.resolve("src/main/resources");
        Files.createDirectories(resources);
        var primaryConfig = resources.resolve("mixins.example.json");
        var compatibilityConfig = resources.resolve("mixins.compat.json");
        var directConfig = resources.resolve("mixins.direct.json");
        Files.writeString(primaryConfig, "{}\n");
        Files.writeString(compatibilityConfig, "{}\n");
        Files.writeString(directConfig, "{}\n");

        mixin.config("mixins.example.json");
        var refmap = mixin.add("example.refmap.json").get().getAsFile().toPath();
        // Stand in for a Mixin AP run that did find references to obfuscate.
        Files.createDirectories(refmap.getParent());
        Files.writeString(refmap, "{}\n");
        mixin.config("mixins.compat.json");
        mixin.getConfigs().set(List.of("mixins.direct.json"));
        mixin.enableMixinManifest();

        var compileJava = project.getTasks().named("compileJava", JavaCompile.class).get();
        var processResources = project.getTasks().named("processResources", ProcessResources.class).get();
        assertThat(processResources.getSource().getFiles()).contains(refmap.toFile());
        assertThat(processResources.getTaskDependencies().getDependencies(processResources))
                .extracting(task -> task.getName())
                .contains(compileJava.getName());

        var earlyResources = project.getTasks().named("prepareMixinRunResources", Sync.class).get();
        assertThat(earlyResources.getSource().getFiles())
                .containsExactlyInAnyOrder(refmap.toFile(), directConfig.toFile())
                .doesNotContain(primaryConfig.toFile(), compatibilityConfig.toFile());
        assertThat(earlyResources.getTaskDependencies().getDependencies(earlyResources))
                .extracting(task -> task.getName())
                .contains(compileJava.getName());
        assertThat(mixin.getEarlyRunClasspath().getFiles())
                .containsExactly(tempDir.resolve("build/mixin/run/main").toFile());

        var manifestFile = tempDir.resolve("MANIFEST.MF");
        project.getTasks().named("jar", Jar.class).get().getManifest().writeTo(manifestFile.toFile());
        try (var input = Files.newInputStream(manifestFile)) {
            assertThat(new Manifest(input).getMainAttributes().getValue("MixinConfigs"))
                    .isEqualTo("mixins.direct.json");
        }
    }

    @Test
    void aRefmapTheAnnotationProcessorNeverWroteIsSkippedInsteadOfFailing() throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, MixinExtension.class);

        // No file is created for it: the AP legitimately writes nothing when it finds no obfuscatable references.
        var refmap = mixin.add("example.refmap.json").get().getAsFile();

        var processResources = project.getTasks().named("processResources", ProcessResources.class).get();
        assertThat(processResources.getSource().getFiles()).doesNotContain(refmap);

        var earlyResources = project.getTasks().named("prepareMixinRunResources", Sync.class).get();
        assertThat(earlyResources.getSource().getFiles()).doesNotContain(refmap);
    }
}
