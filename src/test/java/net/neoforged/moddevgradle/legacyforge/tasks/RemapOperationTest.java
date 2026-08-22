package net.neoforged.moddevgradle.legacyforge.tasks;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RemapOperationTest {
    @TempDir
    Path tempDir;

    /**
     * The Mixin AP writes no mapping file when it finds nothing to obfuscate. Reobfuscation has to cope with that
     * instead of handing the remapping tool a path it cannot open.
     */
    @Test
    void mappingsTheAnnotationProcessorNeverWroteAreDropped() throws IOException {
        var gameMappings = Files.writeString(tempDir.resolve("namedToIntermediate.tsrg"), "tsrg2 left right\n").toFile();
        var missingMixinMappings = tempDir.resolve("testmod.refmap.json.mappings.tsrg").toFile();
        var directory = Files.createDirectory(tempDir.resolve("not-a-mapping-file")).toFile();

        assertThat(RemapOperation.existingMappings(List.of(gameMappings, missingMixinMappings, directory)))
                .containsExactly(gameMappings);
    }

    @Test
    void mappingsThatExistAreKeptInOrder() throws IOException {
        var first = Files.writeString(tempDir.resolve("first.tsrg"), "").toFile();
        var second = Files.writeString(tempDir.resolve("second.tsrg"), "").toFile();

        assertThat(RemapOperation.existingMappings(List.of(first, second))).containsExactly(first, second);
    }
}
