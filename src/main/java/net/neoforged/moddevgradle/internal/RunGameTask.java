package net.neoforged.moddevgradle.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import javax.inject.Inject;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * By extending JavaExec, we allow IntelliJ to automatically attach a debugger to the forked JVM, making
 * these runs easy and nice to work with.
 */
@DisableCachingByDefault
public abstract class RunGameTask extends JavaExec {
    @Classpath
    @InputFiles
    public abstract ConfigurableFileCollection getClasspathProvider();

    @Input
    public abstract MapProperty<String, String> getEnvironmentProperty();

    /**
     * The asset properties written by NFRT. Declared as an input file so that the asset placeholders that legacy run
     * templates use in their environment are only resolved once their producer has run.
     *
     * @see RunUtils#resolveAssetPlaceholders
     */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getAssetProperties();

    /**
     * Only set when the runtime JVM cannot expand {@code @argfiles} itself (before Java 9).
     * When present, the task reads the file and applies its contents as JVM arguments at execution time.
     */
    @InputFile
    @Optional
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getVmArgsFile();

    /**
     * Only set when the runtime JVM cannot expand {@code @argfiles} itself (before Java 9).
     * When present, the task reads the file and applies its contents as program arguments at execution time.
     */
    @InputFile
    @Optional
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getProgramArgsFile();

    @Internal
    public abstract DirectoryProperty getGameDirectory();

    @Inject
    public RunGameTask() {}

    @TaskAction
    public void exec() {
        // Create directory if needed
        var runDir = getGameDirectory().get().getAsFile();
        try {
            Files.createDirectories(runDir.toPath());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create run directory", e);
        }

        getEnvironment().putAll(RunUtils.resolveAssetPlaceholders(getEnvironmentProperty().get(), getAssetProperties()));

        classpath(getClasspathProvider());
        setWorkingDir(runDir);
        try {
            if (getVmArgsFile().isPresent()) {
                setJvmArgs(RunUtils.readVmArgFile(getVmArgsFile().get().getAsFile()));
            }
            if (getProgramArgsFile().isPresent()) {
                setArgs(RunUtils.readProgramArgFile(getProgramArgsFile().get().getAsFile()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read prepared run argument files", e);
        }
        super.exec();
    }
}
