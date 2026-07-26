package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.testfixtures.ProjectBuilder;
import org.jetbrains.gradle.ext.Gradle;
import org.junit.jupiter.api.Test;

class IntelliJIntegrationTest {
    @Test
    void isolatedClasspathRunUsesTheDelegatedGradleTask() {
        Project project = ProjectBuilder.builder().withName("fixture").build();
        project.getPlugins().apply(JavaPlugin.class);
        var run = project.getObjects().newInstance(
                net.neoforged.moddevgradle.dsl.RunModel.class,
                "client",
                project,
                List.of());

        Gradle configuration = IntelliJIntegration.createDelegatedGradleRunConfiguration(project, run);

        assertThat(configuration.getTaskNames()).containsExactly("runClient");
        assertThat(configuration.getProjectPath()).isEqualTo(project.getProjectDir().getAbsolutePath());
        assertThat(configuration.toMap().get("type")).isEqualTo("gradle");
    }
}
