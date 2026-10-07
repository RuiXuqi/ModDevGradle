package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModDependencyManifestTest {
    @TempDir
    Path tempDir;

    /** Unreadable artifacts fail the build instead of being guessed at. */
    @Test
    void unreadableArtifactFailsInsteadOfBeingGuessedAt() throws Exception {
        var jar = tempDir.resolve("broken.jar");
        Files.write(jar, new byte[] { 'n', 'o', 't', 'a', 'j', 'a', 'r' });

        assertThatThrownBy(() -> ModDiscovery.finds(jar.toFile()))
                .isInstanceOf(GradleException.class)
                .hasMessageContaining("broken.jar");
        assertThatThrownBy(() -> CoremodDeclaration.declaredBy(jar.toFile()))
                .isInstanceOf(GradleException.class)
                .hasMessageContaining("broken.jar");
    }
}
