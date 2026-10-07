package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;

import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import org.junit.jupiter.api.Test;

/**
 * Covers which mod dependency buckets the access transformer and coremod scans read, and which classpaths ask for
 * named mappings.
 */
class McpForgeModDependencyConfigurationsTest extends AbstractMcpForgeProjectTest {
    @Test
    void dependencyAccessTransformerScanIncludesEveryModDependencyBucket() {
        enableForge1122();

        assertThat(project.getConfigurations().getByName("mcpAccessTransformerScan").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .containsExactlyInAnyOrder(
                        "modImplementation",
                        "modRuntimeOnly",
                        "modCompileOnly",
                        "modApi",
                        "modCompileOnlyApi");
    }

    @Test
    void dependencyCoremodScanIncludesOnlyRuntimeModDependencyBuckets() {
        enableForge1122();

        assertThat(project.getConfigurations().getByName("mcpCoremodScan").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .containsExactlyInAnyOrder("modImplementation", "modRuntimeOnly", "modApi");
        assertThat(project.getConfigurations().getByName("mcpRuntimeModClasspath").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .containsExactlyInAnyOrder("modImplementation", "modRuntimeOnly", "modApi");
    }

    @Test
    void platformClasspathsRemainRawWhileOnlyModClasspathsRequestNamedMappings() {
        var configurations = project.getConfigurations();

        assertThat(configurations.getByName("compileClasspath").getAttributes().getAttribute(MinecraftMappings.ATTRIBUTE))
                .isNull();
        assertThat(configurations.getByName("runtimeClasspath").getAttributes().getAttribute(MinecraftMappings.ATTRIBUTE))
                .isNull();
        assertThat(configurations.getByName("mcpCompileModClasspath").getAttributes().getAttribute(MinecraftMappings.ATTRIBUTE)
                .getName())
                        .isEqualTo(MinecraftMappings.NAMED);
        assertThat(configurations.getByName("mcpRuntimeModClasspath").getAttributes().getAttribute(MinecraftMappings.ATTRIBUTE)
                .getName())
                        .isEqualTo(MinecraftMappings.NAMED);
        assertThat(configurations.getByName("implementation").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .doesNotContain("modImplementation");
        assertThat(configurations.getByName("apiElements").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .contains("modApi", "modCompileOnlyApi");
        assertThat(configurations.getByName("runtimeElements").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .contains("modImplementation", "modRuntimeOnly", "modApi");
    }
}
