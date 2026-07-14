package net.neoforged.moddevgradle.mcpforge.dsl;

import static org.assertj.core.api.Assertions.assertThat;

import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class McpForgeModdingSettingsTest {
    @Test
    void cleanroomVersionCanBeConfigured() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply("java");
        var settings = project.getObjects().newInstance(McpForgeModdingSettings.class);

        settings.setCleanroomVersion("0.5.17-alpha");

        assertThat(settings.getCleanroomVersion()).isEqualTo("0.5.17-alpha");
    }
}
