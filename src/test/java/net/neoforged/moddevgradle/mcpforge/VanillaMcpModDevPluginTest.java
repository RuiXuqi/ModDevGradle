package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.internal.ExtractNatives;
import org.gradle.api.tasks.SourceSet;
import org.junit.jupiter.api.Test;

/**
 * Covers the vanilla MCP platform, which keeps the ForgeGradle 2 mapping cache and the native extraction, but none of
 * the legacy Forge runtime behavior.
 */
class VanillaMcpModDevPluginTest extends AbstractMcpForgeProjectTest {
    @Test
    void vanillaMcpPreservesFg2CacheAndNativeExtractionBehaviorWhenMappingsAreConfigured() throws IOException {
        var run = extension.getRuns().create("client");
        run.client();
        writeMcpConfigFixture("1.20.1");

        extension.enable(settings -> {
            settings.setMcpVersion("1.20.1");
            settings.setMcpMappings(MCP_MAPPINGS);
        });

        assertThat(project.getTasks().findByName("populateForgeGradleMcpCache")).isNotNull();
        assertThat(run.getSystemProperties().keySet().get()).doesNotContain("java.library.path");
        assertThat(project.getTasks().named("extractClientNatives", ExtractNatives.class)
                .get().getEnabledForRun().get())
                        .isTrue();
        // Colocating resources with classes is something FML before 1.13 demands; the vanilla platform has no loader
        // making that demand, so Gradle's own output layout is left alone.
        var main = ExtensionUtils.getSourceSets(project).getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        assertThat(main.getOutput().getResourcesDir())
                .isNotEqualTo(main.getJava().getDestinationDirectory().get().getAsFile());
    }
}
