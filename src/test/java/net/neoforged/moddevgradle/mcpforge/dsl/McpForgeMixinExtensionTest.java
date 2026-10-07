package net.neoforged.moddevgradle.mcpforge.dsl;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Manifest;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import org.gradle.api.tasks.Sync;
import org.gradle.jvm.tasks.Jar;
import org.gradle.language.jvm.tasks.ProcessResources;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class McpForgeMixinExtensionTest {
    @TempDir
    Path tempDir;

    @Test
    void noMixinConfigsExposeNoEarlyResourcesOrLaunchPath() throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);

        var resources = tempDir.resolve("src/main/resources");
        Files.createDirectories(resources);
        Files.writeString(resources.resolve("ordinary-mod-resource.txt"), "ordinary\n");

        var earlyRunClasspath = mixin.getEarlyRunClasspath();
        var earlyResources = project.getTasks().named("prepareMixinRunResources", Sync.class).get();
        assertThat(earlyResources.getSource().getFiles()).isEmpty();
        assertThat(earlyRunClasspath.getFiles()).isEmpty();
    }

    @Test
    void generatedRefmapGoesIntoTheJarOnlyAndMixinConfigsAreWrittenToTheJarManifest() throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);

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
        mixin.getWriteConfigsToJarManifest().set(true);

        var jar = project.getTasks().named("jar", Jar.class).get();
        assertThat(jar.getSource().getFiles()).contains(refmap.toFile());
        // The refmap is SRG-named, so it must not reach anything a development run loads classes or resources from.
        var processResources = project.getTasks().named("processResources", ProcessResources.class).get();
        assertThat(processResources.getSource().getFiles()).doesNotContain(refmap.toFile());

        var earlyResources = project.getTasks().named("prepareMixinRunResources", Sync.class).get();
        assertThat(earlyResources.getSource().getFiles())
                .containsExactly(directConfig.toFile())
                .doesNotContain(refmap.toFile(), primaryConfig.toFile(), compatibilityConfig.toFile());
        assertThat(mixin.getEarlyRunClasspath().getFiles())
                .containsExactly(tempDir.resolve("build/mixin/run/main").toFile());

        var manifestFile = tempDir.resolve("MANIFEST.MF");
        jar.getManifest().writeTo(manifestFile.toFile());
        try (var input = Files.newInputStream(manifestFile)) {
            assertThat(new Manifest(input).getMainAttributes().getValue("MixinConfigs"))
                    .isEqualTo("mixins.direct.json");
        }
    }

    @Test
    void aRefmapTheAnnotationProcessorNeverWroteIsSkippedInsteadOfFailing() throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);

        // No file is created for it: the AP legitimately writes nothing when it finds no obfuscatable references.
        var refmap = mixin.add("example.refmap.json").get().getAsFile();

        var jar = project.getTasks().named("jar", Jar.class).get();
        assertThat(jar.getSource().getFiles()).doesNotContain(refmap);

        var earlyResources = project.getTasks().named("prepareMixinRunResources", Sync.class).get();
        assertThat(earlyResources.getSource().getFiles()).doesNotContain(refmap);
    }
}
