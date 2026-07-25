package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.neoforged.vsclc.BatchedLaunchWriter;
import net.neoforged.vsclc.writer.WritingMode;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.SourceSetContainer;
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
