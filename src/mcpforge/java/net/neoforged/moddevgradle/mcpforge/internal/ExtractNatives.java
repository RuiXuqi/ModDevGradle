package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ArchiveOperations;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.DuplicatesStrategy;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SkipWhenEmpty;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

@ApiStatus.Internal
@DisableCachingByDefault(because = "Extracted native libraries are runtime-specific and inexpensive to recreate")
public abstract class ExtractNatives extends DefaultTask {
    private final ArchiveOperations archiveOperations;
    private final FileSystemOperations fileSystemOperations;

    /**
     * The native jars to extract. Their file names are part of the contract, because that is what
     * {@link #getExtractionOverrides()} matches on, so they are fingerprinted rather than normalized away the way
     * {@code @Classpath} would.
     */
    @InputFiles
    @PathSensitive(PathSensitivity.NAME_ONLY)
    @SkipWhenEmpty
    public abstract ConfigurableFileCollection getNativeLibraries();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDirectory();

    @Input
    public abstract Property<Boolean> getEnabledForRun();

    /**
     * Platform-specific adjustments applied to individual native jars while extracting.
     * With no overrides configured, every jar is extracted as-is.
     */
    @Input
    public abstract ListProperty<ExtractionOverride> getExtractionOverrides();

    @Inject
    public ExtractNatives(ArchiveOperations archiveOperations, FileSystemOperations fileSystemOperations) {
        this.archiveOperations = archiveOperations;
        this.fileSystemOperations = fileSystemOperations;
        getEnabledForRun().convention(false);
    }

    @TaskAction
    public void extract() {
        var overrides = getExtractionOverrides().get();

        fileSystemOperations.delete(spec -> spec.delete(getOutputDirectory()));
        fileSystemOperations.copy(spec -> {
            spec.into(getOutputDirectory());
            spec.setDuplicatesStrategy(DuplicatesStrategy.EXCLUDE);
            for (var nativeLibrary : getNativeLibraries()) {
                var override = findOverride(overrides, nativeLibrary.getName());
                if (override != null) {
                    spec.from(archiveOperations.zipTree(nativeLibrary), copy -> copy.exclude(override.renames().keySet().toArray(String[]::new)));
                } else {
                    spec.from(archiveOperations.zipTree(nativeLibrary));
                }
            }
        });
        fileSystemOperations.copy(spec -> {
            spec.into(getOutputDirectory());
            for (var nativeLibrary : getNativeLibraries()) {
                var override = findOverride(overrides, nativeLibrary.getName());
                if (override != null && !override.secondPassIncludes().isEmpty()) {
                    spec.from(archiveOperations.zipTree(nativeLibrary), copy -> {
                        copy.include(override.secondPassIncludes());
                        // Gradle treats the first argument of rename(String, String) as a regex, so quote it
                        override.renames().forEach((source, target) -> copy.rename(Pattern.quote(source), target));
                    });
                }
            }
        });
    }

    @Nullable
    private static ExtractionOverride findOverride(List<ExtractionOverride> overrides, String jarFileName) {
        for (var override : overrides) {
            if (override.jarFileName().equals(jarFileName)) {
                return override;
            }
        }
        return null;
    }

    /**
     * Adjusts the extraction of a single native jar.
     * 
     * @param jarFileName        the file name of the native jar this override applies to
     * @param secondPassIncludes entries to extract in the second pass, overwriting first-pass results
     * @param renames            entry renames applied during the second pass; the keys are excluded from the first pass
     */
    public record ExtractionOverride(String jarFileName, List<String> secondPassIncludes, Map<String, String> renames) implements Serializable {}
}
