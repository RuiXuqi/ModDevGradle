package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.jar.JarFile;
import org.gradle.api.GradleException;
import org.gradle.api.Project;

/**
 * Resolves platform metadata archives as plain artifacts at configuration time, so their content can be passed
 * to the metadata rules as parameters. Static-version artifacts stay in Gradle's dependency cache indefinitely,
 * unlike repository resources read from within a rule, which expire and re-download after 24 hours.
 */
final class MetadataBootstrap {
    private MetadataBootstrap() {}

    static String readArtifactEntry(Project project, String artifactNotation, String entryName) {
        var configuration = project.getConfigurations().detachedConfiguration(
                project.getDependencyFactory().create(artifactNotation));
        configuration.setTransitive(false);
        var files = configuration.resolve();
        if (files.size() != 1) {
            throw new GradleException("Expected exactly one file for " + artifactNotation + ", got " + files);
        }
        return readJarEntry(files.iterator().next(), entryName);
    }

    private static String readJarEntry(File jar, String entryName) {
        try (var jarFile = new JarFile(jar, false)) {
            var entry = jarFile.getEntry(entryName);
            if (entry == null) {
                throw new GradleException("Couldn't find " + entryName + " in " + jar);
            }
            try (var in = jarFile.getInputStream(entry)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new GradleException("Failed to read " + entryName + " from " + jar, e);
        }
    }
}
