package net.neoforged.moddevgradle.internal;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.neoforged.moddevgradle.dsl.RunModel;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.internal.utils.FileUtils;
import net.neoforged.moddevgradle.internal.utils.OperatingSystem;
import net.neoforged.moddevgradle.internal.utils.StringUtils;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.jvm.toolchain.JavaToolchainService;

/**
 * Writes standalone start scripts to launch the game.
 * These scripts are useful for launching the game outside Gradle or the IDE, for example, from tools
 * like Renderdoc, NVidia NSight, Linux perf record and similar.
 */
abstract class CreateLaunchScriptTask extends DefaultTask {
    @Input
    abstract Property<String> getWorkingDirectory();

    @InputFile
    abstract Property<String> getVmArgsFile();

    /**
     * Set to {@link PrepareRun#getProgramArgsFile()}
     */
    @InputFile
    abstract Property<String> getProgramArgsFile();

    /**
     * This argument file is only used by the launch shell-scripts.
     */
    @OutputFile
    abstract RegularFileProperty getClasspathArgsFile();

    /**
     * A platform-specific script to launch this run configuration with directly from outside the IDE / Gradle.
     */
    @OutputFile
    abstract RegularFileProperty getLaunchScript();

    /**
     * Set to the desired Java runtime classpath.
     */
    @InputFiles
    @PathSensitive(PathSensitivity.ABSOLUTE)
    abstract ConfigurableFileCollection getRuntimeClasspath();

    @Input
    abstract Property<String> getDiscoveryArgument();

    /**
     * Whether the argument files should be expanded (inlined) into the launch script instead of being
     * referenced via {@code @argfile} parameters. This is needed for JVMs that cannot expand argfiles
     * themselves (before Java 9).
     */
    @Input
    abstract Property<Boolean> getExpandArgFiles();

    /**
     * @see RunModel#getEnvironment()
     */
    @Input
    abstract MapProperty<String, String> getEnvironment();

    /**
     * The asset properties written by NFRT, declared as an input file so this task never reads it before its producer ran.
     *
     * @see RunUtils#resolveAssetPlaceholders
     */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    abstract RegularFileProperty getAssetProperties();

    /**
     * The Java executable to run the game with.
     */
    @Input
    abstract Property<String> getJavaExecutable();

    @Inject
    protected abstract JavaToolchainService getJavaToolchainService();

    @Inject
    public CreateLaunchScriptTask() {
        // Get the projects java launcher to use for the shell script
        var java = ExtensionUtils.getExtension(getProject(), "java", JavaPluginExtension.class);
        getJavaExecutable().convention(getJavaToolchainService()
                .launcherFor(java.getToolchain())
                .map(javaLauncher -> javaLauncher.getExecutablePath().getAsFile().getAbsolutePath()));
        getExpandArgFiles().convention(false);
    }

    @TaskAction
    public void createScripts() throws IOException {
        writeClasspathArguments();
        if (!getLaunchScript().isPresent()) {
            return;
        }

        List<String> javaCommand;
        if (getExpandArgFiles().get()) {
            javaCommand = createInlinedJavaCommand(
                    getJavaExecutable().get(),
                    getClasspathArgsFile().get().getAsFile(),
                    new File(getVmArgsFile().get()),
                    getDiscoveryArgument().get(),
                    new File(getProgramArgsFile().get()));
        } else {
            javaCommand = createArgFileJavaCommand();
        }

        var os = OperatingSystem.current();
        var environment = RunUtils.resolveAssetPlaceholders(getEnvironment().get(), getAssetProperties());
        if (os == OperatingSystem.WINDOWS) {
            writeLaunchScriptForWindows(javaCommand, environment);
        } else {
            writeLaunchScriptForUnix(javaCommand, environment);
        }
    }

    /**
     * Builds a launch command that references the argument files via {@code @argfile} parameters,
     * leaving their expansion to the JVM. This keeps the command line short, which matters on Windows,
     * where batch scripts are limited to 8191 characters per line.
     */
    private List<String> createArgFileJavaCommand() {
        var javaCommand = new ArrayList<String>();
        javaCommand.add(getJavaExecutable().get());
        javaCommand.add("@" + getClasspathArgsFile().get().getAsFile().getAbsolutePath());
        javaCommand.add("@" + getVmArgsFile().get());
        javaCommand.add(getDiscoveryArgument().get());
        javaCommand.add(RunUtils.DEV_LAUNCH_MAIN_CLASS);
        javaCommand.add("@" + getProgramArgsFile().get());
        return javaCommand;
    }

    /**
     * Builds a launch command with the argument file contents inlined, for JVMs that cannot expand
     * {@code @argfiles} themselves (before Java 9).
     */
    private static List<String> createInlinedJavaCommand(
            String javaExecutable,
            File classpathArgsFile,
            File vmArgsFile,
            String modFoldersArgument,
            File programArgsFile) throws IOException {
        var javaCommand = new ArrayList<String>();
        javaCommand.add(javaExecutable);
        javaCommand.addAll(RunUtils.readVmArgFile(classpathArgsFile));
        javaCommand.addAll(RunUtils.readVmArgFile(vmArgsFile));
        javaCommand.add(modFoldersArgument);
        javaCommand.add(RunUtils.DEV_LAUNCH_MAIN_CLASS);
        javaCommand.addAll(RunUtils.readProgramArgFile(programArgsFile));
        return javaCommand;
    }

    /**
     * Writes a JVM argument file that would launch the JVM with the same classpath that
     * Gradle would launch it with.
     */
    private void writeClasspathArguments() throws IOException {
        if (!getClasspathArgsFile().isPresent()) {
            return;
        }

        var classpathFileList = getRuntimeClasspath().getFiles().stream()
                .map(File::getAbsolutePath)
                .collect(Collectors.joining(File.pathSeparator));

        var lines = List.of(
                "-classpath",
                RunUtils.escapeJvmArg(classpathFileList));

        FileUtils.writeLinesSafe(
                getClasspathArgsFile().get().getAsFile().toPath(),
                lines,
                // JVM expects default character set
                StringUtils.getNativeCharset());
    }

    private void writeLaunchScriptForWindows(List<String> javaCommand, Map<String, String> environment) throws IOException {
        var lines = new ArrayList<String>();
        Collections.addAll(lines,
                "@echo off",
                "setlocal",
                // Stackoverflow suggests this to save the current codepage so that we can restore it
                // https://stackoverflow.com/a/1427817
                "for /f \"tokens=2 delims=:.\" %%x in ('chcp') do set _codepage=%%x",
                // Switch encoding to Unicode, otherwise the next "cd" might not work with special chars
                "chcp 65001>nul");

        for (var entry : environment.entrySet()) {
            lines.add(writeWindowsEnvironmentVariable(entry));
        }

        Collections.addAll(lines,
                "cd " + getWorkingDirectory().get(),
                javaCommand.stream().map(this::escapeBatchScriptArg).collect(Collectors.joining(" ")),
                // When Minecraft crashed, pause to prevent the console from closing, making it harder to read the error
                "if not ERRORLEVEL 0 (" +
                        "  echo Minecraft failed with exit code %ERRORLEVEL%" +
                        "  pause" +
                        ")",
                // Restore original codepage
                "chcp %_codepage%>nul",
                "endlocal");

        FileUtils.writeStringSafe(
                getLaunchScript().get().getAsFile().toPath(),
                String.join("\r\n", lines),
                StandardCharsets.UTF_8);
    }

    private String escapeBatchScriptArg(String text) {
        text = text.replace("%", "%%");
        if (text.contains(" ")) {
            text = '"' + text + '"';
        }
        return text;
    }

    private static String writeWindowsEnvironmentVariable(Map.Entry<String, String> entry) {
        return "set \"" + escapeBatchEnvironmentValue(entry.getKey()) + "=" + escapeBatchEnvironmentValue(entry.getValue()) + "\"";
    }

    /**
     * Inside the quoted {@code set "K=V"} form, cmd does not treat {@code ^} as an escape character, and it does not act
     * on {@code & | < >} or on quotes either -- the quotes around the assignment already take care of them. All of those
     * therefore have to be written verbatim, and {@code %} is the only character left that needs doubling to survive the
     * batch parser.
     */
    private static String escapeBatchEnvironmentValue(String text) {
        return text.replace("%", "%%");
    }

    private void writeLaunchScriptForUnix(List<String> javaCommand, Map<String, String> environment) throws IOException {
        var lines = new ArrayList<String>();

        for (var entry : environment.entrySet()) {
            lines.add("export " + escapeShellArg(entry.getKey()) + "=" + escapeShellArg(entry.getValue()));
        }

        Collections.addAll(lines,
                "(cd " + escapeShellArg(getWorkingDirectory().get()) + "; exec "
                        + javaCommand.stream().map(this::escapeShellArg).collect(Collectors.joining(" ")) + ")");

        Path destination = getLaunchScript().get().getAsFile().toPath();
        FileUtils.writeStringSafe(
                destination,
                String.join("\n", lines),
                StandardCharsets.UTF_8);

        makeExecutable(destination);
    }

    private static void makeExecutable(Path destination) throws IOException {
        var permissionView = Files.getFileAttributeView(destination, PosixFileAttributeView.class);
        if (permissionView != null) {
            var perm = new HashSet<>(permissionView.readAttributes().permissions());
            if (perm.contains(PosixFilePermission.OWNER_READ)) {
                perm.add(PosixFilePermission.OWNER_EXECUTE);
            }
            if (perm.contains(PosixFilePermission.GROUP_READ)) {
                perm.add(PosixFilePermission.GROUP_EXECUTE);
            }
            if (perm.contains(PosixFilePermission.OTHERS_READ)) {
                perm.add(PosixFilePermission.OTHERS_EXECUTE);
            }
            permissionView.setPermissions(perm);
        }
    }

    private String escapeShellArg(String text) {
        return "'" + text.replace("'", "'\"'\"'") + "'";
    }
}
