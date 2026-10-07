package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.jar.Manifest;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeMixinExtension;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import org.gradle.jvm.tasks.Jar;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Covers where the declared mixin configs end up on Forge 1.12.2 and on Cleanroom, and where the plugin deliberately
 * leaves them alone: they are program arguments of the run, the {@code MixinConfigs} jar manifest attribute follows the
 * platform default unless the build overrides it, and the annotation processor dependencies stay the build's own choice.
 */
class McpForgeMixinWiringTest extends AbstractMcpForgeProjectTest {
    @Test
    void mixinAnnotationProcessorDependenciesAreLeftToTheBuild() {
        project.getDependencies().add("annotationProcessor", "org.spongepowered:mixin:0.8.5");

        // Helper dependencies for the annotation processor are the build's own choice.
        assertThat(project.getConfigurations().getByName("annotationProcessor").getIncoming().getDependencies())
                .extracting(dep -> dep.getGroup() + ":" + dep.getName() + ":" + dep.getVersion())
                .containsExactly("org.spongepowered:mixin:0.8.5");
    }

    @Test
    void forge1122MixinConfigsRemainProgramArguments() {
        var mixin = ExtensionUtils.getExtension(project, "mixin", McpForgeMixinExtension.class);
        mixin.config("mixins.example.json");
        var run = extension.getRuns().create("client");
        run.client();

        enableForge1122();

        assertThat(run.getProgramArguments().get()).containsSubsequence("--mixin.config", "mixins.example.json");
        assertThat(run.getSystemProperties().keySet().get()).doesNotContain("crl.dev.mixin");
    }

    @Test
    void forgeDoesNotWriteMixinConfigsToJarManifest() throws IOException {
        enableForge1122();
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);
        mixin.config("mixins.example.json");

        assertThat(mixinConfigsManifestAttribute()).isNull();
    }

    @Test
    void cleanroomWritesMixinConfigsToJarManifest() throws IOException {
        setToolchainVersion(JavaLanguageVersion.of(25));
        enableCleanroom();
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);
        mixin.config("mixins.example.json");

        assertThat(mixinConfigsManifestAttribute()).isEqualTo("mixins.example.json");
    }

    @Test
    void forgeWritesMixinConfigsToJarManifestWhenTheBuildTurnsItOn() throws IOException {
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);
        mixin.config("mixins.example.json");
        // Turned on before the platform default is applied, which a convention cannot overwrite.
        mixin.getWriteConfigsToJarManifest().set(true);

        enableForge1122();

        assertThat(mixinConfigsManifestAttribute()).isEqualTo("mixins.example.json");
    }

    @Test
    void cleanroomDoesNotWriteMixinConfigsToJarManifestWhenTheBuildTurnsItOff() throws IOException {
        setToolchainVersion(JavaLanguageVersion.of(25));
        enableCleanroom();
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, McpForgeMixinExtension.class);
        mixin.config("mixins.example.json");
        // Turned off after the platform default was applied: an explicit value wins over the convention either way.
        mixin.getWriteConfigsToJarManifest().set(false);

        assertThat(mixinConfigsManifestAttribute()).isNull();
    }

    private @Nullable String mixinConfigsManifestAttribute() throws IOException {
        var manifestFile = project.file("MANIFEST.MF");
        project.getTasks().named("jar", Jar.class).get().getManifest().writeTo(manifestFile);
        try (var input = Files.newInputStream(manifestFile.toPath())) {
            return new Manifest(input).getMainAttributes().getValue("MixinConfigs");
        }
    }
}
