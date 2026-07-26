package net.neoforged.moddevgradle.internal;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.neoforged.moddevgradle.dsl.ModModel;
import net.neoforged.moddevgradle.dsl.RunModel;
import net.neoforged.vsclc.BatchedLaunchWriter;
import net.neoforged.vsclc.attribute.ConsoleType;
import net.neoforged.vsclc.attribute.LocatorPathLike;
import net.neoforged.vsclc.attribute.PathLike;
import net.neoforged.vsclc.attribute.ShortCmdBehaviour;
import net.neoforged.vsclc.writer.WritingMode;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides integration with Eclipse Buildship and VSCode extensions based on it.
 */
final class VsCodeIntegration extends EclipseIntegration {
    private static final Logger LOG = LoggerFactory.getLogger(VsCodeIntegration.class);

    VsCodeIntegration(Project project, Branding branding) {
        super(project, branding);
    }

    @Override
    public void configureRuns(Map<RunModel, TaskProvider<PrepareRun>> prepareRunTasks,
            Iterable<RunModel> runs,
            RunExecutionProfile executionProfile,
            Provider<JavaLauncher> runtimeLauncher) {
        var classpath = executionProfile.classpath();
        // Only platforms that pin a fixed Java runtime version need to override the java executable used
        // by the VSCode Java debugger, since it defaults to the project toolchain anyway. For the default
        // project-toolchain profile we must neither resolve the launcher eagerly nor rewrite launch.json
        // (and thereby destroy user comments and formatting) after the batched writer is done with it.
        var injectJavaExec = !executionProfile.usesProjectToolchain();

        // Set up runs if running under buildship and in VS Code
        project.afterEvaluate(ignored -> {
            var launchWriter = new BatchedLaunchWriter(WritingMode.MODIFY_CURRENT);
            var javaExecutables = new LinkedHashMap<LaunchIdentity, String>();
            var javaExecutable = injectJavaExec
                    ? runtimeLauncher.get().getExecutablePath().getAsFile().getAbsolutePath()
                    : null;
            var eclipseProjectName = Objects.requireNonNullElse(eclipseModel.getProject().getName(), project.getName());

            for (var run : runs) {
                var prepareTask = prepareRunTasks.get(run).get();
                var runIdeName = run.getIdeName().get();
                var configurationName = configurationName(runIdeName, eclipseProjectName);
                if (addVscodeLaunchConfiguration(
                        project, run, prepareTask, launchWriter, classpath, configurationName, eclipseProjectName)
                        && injectJavaExec) {
                    javaExecutables.put(new LaunchIdentity(configurationName, eclipseProjectName), javaExecutable);
                }
            }

            try {
                launchWriter.writeToLatestJson(project.getRootDir().toPath());
                if (injectJavaExec) {
                    setJavaExecutables(
                            project.getRootDir().toPath().resolve(".vscode/launch.json"),
                            javaExecutables);
                }
            } catch (final IOException e) {
                throw new RuntimeException("Failed to write VSCode launch files", e);
            }
        });
    }

    private boolean addVscodeLaunchConfiguration(Project project,
            RunModel run,
            PrepareRun prepareTask,
            BatchedLaunchWriter launchWriter,
            RunClasspathProfile classpath,
            String configurationName,
            String eclipseProjectName) {
        if (!prepareTask.getEnabled()) {
            LOG.info("Not creating VSCode run {} since its prepare task {} is disabled", run, prepareTask);
            return false;
        }
        if (!shouldGenerateConfigFor(run)) {
            LOG.info("Not creating VSCode run {} since it's explicitly disabled", run);
            return false;
        }

        // If the user wants to run tasks before the actual execution, we attach them to autoBuildTasks
        // Missing proper support - https://github.com/microsoft/vscode-java-debug/issues/1106
        if (!run.getTasksBefore().isEmpty()) {
            eclipseModel.autoBuildTasks(run.getTasksBefore().toArray());
        }

        var modFoldersProvider = classpath.excludesModOutputs()
                ? RunUtils.getGradleModFoldersProvider(
                        project, run.getLoadedMods(), null, classpath, run.getSourceSet())
                : getModFoldersProvider(project, run.getLoadedMods(), null, classpath);
        if (classpath.excludesModOutputs()) {
            var sourceSets = new ArrayList<SourceSet>();
            sourceSets.add(run.getSourceSet().get());
            run.getLoadedMods().get().stream()
                    .map(ModModel::getModSourceSets)
                    .forEach(modSourceSets -> sourceSets.addAll(modSourceSets.get()));
            eclipseModel.autoBuildTasks(sourceSetBuildTasks(project, sourceSets).toArray());
        }
        var launchClasspath = classpath.excludesModOutputs()
                ? RunUtils.getLaunchClasspath(project, run.getSourceSet(), modFoldersProvider)
                : null;
        var configuration = launchWriter.createGroup("Mod Development - " + eclipseProjectName, WritingMode.REMOVE_EXISTING)
                .createLaunchConfiguration()
                .withName(configurationName)
                .withProjectName(eclipseProjectName)
                .withArguments(List.of(RunUtils.getArgFileParameter(prepareTask.getProgramArgsFile().get())))
                .withAdditionalJvmArgs(List.of(RunUtils.getArgFileParameter(prepareTask.getVmArgsFile().get()),
                        modFoldersProvider.getArgument()))
                .withEnvironmentVariables(RunUtils.replaceModClassesEnv(run, modFoldersProvider))
                .withMainClass(RunUtils.DEV_LAUNCH_MAIN_CLASS)
                .withShortenCommandLine(ShortCmdBehaviour.NONE)
                .withConsoleType(ConsoleType.INTERNAL_CONSOLE)
                .withCurrentWorkingDirectory(PathLike.ofNio(run.getGameDirectory().get().getAsFile().toPath()));
        if (classpath.excludesModOutputs()) {
            configuration.withClassPathsOverride(launchClasspath
                    .getFiles().stream()
                    .map(file -> LocatorPathLike.ofNio(file.toPath()))
                    .toList());
        }
        return true;
    }

    static List<TaskProvider<Task>> sourceSetBuildTasks(Project project, Iterable<SourceSet> sourceSets) {
        var uniqueSourceSets = new LinkedHashSet<SourceSet>();
        sourceSets.forEach(uniqueSourceSets::add);
        return uniqueSourceSets.stream()
                .map(sourceSet -> RunUtils.findSourceSetProject(project, sourceSet)
                        .getTasks().named(sourceSet.getClassesTaskName()))
                .toList();
    }

    static String configurationName(String runIdeName, String projectName) {
        var projectPrefix = projectName + " - ";
        return runIdeName.startsWith(projectPrefix) ? runIdeName : projectPrefix + runIdeName;
    }

    static void setJavaExecutables(Path launchJson, Map<LaunchIdentity, String> javaExecutables) throws IOException {
        if (javaExecutables.isEmpty()) {
            return;
        }

        final com.google.gson.JsonObject root;
        try (var reader = Files.newBufferedReader(launchJson, StandardCharsets.UTF_8)) {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        }
        var configurations = root.getAsJsonArray("configurations");
        if (configurations == null) {
            throw new IOException("VS Code launch file has no configurations array: " + launchJson);
        }
        for (var element : configurations) {
            var configuration = element.getAsJsonObject();
            var name = configuration.get("name");
            var projectName = configuration.get("projectName");
            if (name == null || projectName == null) {
                continue;
            }
            var javaExecutable = javaExecutables.get(new LaunchIdentity(name.getAsString(), projectName.getAsString()));
            if (javaExecutable != null) {
                configuration.addProperty("javaExec", javaExecutable);
            }
        }

        var json = new GsonBuilder().setPrettyPrinting().create().toJson(root) + System.lineSeparator();
        Files.writeString(launchJson, json, StandardCharsets.UTF_8);
    }

    record LaunchIdentity(String name, String projectName) {}
}
