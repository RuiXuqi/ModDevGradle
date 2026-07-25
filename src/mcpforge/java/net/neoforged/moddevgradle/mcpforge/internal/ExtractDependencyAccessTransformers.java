package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.zip.ZipException;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/**
 * Extracts Access Transformer {@code .cfg} files declared via the {@code FMLAT} manifest attribute in dependency jars.
 *
 * <p>FML's contract: a mod/coremod jar may carry {@code FMLAT: <space-separated cfg basenames>}, each at
 * {@code META-INF/<name>} inside the jar. Development runs do not discover ordinary classpath dependency jars as
 * FML mod candidates, so dependency ATs must be applied at build time. The extracted cfgs are fed into the
 * {@code accessTransformers} DataFileCollection so NFRT bakes them in via {@code --access-transformer}.
 *
 * <p>AT files use SRG member names. Their line endings are normalized and a missing final newline is added so files
 * can be merged without joining adjacent rules. NFRT renames SRG to MCP during recompilation.
 */
public abstract class ExtractDependencyAccessTransformers extends DefaultTask {
    private static final Attributes.Name FMLAT = new Attributes.Name("FMLAT");

    /** Raw mod dependency jars to scan for {@code FMLAT} declarations. */
    @InputFiles
    @PathSensitive(PathSensitivity.NONE)
    public abstract ConfigurableFileCollection getDependencies();

    /** File containing all dependency AT rules. */
    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void extract() throws IOException {
        var outputFile = getOutputFile().get().getAsFile().toPath();
        Files.createDirectories(outputFile.getParent());
        var extracted = new ArrayList<ExtractedAccessTransformer>();

        for (var file : getDependencies().getFiles()) {
            if (file == null || !file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                continue;
            }
            JarFile openedJar;
            try {
                openedJar = new JarFile(file, false);
            } catch (ZipException ignored) {
                // The configuration can contain non-jar files despite the extension; those are not AT candidates.
                continue;
            }
            try (var jar = openedJar) {
                var manifest = jar.getManifest();
                if (manifest == null) {
                    continue;
                }
                var atNames = manifest.getMainAttributes().getValue(FMLAT);
                if (atNames == null || atNames.isBlank()) {
                    continue;
                }
                for (var rawName : atNames.split(" ")) {
                    var atName = rawName.trim();
                    if (atName.isEmpty()) {
                        continue;
                    }
                    var entry = jar.getEntry("META-INF/" + atName);
                    if (entry == null) {
                        throw new IOException("Declared dependency AT not found: "
                                + file.getName() + "!META-INF/" + atName);
                    }
                    String content;
                    try (InputStream in = jar.getInputStream(entry)) {
                        content = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                                .replace("\r\n", "\n")
                                .replace('\r', '\n');
                        if (!content.isEmpty() && !content.endsWith("\n")) {
                            content += "\n";
                        }
                    }
                    extracted.add(new ExtractedAccessTransformer(atName, content));
                    getLogger().lifecycle("Extracted dependency AT '{}' from {}", atName, file.getName());
                }
            }
        }
        extracted.sort(Comparator.comparing(ExtractedAccessTransformer::atName)
                .thenComparing(ExtractedAccessTransformer::content));
        Files.writeString(
                outputFile,
                extracted.stream().map(ExtractedAccessTransformer::content).collect(Collectors.joining()),
                StandardCharsets.UTF_8);
    }

    private record ExtractedAccessTransformer(String atName, String content) {}
}
