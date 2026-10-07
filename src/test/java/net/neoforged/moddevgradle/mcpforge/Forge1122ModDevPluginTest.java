package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.internal.ExtractNatives;
import net.neoforged.moddevgradle.mcpforge.internal.PopulateForgeGradleMcpCache;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import org.gradle.api.tasks.SourceSet;
import org.junit.jupiter.api.Test;

/**
 * Covers what enabling Forge 1.12.2 wires up: the userdev3 artifact, the MCP mappings, the platform repositories, the
 * normalized Scala libraries on the compile classpath and the legacy client run contract.
 */
class Forge1122ModDevPluginTest extends AbstractMcpForgeProjectTest {
    @Test
    void forge1122UsesUserdev3AndConfiguredMcpMappings() {
        enableForge1122();

        var createArtifacts = project.getTasks().named("createMinecraftArtifacts", CreateMinecraftArtifacts.class).get();
        assertEquals("net.minecraftforge:forge:" + FORGE_VERSION + ":userdev3", createArtifacts.getNeoForgeArtifact().get());
        assertEquals(MCP_MAPPINGS, createArtifacts.getLegacyMcpMappings().get());
        assertEquals("1.12.2", extension.getMinecraftVersion());
    }

    @Test
    void forge1122CompileClasspathNormalizesObsoleteScalaLibraries() throws IOException {
        writeScalaFixtureModules();
        enableForge1122();

        var componentIds = project.getConfigurations()
                .getByName("neoFormRuntimeDependenciesCompileClasspath")
                .getIncoming()
                .getResolutionResult()
                .getAllComponents()
                .stream()
                .map(component -> component.getId().getDisplayName())
                .toList();

        assertThat(componentIds)
                .contains(
                        "org.scala-lang.modules:scala-parser-combinators_2.11:1.0.1",
                        "org.scala-lang.modules:scala-swing_2.11:1.0.1",
                        "org.scala-lang.modules:scala-xml_2.11:1.0.2",
                        "org.scala-lang:scala-library:2.11.1")
                .doesNotContain(
                        "org.scala-lang.plugins:scala-continuations-library_2.11:1.0.2_mc",
                        "org.scala-lang.plugins:scala-continuations-plugin_2.11.1:1.0.2_mc",
                        "org.scala-lang:scala-actors-migration_2.11:1.1.0",
                        "org.scala-lang:scala-parser-combinators_2.11:1.0.1",
                        "org.scala-lang:scala-swing_2.11:1.0.1",
                        "org.scala-lang:scala-xml_2.11:1.0.2");
    }

    @Test
    void forge1122ClientUsesLegacyRuntimeContract() {
        var run = extension.getRuns().create("client");
        run.client();

        enableForge1122();

        assertThat(run.getJvmArguments().get())
                .doesNotContain("--add-exports", "cpw.mods.bootstraplauncher/cpw.mods.bootstraplauncher=ALL-UNNAMED");
        assertThat(run.getSystemProperties().getting("fml.ignorePatchDiscrepancies").get()).isEqualTo("true");
        assertThat(run.getSystemProperties().keySet().get())
                .contains("mixin.env.refMapRemappingFile")
                .doesNotContain("java.library.path");
        assertThat(run.getEnvironment().get())
                .containsEntry("MCP_TO_SRG", project.file("build/moddev/artifacts/intermediateToNamed.srg").getAbsolutePath())
                .containsEntry("nativesDirectory", project.file("run/natives").getAbsolutePath())
                .containsEntry("assetIndex", "{asset_index}")
                .containsEntry("assetDirectory", "{assets_root}");
    }

    @Test
    void forge1122ClientExtractsVanillaNatives() {
        extension.getRuns().create("client").client();

        enableForge1122();

        var extractNatives = project.getTasks().named("extractClientNatives", ExtractNatives.class);
        assertThat(project.getRepositories().findByName("MinecraftMachina Apple Silicon LWJGL2")).isNotNull();
        assertThat(extractNatives.get().getExtractionOverrides().get())
                .containsExactly(new ExtractNatives.ExtractionOverride(
                        "lwjgl-platform-2.9.4-nightly-20150209-mmachina.2-natives-osx.jar",
                        List.of("liblwjgl.dylib", "openal.dylib"),
                        Map.of("liblwjgl.dylib", "liblwjgl.jnilib")));
        assertThat(project.getTasks().named("prepareClientRun").get().getDependsOn())
                .contains(extractNatives);
        assertThat(extractNatives.get().getEnabledForRun().get()).isTrue();
        assertThat(extractNatives.get().getNativeLibraries().getFrom())
                .contains(project.getConfigurations().getByName("clientNativeLibraries"));
        assertThat(project.getConfigurations().getByName("clientNativeLibraries").getDependencies())
                .anyMatch(dependency -> dependency.getGroup().equals("net.neoforged")
                        && dependency.getName().equals("minecraft-dependencies"));
    }

    @Test
    void forge1122ClientReadsMappingsFromTheForgeGradle2Cache() {
        var run = extension.getRuns().create("client");
        run.client();

        enableForge1122();

        var populate = project.getTasks()
                .named("populateForgeGradleMcpCache", PopulateForgeGradleMcpCache.class)
                .get();
        var cacheBase = populate.getCacheBaseDirectory().get().getAsFile();
        var srgToMcp = populate.getSrgToMcpOutput().get().getAsFile();

        // The properties describe the files the cache task declares, and travel through the run model so that both
        // Gradle and IDE runs see them and wait for the cache to have been populated.
        assertThat(run.getSystemProperties().get())
                .containsEntry("net.minecraftforge.gradle.GradleStart.csvDir", cacheBase.getAbsolutePath())
                .containsEntry("net.minecraftforge.gradle.GradleStart.srgDir", srgToMcp.getParentFile().getAbsolutePath())
                .containsEntry("net.minecraftforge.gradle.GradleStart.srg.srg-mcp", srgToMcp.getAbsolutePath());
        assertThat(preparedSystemProperties(run))
                .containsKey("net.minecraftforge.gradle.GradleStart.srg.mcp-srg");
    }

    @Test
    void forge1122ColocatesModResourcesWithTheClasses() {
        enableForge1122();

        // FML before 1.13 only reads a mod's resources from the source directory of its @Mod class.
        var main = ExtensionUtils.getSourceSets(project).getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        assertThat(main.getOutput().getResourcesDir())
                .isEqualTo(main.getJava().getDestinationDirectory().get().getAsFile());
    }

    @Test
    void forgeRepositorySupportsJarOnlyLegacyArtifacts() {
        enableForge1122();

        var forgeRepository = (MavenArtifactRepository) project.getRepositories()
                .getByName("MinecraftForge (artifact metadata)");

        assertThat(forgeRepository.getMetadataSources().isMavenPomEnabled()).isTrue();
        assertThat(forgeRepository.getMetadataSources().isArtifactEnabled()).isTrue();
    }
}
