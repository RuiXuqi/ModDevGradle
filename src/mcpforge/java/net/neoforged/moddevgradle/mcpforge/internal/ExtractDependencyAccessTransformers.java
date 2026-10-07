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
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.jetbrains.annotations.ApiStatus;

/**
 * Extracts Access Transformer {@code .cfg} files declared via the {@code FMLAT} manifest attribute in dependency jars.
 * Development runs do not discover classpath dependency jars as FML mod candidates, so their ATs have to be applied at
 * build time.
 */
@ApiStatus.Internal
public abstract class ExtractDependencyAccessTransformers extends DefaultTask {
    private static final Attributes.Name FMLAT = new Attributes.Name("FMLAT");

    /** Raw mod dependency jars to scan for {@code FMLAT} declarations. */
    @Classpath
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
            // FMLAT is a jar manifest attribute, so anything that is not a jar cannot declare one. The scan
            // configuration extends the user's mod dependency buckets verbatim, which may legitimately carry
            // directories or non-jar artifacts; refusing to build over those would punish the user for a file that
            // could never have contributed an AT in the first place.
            if (file == null || !file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                continue;
            }
            JarFile openedJar;
            try {
                openedJar = new JarFile(file, false);
            } catch (ZipException ignored) {
                // Same reasoning one step further in: a .jar that will not open as a zip is either not a zip at all or
                // is damaged, and this catch cannot tell the two apart. Staying silent is the right trade because a
                // genuinely damaged dependency jar fails loudly in compilation or at runtime anyway, whereas failing
                // here would turn any stray file on the scan classpath into a build error.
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
                        throw new InvalidUserCodeException("Mod dependency " + file.getName()
                                + " declares the access transformer " + file.getName() + "!META-INF/" + atName
                                + " in its FMLAT manifest attribute, but the jar does not contain that file. "
                                + "The dependency is broken: use a version that ships the declared access transformer, "
                                + "or report it to its author.");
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
