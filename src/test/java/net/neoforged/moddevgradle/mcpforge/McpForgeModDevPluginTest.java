package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import net.neoforged.moddevgradle.AbstractProjectBuilderTest;
import net.neoforged.moddevgradle.internal.ExtractNatives;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import net.neoforged.nfrtgradle.NeoFormRuntimeExtension;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class McpForgeModDevPluginTest extends AbstractProjectBuilderTest {
    private static final String FORGE_VERSION = "1.12.2-14.23.5.2860";
    private static final String MCP_MAPPINGS = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip";

    private final McpForgeExtension extension;

    McpForgeModDevPluginTest() {
        project = ProjectBuilder.builder().build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);

        extension = ExtensionUtils.getExtension(project, "mcpForge", McpForgeExtension.class);
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.19-legacy");

        var java = ExtensionUtils.getExtension(project, "java", JavaPluginExtension.class);
        java.getToolchain().getLanguageVersion().set(JavaLanguageVersion.current());
    }

    @Test
    void forge1122UsesUserdev3AndConfiguredMcpMappings() {
        enableForge1122();

        var createArtifacts = project.getTasks().named("createMinecraftArtifacts", CreateMinecraftArtifacts.class).get();
        assertEquals("net.minecraftforge:forge:" + FORGE_VERSION + ":userdev3", createArtifacts.getNeoForgeArtifact().get());
        assertEquals(MCP_MAPPINGS, createArtifacts.getLegacyMcpMappings().get());
        assertEquals("1.12.2", extension.getMinecraftVersion());
    }

    @Test
    void forge1122ClientUsesLegacyRuntimeContract() throws IOException {
        var run = extension.getRuns().create("client");
        run.client();

        enableForge1122();
        var assetProperties = project.file("build/moddev/minecraft_assets.properties").toPath();
        Files.createDirectories(assetProperties.getParent());
        Files.writeString(assetProperties, "asset_index=test\nassets_root=assets\n");

        assertThat(run.getJvmArguments().get())
                .doesNotContain("--add-exports", "cpw.mods.bootstraplauncher/cpw.mods.bootstraplauncher=ALL-UNNAMED");
        assertThat(run.getSystemProperties().get())
                .containsEntry("fml.ignorePatchDiscrepancies", "true");
        assertThat(run.getEnvironment().get())
                .containsEntry("MCP_TO_SRG", project.file("build/moddev/artifacts/intermediateToNamed.srg").getAbsolutePath());
    }

    @Test
    void forge1122ClientExtractsVanillaNatives() {
        extension.getRuns().create("client").client();

        enableForge1122();

        var extractNatives = project.getTasks().named("extractClientNatives", ExtractNatives.class);
        assertThat(project.getTasks().named("prepareClientRun").get().getDependsOn())
                .contains(extractNatives);
        assertThat(extractNatives.get().getEnabledForRun().get()).isTrue();
        assertThat(extractNatives.get().getNativeLibraries().getFrom())
                .contains(project.getConfigurations().getByName("clientNativeLibraries"));
    }

    @Test
    void forgeRepositorySupportsJarOnlyLegacyArtifacts() {
        var forgeRepository = (MavenArtifactRepository) project.getRepositories().getByName("MinecraftForge");

        assertThat(forgeRepository.getMetadataSources().isMavenPomEnabled()).isTrue();
        assertThat(forgeRepository.getMetadataSources().isArtifactEnabled()).isTrue();
    }

    @Test
    void forge1122RejectsNeoFormRuntimeWithoutLegacyMcpSupport() {
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.18");

        var e = assertThrows(InvalidUserCodeException.class, this::enableForge1122);

        assertThat(e).hasMessageContaining("Forge 1.12.2 requires NeoFormRuntime with legacy MCP support");
        assertThat(e).hasMessageContaining("neoForge.neoFormRuntime.version");
        assertThat(e).hasMessageContaining("2.0.19-legacy");
    }

    private void enableForge1122() {
        extension.enable(settings -> {
            settings.setForgeVersion(FORGE_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        });
    }
}
