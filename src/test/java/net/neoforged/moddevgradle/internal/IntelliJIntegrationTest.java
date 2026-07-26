package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.neoforged.moddevgradle.dsl.RunModel;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import org.gradle.api.Project;
import org.gradle.api.internal.project.ProjectInternal;
import org.gradle.api.plugins.ExtensionAware;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.plugins.ide.idea.model.IdeaModel;
import org.gradle.testfixtures.ProjectBuilder;
import org.jetbrains.gradle.ext.Application;
import org.jetbrains.gradle.ext.Gradle;
import org.jetbrains.gradle.ext.ProjectSettings;
import org.jetbrains.gradle.ext.RunConfigurationContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IntelliJIntegrationTest {
    @Test
    void isolatedClasspathRunUsesTheDelegatedGradleTask() {
        Project project = ProjectBuilder.builder().withName("fixture").build();
        project.getPlugins().apply(JavaPlugin.class);
        var run = project.getObjects().newInstance(RunModel.class, "client", project, List.of());

        Gradle configuration = IntelliJIntegration.createDelegatedGradleRunConfiguration(project, run);

        assertThat(configuration.getTaskNames()).containsExactly("runClient");
        assertThat(configuration.getProjectPath()).isEqualTo(project.getProjectDir().getAbsolutePath());
        assertThat(configuration.toMap().get("type")).isEqualTo("gradle");
    }

    @Test
    void configuresRunsFromTheExecutionProfileWithoutResolvingTheLauncher(@TempDir Path tempDir) {
        var project = ProjectBuilder.builder().withName("fixture").withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply(JavaPlugin.class);
        var integration = new IntelliJIntegration(project, Branding.MDG);
        var run = project.getObjects().newInstance(RunModel.class, "client", project, List.of());
        var prepareTask = project.getTasks().register("prepareClientRun", PrepareRun.class, task -> {
            task.getVmArgsFile().set(project.getLayout().getBuildDirectory().file("moddev/clientVmArgs.txt"));
            task.getProgramArgsFile().set(project.getLayout().getBuildDirectory().file("moddev/clientProgramArgs.txt"));
        });

        integration.configureRuns(
                Map.of(run, prepareTask),
                List.of(run),
                RunExecutionProfile.projectToolchain(RunClasspathProfile.modFolders()),
                project.<JavaLauncher>provider(() -> {
                    throw new AssertionError("The runtime launcher must not be resolved by the IntelliJ integration");
                }));
        ((ProjectInternal) project).evaluate();

        var ideaModel = project.getExtensions().getByType(IdeaModel.class);
        var settings = ((ExtensionAware) ideaModel.getProject()).getExtensions().getByType(ProjectSettings.class);
        var runConfigurations = ExtensionUtils.findExtension(
                (ExtensionAware) settings, "runConfigurations", RunConfigurationContainer.class);
        assertThat(runConfigurations).isNotNull();
        assertThat(runConfigurations.getByName("Client")).isInstanceOf(Application.class);
    }
}
