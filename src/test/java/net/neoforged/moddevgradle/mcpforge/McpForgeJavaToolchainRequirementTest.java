package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.gradle.api.InvalidUserCodeException;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.junit.jupiter.api.Test;

/**
 * Covers the one prerequisite a platform still checks while being enabled: Cleanroom 1.12.2 needs a Java 25 project
 * toolchain. The NeoFormRuntime version is not checked, because MDG defaults it to the build it was released against.
 */
class McpForgeJavaToolchainRequirementTest extends AbstractMcpForgeProjectTest {
    @Test
    void cleanroom1122RejectsAProjectToolchainBelowJava25() {
        setToolchainVersion(JavaLanguageVersion.of(17));

        var error = assertThrows(InvalidUserCodeException.class, () -> extension.enable(settings -> {
            settings.setCleanroomVersion(CLEANROOM_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        }));

        assertThat(error).hasMessageContaining("project Java toolchain to use Java 25 or newer");
    }
}
