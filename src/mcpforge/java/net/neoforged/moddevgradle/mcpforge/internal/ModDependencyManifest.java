package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import org.gradle.api.GradleException;
import org.jetbrains.annotations.Nullable;

/**
 * The main manifest of a mod dependency artifact. This is the only place that opens one, so the questions asked of a
 * manifest cannot disagree about what an unreadable artifact means.
 */
final class ModDependencyManifest {
    private ModDependencyManifest() {}

    /**
     * Main manifest attributes of a dependency artifact, or {@code null} if it has none. Exploded outputs are read
     * from their {@code META-INF/MANIFEST.MF}, every other artifact is opened as a jar.
     */
    static @Nullable Attributes mainAttributes(File file) throws IOException {
        if (file.isDirectory()) {
            var manifestFile = file.toPath().resolve("META-INF").resolve("MANIFEST.MF");
            if (!Files.exists(manifestFile)) {
                return null;
            }
            try (var input = Files.newInputStream(manifestFile)) {
                return new Manifest(input).getMainAttributes();
            }
        }
        try (var jar = new JarFile(file)) {
            var manifest = jar.getManifest();
            return manifest == null ? null : manifest.getMainAttributes();
        }
    }

    /** Any inspection failure aborts the build instead of being answered with a guess. */
    static GradleException unreadable(File file, Exception cause) {
        return new GradleException("Failed to inspect the mod dependency " + file, cause);
    }
}
