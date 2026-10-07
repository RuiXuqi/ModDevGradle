package net.neoforged.moddevgradle.mcpforge.dsl;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import org.gradle.api.tasks.SourceSet;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class McpForgeModdingSettingsTest {
    @Test
    void cleanroomVersionCanBeConfigured() {
        var settings = newSettings();

        settings.setCleanroomVersion("0.5.17-alpha");

        assertThat(settings.getCleanroomVersion()).isEqualTo("0.5.17-alpha");
    }

    @Test
    void settingsInheritedFromTheSharedTypeCanBeConfigured() {
        var settings = newSettings();

        settings.setMcpVersion("1.12.2");
        settings.setObfuscateJar(false);

        assertThat(settings.getMcpVersion()).isEqualTo("1.12.2");
        assertThat(settings.isObfuscateJar()).isFalse();
    }

    @Test
    void moddingIsEnabledForTheMainSourceSetByDefault() {
        var settings = newSettings();

        assertThat(settings.getEnabledSourceSets()).extracting(SourceSet::getName).containsExactly("main");
        assertThat(settings.isObfuscateJar()).isTrue();
    }

    /**
     * The 1.12.2/MCP toolchain only supports the decompile+recompile path, so the no-recompile option must not be
     * reachable from the mcpforge {@code enable {}} block, neither on this type nor on the settings it shares with
     * the legacy Forge plugin.
     */
    @Test
    void recompilationCannotBeDisabled() {
        assertThat(McpForgeModdingSettings.class.getMethods())
                .extracting(Method::getName)
                .doesNotContain("isDisableRecompilation", "setDisableRecompilation");
    }

    private static McpForgeModdingSettings newSettings() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply("java");
        return project.getObjects().newInstance(McpForgeModdingSettings.class);
    }
}
