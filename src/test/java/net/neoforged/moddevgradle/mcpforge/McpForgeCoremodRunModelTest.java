package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.junit.jupiter.api.Test;

/**
 * Covers how the coremods found on the project, on its mod dependencies and in the run configuration itself end up in
 * the {@code fml.coreMods.load} system property of the prepared run.
 */
class McpForgeCoremodRunModelTest extends AbstractMcpForgeProjectTest {
    @Test
    void forge1122CoremodsAreConfiguredOnTheSharedRunModel() throws IOException {
        project.getExtensions().getExtraProperties().set("coreModPluginPath", "project.CorePlugin");
        project.getDependencies().add("modApi", project.files(createCoremodJar("dependency.CorePlugin")));
        var run = extension.getRuns().create("client");
        run.client();
        run.systemProperty("fml.coreMods.load", "configured.CorePlugin");
        enableForge1122();

        assertThat(preparedSystemProperties(run))
                .containsEntry(
                        "fml.coreMods.load",
                        "dependency.CorePlugin,project.CorePlugin,configured.CorePlugin");
    }

    @Test
    void cleanroomProjectCoremodIsConfiguredOnTheSharedRunModel() throws IOException {
        project.getExtensions().getExtraProperties()
                .set("coreModPluginPath", "cleanroomtest.CleanroomCorePlugin");
        setToolchainVersion(JavaLanguageVersion.of(25));

        enableCleanroom();
        var run = extension.getRuns().create("server");
        run.server();

        assertThat(preparedSystemProperties(run))
                .containsEntry("fml.coreMods.load", "cleanroomtest.CleanroomCorePlugin");
    }
}
