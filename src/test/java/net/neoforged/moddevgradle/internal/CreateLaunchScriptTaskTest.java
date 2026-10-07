package net.neoforged.moddevgradle.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CreateLaunchScriptTaskTest {
    @TempDir
    Path tempDir;

    @Test
    void writesWindowsEnvironmentVariablesWithCmdSafeSetSyntax() throws Exception {
        Method method = CreateLaunchScriptTask.class.getDeclaredMethod("writeWindowsEnvironmentVariable", Map.Entry.class);
        method.setAccessible(true);

        var escaped = (String) method.invoke(null, Map.entry("MCP_MAPPINGS", "C:\\Users\\A B\\map & 50% ^ data.zip"));

        // cmd acts on none of & ^ | < > inside the quoted set form, so escaping them there only leaves stray carets in
        // the value. % is the one character the batch parser still eats.
        assertThat(escaped)
                .isEqualTo("set \"MCP_MAPPINGS=C:\\Users\\A B\\map & 50%% ^ data.zip\"");
    }

    @Test
    void expandsJvmArgFilesForJava8CompatibleStandaloneLaunchScripts() throws Exception {
        var classpathArgs = tempDir.resolve("classpath.txt");
        var vmArgs = tempDir.resolve("vmargs.txt");
        var programArgs = tempDir.resolve("programargs.txt");
        Files.writeString(classpathArgs, "-classpath\n\"/tmp/libs/a.jar:/tmp/libs/b jar.jar\"\n");
        Files.writeString(vmArgs, "-XstartOnFirstThread\n-Dexample=value\n");
        Files.writeString(programArgs, "# Main Class\nnet.minecraftforge.legacydev.MainClient\n");

        var method = CreateLaunchScriptTask.class.getDeclaredMethod(
                "createInlinedJavaCommand",
                String.class,
                java.io.File.class,
                java.io.File.class,
                String.class,
                java.io.File.class);
        method.setAccessible(true);

        @SuppressWarnings("unchecked")
        var command = (java.util.List<String>) method.invoke(
                null,
                "/usr/bin/java",
                classpathArgs.toFile(),
                vmArgs.toFile(),
                "-Dfml.modFolders=mymod%%classes",
                programArgs.toFile());

        assertThat(command)
                .containsExactly(
                        "/usr/bin/java",
                        "-classpath",
                        "/tmp/libs/a.jar:/tmp/libs/b jar.jar",
                        "-XstartOnFirstThread",
                        "-Dexample=value",
                        "-Dfml.modFolders=mymod%%classes",
                        RunUtils.DEV_LAUNCH_MAIN_CLASS,
                        "net.minecraftforge.legacydev.MainClient")
                .noneMatch(argument -> argument.startsWith("@"));
    }

    @Test
    void referencesArgFilesWithoutInliningWhenArgFileExpansionIsDisabled() throws Exception {
        var project = org.gradle.testfixtures.ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply("java");

        var classpathArgs = tempDir.resolve("classpath.txt");
        var vmArgs = tempDir.resolve("vmargs.txt");
        var programArgs = tempDir.resolve("programargs.txt");
        Files.writeString(classpathArgs, "-classpath\n\"/tmp/libs/a.jar:/tmp/libs/b jar.jar\"\n");

        var task = project.getTasks().register("createLaunchScript", CreateLaunchScriptTask.class).get();
        task.getJavaExecutable().set("/usr/bin/java");
        task.getClasspathArgsFile().set(classpathArgs.toFile());
        task.getVmArgsFile().set(vmArgs.toString());
        task.getProgramArgsFile().set(programArgs.toString());
        task.getDiscoveryArgument().set("-Dfml.modFolders=mymod%%classes");

        var method = CreateLaunchScriptTask.class.getDeclaredMethod("createArgFileJavaCommand");
        method.setAccessible(true);

        @SuppressWarnings("unchecked")
        var command = (java.util.List<String>) method.invoke(task);

        assertThat(command)
                .containsExactly(
                        "/usr/bin/java",
                        "@" + classpathArgs.toFile().getAbsolutePath(),
                        "@" + vmArgs,
                        "-Dfml.modFolders=mymod%%classes",
                        RunUtils.DEV_LAUNCH_MAIN_CLASS,
                        "@" + programArgs)
                // The classpath must stay in the arg file: inlining it can exceed the 8191 character
                // command line limit of Windows batch files.
                .noneMatch(argument -> argument.contains("a.jar"));
    }

    @Test
    void resolvesAssetPlaceholdersInTheEnvironmentWhileWritingTheScript() throws Exception {
        var project = org.gradle.testfixtures.ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        project.getPlugins().apply("java");

        var assetProperties = tempDir.resolve("assets.properties");
        Files.writeString(assetProperties, "asset_index=1.12\nassets_root=/game/assets\n");

        var task = project.getTasks().register("createLaunchScript", CreateLaunchScriptTask.class).get();
        task.getJavaExecutable().set("/usr/bin/java");
        task.getWorkingDirectory().set(tempDir.resolve("run").toString());
        task.getClasspathArgsFile().set(tempDir.resolve("classpath.txt").toFile());
        task.getLaunchScript().set(tempDir.resolve("runClient.script").toFile());
        task.getVmArgsFile().set(tempDir.resolve("vmargs.txt").toString());
        task.getProgramArgsFile().set(tempDir.resolve("programargs.txt").toString());
        task.getDiscoveryArgument().set("-Dfml.modFolders=mymod%%classes");
        task.getEnvironment().set(Map.of("assetIndex", "{asset_index}", "assetDirectory", "{assets_root}"));
        task.getAssetProperties().set(assetProperties.toFile());

        task.createScripts();

        assertThat(Files.readString(task.getLaunchScript().get().getAsFile().toPath()))
                .contains("1.12", "/game/assets")
                .doesNotContain("{asset_index}", "{assets_root}");
    }
}
