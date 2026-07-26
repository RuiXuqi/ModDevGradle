package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class RunExecutionProfileTest {
    @Test
    void fixedRuntimeJavaOverridesTheProjectToolchain() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(JavaPlugin.class);
        project.getExtensions().getByType(JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(17));

        var launcher = ModDevRunWorkflow.getRuntimeLauncher(
                project,
                new RunExecutionProfile(RunClasspathProfile.isolated("test.discovery.path"), 25));

        assertThat(launcher.get().getMetadata().getLanguageVersion())
                .isEqualTo(JavaLanguageVersion.of(25));
    }

    @Test
    void defaultRuntimeUsesTheProjectToolchain() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(JavaPlugin.class);
        project.getExtensions().getByType(JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(17));

        var launcher = ModDevRunWorkflow.getRuntimeLauncher(
                project,
                RunExecutionProfile.projectToolchain(RunClasspathProfile.modFolders()));

        assertThat(launcher.get().getMetadata().getLanguageVersion())
                .isEqualTo(JavaLanguageVersion.of(17));
    }
}
