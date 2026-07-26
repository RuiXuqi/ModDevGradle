package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.neoforged.moddevgradle.internal.utils.VersionCapabilitiesInternal;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.slf4j.event.Level;

class PrepareRunTest {
    @TempDir
    Path tempDir;

    @Test
    void treatsMissingLegacyRunTemplateCollectionsAsEmpty() throws Exception {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        Files.createDirectories(tempDir.resolve("build"));
        var configJson = tempDir.resolve("config.json");
        Files.writeString(configJson, """
                {
                  "runs": {
                    "client": {
                      "main": "net.minecraftforge.legacydev.MainClient",
                      "env": {
                        "assetIndex": "{asset_index}",
                        "MC_VERSION": "${MC_VERSION}"
                      }
                    }
                  }
                }
                """, StandardCharsets.UTF_8);

        var assetProperties = tempDir.resolve("assets.properties");
        Files.writeString(assetProperties, """
                asset_index=1.12
                assets_root=%s
                """.formatted(tempDir.resolve("assets")), StandardCharsets.ISO_8859_1);

        var task = project.getTasks().register("prepareClientRun", PrepareRun.class).get();
        task.getGameDirectory().set(project.getLayout().getProjectDirectory().dir("run"));
        task.getVmArgsFile().set(project.getLayout().getBuildDirectory().file("runVmArgs.txt"));
        task.getProgramArgsFile().set(project.getLayout().getBuildDirectory().file("runProgramArgs.txt"));
        task.getAssetProperties().set(assetProperties.toFile());
        task.getRunTypeTemplatesSource().from(configJson.toFile());
        task.getRunType().set("client");
        task.getSystemProperties().set(Map.of());
        task.getJvmArguments().set(java.util.List.of());
        task.getProgramArguments().set(java.util.List.of());
        task.getGameLogLevel().set(Level.INFO);
        task.getVersionCapabilities().set(VersionCapabilitiesInternal.ofMinecraftVersion("1.12.2"));

        task.prepareRun();

        assertThat(Files.readAllLines(task.getVmArgsFile().get().getAsFile().toPath()))
                .doesNotContainNull();
        assertThat(Files.readString(task.getProgramArgsFile().get().getAsFile().toPath()))
                .contains("net.minecraftforge.legacydev.MainClient");
    }

    @Test
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void addsXstartOnFirstThreadForMacOsClientRunsByDefault() throws Exception {
        var previousOsName = System.getProperty("os.name");
        System.setProperty("os.name", "Mac OS X");
        try {
            var task = createMacOsClientPrepareTask();

            task.prepareRun();

            assertThat(Files.readAllLines(task.getVmArgsFile().get().getAsFile().toPath()))
                    .contains("-XstartOnFirstThread");
        } finally {
            System.setProperty("os.name", previousOsName);
        }
    }

    @Test
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    void omitsXstartOnFirstThreadWhenSuppressedForMacOsClientRuns() throws Exception {
        var previousOsName = System.getProperty("os.name");
        System.setProperty("os.name", "Mac OS X");
        try {
            var task = createMacOsClientPrepareTask();
            task.getSuppressXStartOnFirstThread().set(true);

            task.prepareRun();

            assertThat(Files.readAllLines(task.getVmArgsFile().get().getAsFile().toPath()))
                    .doesNotContain("-XstartOnFirstThread");
        } finally {
            System.setProperty("os.name", previousOsName);
        }
    }

    private PrepareRun createMacOsClientPrepareTask() throws Exception {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        Files.createDirectories(tempDir.resolve("build"));
        var configJson = tempDir.resolve("config.json");
        Files.writeString(configJson, """
                {
                  "runs": {
                    "client": {
                      "main": "net.minecraftforge.legacydev.MainClient",
                      "env": {
                        "assetIndex": "{asset_index}",
                        "assetDirectory": "{assets_root}"
                      }
                    }
                  }
                }
                """, StandardCharsets.UTF_8);

        var assetProperties = tempDir.resolve("assets.properties");
        Files.writeString(assetProperties, """
                asset_index=1.12
                assets_root=%s
                """.formatted(tempDir.resolve("assets")), StandardCharsets.ISO_8859_1);

        var task = project.getTasks().register("prepareClientRun", PrepareRun.class).get();
        task.getGameDirectory().set(project.getLayout().getProjectDirectory().dir("run"));
        task.getVmArgsFile().set(project.getLayout().getBuildDirectory().file("runVmArgs.txt"));
        task.getProgramArgsFile().set(project.getLayout().getBuildDirectory().file("runProgramArgs.txt"));
        task.getAssetProperties().set(assetProperties.toFile());
        task.getRunTypeTemplatesSource().from(configJson.toFile());
        task.getRunType().set("client");
        task.getSystemProperties().set(Map.of());
        task.getJvmArguments().set(java.util.List.of());
        task.getProgramArguments().set(java.util.List.of());
        task.getGameLogLevel().set(Level.INFO);
        task.getVersionCapabilities().set(VersionCapabilitiesInternal.ofMinecraftVersion("1.12.2"));
        return task;
    }

    @Test
    void treatsGameDirectoryAsAnInput() throws Exception {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        var task = project.getTasks().register("prepareClientRun", PrepareRun.class).get();
        task.getGameDirectory().set(project.getLayout().getProjectDirectory().dir("run"));

        var inputProperties = task.getInputs().getProperties();

        assertThat(inputProperties)
                .containsKey("gameDirectoryPath");
        assertThat(inputProperties.get("gameDirectoryPath"))
                .isNotNull();
    }
}
