package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class RunExecutionProfileTest {
    /**
     * Toolchain resolution needs a JDK that is actually installed, and ProjectBuilder projects have no auto-download
     * resolver, so both tests aim at the JVM running them rather than at a version the machine may not have.
     */
    private static final JavaLanguageVersion CURRENT_JAVA = JavaLanguageVersion.of(Runtime.version().feature());

    @Test
    void fixedRuntimeJavaOverridesTheProjectToolchain() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(JavaPlugin.class);
        // No toolchain can satisfy Java 1, so resolving a launcher at all is proof the profile's version won.
        project.getExtensions().getByType(JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(1));

        var launcher = ModDevRunWorkflow.getRuntimeLauncher(
                project,
                new RunExecutionProfile(RunClasspathProfile.isolated("test.discovery.path"), CURRENT_JAVA.asInt()));

        assertThat(launcher.get().getMetadata().getLanguageVersion())
                .isEqualTo(CURRENT_JAVA);
    }

    @Test
    void defaultRuntimeUsesTheProjectToolchain() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(JavaPlugin.class);
        project.getExtensions().getByType(JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(CURRENT_JAVA);

        var launcher = ModDevRunWorkflow.getRuntimeLauncher(
                project,
                RunExecutionProfile.projectToolchain(RunClasspathProfile.modFolders()));

        assertThat(launcher.get().getMetadata().getLanguageVersion())
                .isEqualTo(CURRENT_JAVA);
    }
}
