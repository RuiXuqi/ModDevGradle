package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.neoforged.moddevgradle.legacyforge.internal.LegacyForgeModDevPlugin;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

/**
 * The MCP and legacy Forge toolchains cannot share a project, since both own the {@code mixin} and {@code obfuscation}
 * extensions. Applying the second one has to say so rather than failing on the extension name.
 */
class McpForgeAndLegacyForgePluginsAreExclusiveTest {
    @Test
    void applyingMcpForgeAfterLegacyForgeIsRejected() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(LegacyForgeModDevPlugin.class);

        assertThatThrownBy(() -> project.getPlugins().apply(McpForgeModDevPlugin.class))
                .rootCause()
                .isInstanceOf(InvalidUserCodeException.class)
                .hasMessageContaining("Another Forge modding plugin has already been applied");
    }

    @Test
    void applyingLegacyForgeAfterMcpForgeIsRejected() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);

        assertThatThrownBy(() -> project.getPlugins().apply(LegacyForgeModDevPlugin.class))
                .rootCause()
                .isInstanceOf(InvalidUserCodeException.class)
                .hasMessageContaining("Another Forge modding plugin has already been applied");
    }
}
