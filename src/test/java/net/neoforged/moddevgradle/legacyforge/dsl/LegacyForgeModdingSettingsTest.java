package net.neoforged.moddevgradle.legacyforge.dsl;

import static org.assertj.core.api.Assertions.assertThat;

import org.gradle.api.tasks.SourceSet;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class LegacyForgeModdingSettingsTest {
    /**
     * Unlike the MCP toolchain, the Forge/NeoForge binary-patch path can skip decompilation, so this plugin has to
     * keep offering the no-recompile option.
     */
    @Test
    void recompilationCanBeToggled() {
        var settings = newSettings();

        settings.setDisableRecompilation(true);
        assertThat(settings.isDisableRecompilation()).isTrue();

        settings.setDisableRecompilation(false);
        assertThat(settings.isDisableRecompilation()).isFalse();
    }

    @Test
    void settingsInheritedFromTheSharedTypeCanBeConfigured() {
        var settings = newSettings();

        settings.setForgeVersion("1.20.1-47.1.0");
        settings.setObfuscateJar(false);

        assertThat(settings.getForgeVersion()).isEqualTo("1.20.1-47.1.0");
        assertThat(settings.isObfuscateJar()).isFalse();
    }

    @Test
    void moddingIsEnabledForTheMainSourceSetByDefault() {
        var settings = newSettings();

        assertThat(settings.getEnabledSourceSets()).extracting(SourceSet::getName).containsExactly("main");
        assertThat(settings.isObfuscateJar()).isTrue();
    }

    private static LegacyForgeModdingSettings newSettings() {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply("java");
        return project.getObjects().newInstance(LegacyForgeModdingSettings.class);
    }
}
