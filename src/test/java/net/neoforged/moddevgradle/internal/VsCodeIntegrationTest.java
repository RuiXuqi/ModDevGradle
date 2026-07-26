package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonParser;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.neoforged.moddevgradle.dsl.RunModel;
import net.neoforged.vsclc.BatchedLaunchWriter;
import net.neoforged.vsclc.writer.WritingMode;
import org.gradle.api.Project;
import org.gradle.api.file.RegularFile;
import org.gradle.api.internal.project.ProjectInternal;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaInstallationMetadata;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VsCodeIntegrationTest {
    @Test
    void buildsEveryLoadedModSourceSetAcrossProjects(@TempDir Path tempDir) throws Exception {
        var rootDir = Files.createDirectory(tempDir.resolve("root"));
        var childDir = Files.createDirectory(rootDir.resolve("child"));
        var root = ProjectBuilder.builder().withProjectDir(rootDir.toFile()).build();
        var child = ProjectBuilder.builder()
                .withName("child")
                .withParent(root)
                .withProjectDir(childDir.toFile())
                .build();
        root.getPlugins().apply(JavaPlugin.class);
        child.getPlugins().apply(JavaPlugin.class);

        var rootSourceSets = root.getExtensions().getByType(SourceSetContainer.class);
        var main = rootSourceSets.getByName("main");
        var feature = rootSourceSets.create("feature");
        var childMain = child.getExtensions().getByType(SourceSetContainer.class).getByName("main");

        assertThat(VsCodeIntegration.sourceSetBuildTasks(root, List.of(main, feature, childMain, main)))
                .extracting(task -> task.get().getPath())
                .containsExactly(":classes", ":featureClasses", ":child:classes");
    }

    @Test
    void projectToolchainProfileNeitherInjectsJavaExecNorRewritesLaunchJson(@TempDir Path tempDir) throws Exception {
        var project = newProject(tempDir);
        var integration = new VsCodeIntegration(project, Branding.MDG);
        var run = newRun(project);
        var prepareTask = registerPrepareRunTask(project);

        integration.configureRuns(
                Map.of(run, prepareTask),
                List.of(run),
                RunExecutionProfile.projectToolchain(RunClasspathProfile.modFolders()),
                project.<JavaLauncher>provider(() -> {
                    throw new AssertionError("The runtime launcher must not be resolved when the project toolchain is used");
                }));
        ((ProjectInternal) project).evaluate();

        var content = Files.readString(tempDir.resolve(".vscode/launch.json"));
        var configurations = JsonParser.parseString(content).getAsJsonObject().getAsJsonArray("configurations");
        assertThat(configurations).hasSize(1);
        var configuration = configurations.get(0).getAsJsonObject();
        assertThat(configuration.get("name").getAsString()).isEqualTo("fixture - Client");
        assertThat(configuration.has("javaExec")).isFalse();
        // setJavaExecutables (the second, Gson-based rewrite) appends a trailing line separator, while the
        // BatchedLaunchWriter does not. The file must be left exactly as the batched writer wrote it.
        assertThat(content).doesNotEndWith("\n");
    }

    @Test
    void fixedJavaRuntimeProfileInjectsTheResolvedJavaExecutable(@TempDir Path tempDir) throws Exception {
        var project = newProject(tempDir);
        var integration = new VsCodeIntegration(project, Branding.MDG);
        var run = newRun(project);
        var prepareTask = registerPrepareRunTask(project);
        var javaExecutable = new File(project.getProjectDir(), "jdk8/bin/java");

        integration.configureRuns(
                Map.of(run, prepareTask),
                List.of(run),
                new RunExecutionProfile(RunClasspathProfile.modFolders(), 8),
                fixedLauncher(project, javaExecutable));
        ((ProjectInternal) project).evaluate();

        var content = Files.readString(tempDir.resolve(".vscode/launch.json"));
        var configurations = JsonParser.parseString(content).getAsJsonObject().getAsJsonArray("configurations");
        assertThat(configurations).hasSize(1);
        var configuration = configurations.get(0).getAsJsonObject();
        assertThat(configuration.get("name").getAsString()).isEqualTo("fixture - Client");
        assertThat(configuration.get("javaExec").getAsString()).isEqualTo(javaExecutable.getAbsolutePath());
        assertThat(content).endsWith(System.lineSeparator());
    }

    @Test
    void scopesCustomNamesSoTheWriterRetainsSameNamedRunsFromDifferentProjects(@TempDir Path tempDir) throws Exception {
        writeConfiguration(tempDir, "cleanroom", "Client");
        writeConfiguration(tempDir, "forge", "Client");
        var launchJson = tempDir.resolve(".vscode/launch.json");

        VsCodeIntegration.setJavaExecutables(launchJson, Map.of(
                new VsCodeIntegration.LaunchIdentity("cleanroom - Client", "cleanroom"), "C:\\Java25\\bin\\java.exe",
                new VsCodeIntegration.LaunchIdentity("forge - Client", "forge"), "C:\\Java8\\bin\\java.exe"));

        var configurations = JsonParser.parseString(Files.readString(launchJson))
                .getAsJsonObject()
                .getAsJsonArray("configurations");
        assertThat(configurations).hasSize(2);
        assertThat(configurations)
                .extracting(element -> element.getAsJsonObject().get("name").getAsString())
                .containsExactly("cleanroom - Client", "forge - Client");
        assertThat(configurations)
                .extracting(element -> element.getAsJsonObject().get("javaExec").getAsString())
                .containsExactly("C:\\Java25\\bin\\java.exe", "C:\\Java8\\bin\\java.exe");
    }

    @Test
    void writesTheResolvedJavaExecutableWithoutChangingOtherConfigurations(@TempDir Path tempDir) throws Exception {
        var launchJson = tempDir.resolve("launch.json");
        Files.writeString(launchJson, """
                {
                  "version": "0.2.0",
                  "configurations": [
                    {"name": "Client", "projectName": "cleanroom", "type": "java", "mainClass": "example.Main"},
                    {"name": "Client", "projectName": "forge", "type": "java", "custom": true},
                    {"name": "Other", "type": "java", "custom": true}
                  ]
                }
                """);

        VsCodeIntegration.setJavaExecutables(
                launchJson,
                Map.of(new VsCodeIntegration.LaunchIdentity("Client", "cleanroom"), "C:\\Java25\\bin\\java.exe"));

        var root = JsonParser.parseString(Files.readString(launchJson)).getAsJsonObject();
        var configurations = root.getAsJsonArray("configurations");
        assertThat(configurations.get(0).getAsJsonObject().get("javaExec").getAsString())
                .isEqualTo("C:\\Java25\\bin\\java.exe");
        assertThat(configurations.get(1).getAsJsonObject().has("javaExec")).isFalse();
        assertThat(configurations.get(1).getAsJsonObject().get("custom").getAsBoolean()).isTrue();
        assertThat(configurations.get(2).getAsJsonObject().has("javaExec")).isFalse();
        assertThat(configurations.get(2).getAsJsonObject().get("custom").getAsBoolean()).isTrue();
    }

    private static Project newProject(Path projectDir) {
        var project = ProjectBuilder.builder().withName("fixture").withProjectDir(projectDir.toFile()).build();
        project.getPlugins().apply(JavaPlugin.class);
        return project;
    }

    private static RunModel newRun(Project project) {
        return project.getObjects().newInstance(RunModel.class, "client", project, List.of());
    }

    private static TaskProvider<PrepareRun> registerPrepareRunTask(Project project) {
        return project.getTasks().register("prepareClientRun", PrepareRun.class, task -> {
            task.getVmArgsFile().set(project.getLayout().getBuildDirectory().file("moddev/clientVmArgs.txt"));
            task.getProgramArgsFile().set(project.getLayout().getBuildDirectory().file("moddev/clientProgramArgs.txt"));
        });
    }

    private static Provider<JavaLauncher> fixedLauncher(Project project, File javaExecutable) {
        return project.provider(() -> new JavaLauncher() {
            @Override
            public JavaInstallationMetadata getMetadata() {
                throw new UnsupportedOperationException("Not required by the VSCode integration");
            }

            @Override
            public RegularFile getExecutablePath() {
                return () -> javaExecutable;
            }
        });
    }

    private static void writeConfiguration(Path projectRoot, String projectName, String runIdeName) throws Exception {
        var writer = new BatchedLaunchWriter(WritingMode.MODIFY_CURRENT);
        writer.createGroup("Mod Development - " + projectName, WritingMode.REMOVE_EXISTING)
                .createLaunchConfiguration()
                .withName(VsCodeIntegration.configurationName(runIdeName, projectName))
                .withProjectName(projectName)
                .withMainClass("example.Main");
        writer.writeToLatestJson(projectRoot);
    }
}
