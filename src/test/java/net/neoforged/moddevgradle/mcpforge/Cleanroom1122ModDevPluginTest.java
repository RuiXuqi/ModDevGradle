package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import net.neoforged.moddevgradle.internal.PrepareRun;
import net.neoforged.moddevgradle.internal.RunGameTask;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeMixinExtension;
import net.neoforged.moddevgradle.mcpforge.internal.ExtractNatives;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import net.neoforged.nfrtgradle.DownloadAssets;
import org.gradle.api.attributes.Usage;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.junit.jupiter.api.Test;

/**
 * Covers how Cleanroom 1.12.2 enters the shared MCP model: it reuses the artifacts, repositories and runs of the MCP
 * platform, but none of the Forge compatibility behavior (no ForgeGradle cache, no LWJGL2 overrides, native discovery).
 */
class Cleanroom1122ModDevPluginTest extends AbstractMcpForgeProjectTest {
    @Test
    void cleanroom1122EntersTheSharedMcpModelWithoutForgeCompatibilityBehavior() throws IOException {
        var run = extension.getRuns().create("client");
        run.client();
        setToolchainVersion(JavaLanguageVersion.of(25));

        enableCleanroom();

        var createArtifacts = project.getTasks().named("createMinecraftArtifacts", CreateMinecraftArtifacts.class).get();
        assertThat(createArtifacts.getNeoForgeArtifact().get())
                .isEqualTo("com.cleanroommc:cleanroom:" + CLEANROOM_VERSION + ":userdev");
        assertThat(createArtifacts.getLegacyMcpMappings().get()).isEqualTo(MCP_MAPPINGS);
        assertThat(createArtifacts.getAdditionalResults().get())
                .containsEntry(
                        "namedToIntermediaryMappingSrg",
                        project.file("build/moddev/artifacts/namedToIntermediate.srg"));
        assertThat(createArtifacts.getAdditionalRepositories().get()).containsExactly(
                "https://repo.maven.apache.org/maven2/",
                "https://libraries.minecraft.net/",
                "https://maven.minecraftforge.net/",
                "https://repo.cleanroommc.com/releases",
                "https://maven.arcseekers.com/releases");
        assertThat(createArtifacts.getToolsJavaExecutable().get())
                .isEqualTo(createArtifacts.getJavaExecutable().get());
        assertThat(project.getTasks().named("downloadAssets", DownloadAssets.class)
                .get().getJavaExecutable().get())
                        .isEqualTo(createArtifacts.getJavaExecutable().get());
        assertThat(extension.getMinecraftVersion()).isEqualTo("1.12.2");
        assertThat(project.getTasks().findByName("populateForgeGradleMcpCache")).isNull();
        assertThat(run.getEnvironment().get())
                .containsEntry("FORGE_GROUP", "com.cleanroommc")
                .containsEntry("FORGE_VERSION", "14.23.5.2864")
                .containsEntry("assetIndex", "{asset_index}")
                .containsEntry("assetDirectory", "{assets_root}")
                .containsEntry(
                        "MCP_TO_SRG",
                        project.file("build/moddev/artifacts/intermediateToNamed.tsrg").getAbsolutePath())
                .containsEntry(
                        "MCP_MAPPINGS",
                        project.file("build/moddev/artifacts/intermediateToNamed.zip").getAbsolutePath());
        assertThat(run.getSystemProperties().getting("mixin.env.refMapRemappingFile").get())
                // SRG, not TSRG: Mixin cannot read TSRG, and this file only exists to let a run ignore the refmaps of
                // dependency mods.
                .isEqualTo(project.file("build/moddev/artifacts/intermediateToNamed.srg").getAbsolutePath());
        assertThat(run.getSystemProperties().getting("java.library.path").get())
                .isEqualTo(expectedNativeLibraryPath());
        assertThat(project.getRepositories().findByName("MinecraftMachina Apple Silicon LWJGL2")).isNull();
        assertThat(project.getRepositories().findByName("MavenRepo")).isNotNull();
        assertThat(project.getRepositories().findByName("Cleanroom Releases")).isNotNull();
        assertThat(project.getRepositories().findByName("Arcseekers Releases")).isNotNull();
        var repositoryNames = project.getRepositories().stream().map(repository -> repository.getName()).toList();
        assertThat(repositoryNames.indexOf("MavenRepo"))
                .isLessThan(repositoryNames.indexOf("Mojang Minecraft Libraries"));
        assertThat(project.getTasks().named("prepareClientRun", PrepareRun.class)
                .get().getSuppressXStartOnFirstThread().get())
                        .isFalse();
        assertThat(project.getTasks().named("extractClientNatives", ExtractNatives.class)
                .get().getExtractionOverrides().get())
                        .isEmpty();
        assertThat(project.getTasks().named("extractClientNatives", ExtractNatives.class)
                .get().getEnabledForRun().get())
                        .isTrue();
        assertThat(project.getConfigurations().getByName("clientNativeLibraries").getDependencies())
                .anyMatch(dependency -> dependency.getGroup().equals("com.cleanroommc")
                        && dependency.getName().equals("cleanroom"))
                .noneMatch(dependency -> dependency.getGroup().equals("net.neoforged")
                        && dependency.getName().equals("minecraft-dependencies"));
        assertThat(project.getTasks().named("runClient", RunGameTask.class)
                .get().getJavaLauncher().get().getMetadata().getLanguageVersion())
                        .isEqualTo(JavaLanguageVersion.of(25));
    }

    @Test
    void cleanroomRuntimeModDependenciesUseTheNativeDiscoveryPath() throws IOException {
        var dependency = createCoremodJar("dependency.CorePlugin");
        var compileOnlyDependency = createCoremodJar("compile-only-coremod.jar", "compileonly.CorePlugin");
        project.getDependencies().add("modRuntimeOnly", project.files(dependency));
        project.getDependencies().add("modCompileOnly", project.files(compileOnlyDependency));
        setToolchainVersion(JavaLanguageVersion.of(25));

        enableCleanroom();
        var run = extension.getRuns().create("server");
        run.server();

        var mixin = ExtensionUtils.getExtension(project, "mixin", McpForgeMixinExtension.class);
        mixin.config("mixins.example.json");
        mixin.add("example.refmap.json");

        assertThat(run.getAdditionalDiscoveryPaths().getFrom()).hasSize(1);
        assertThat(project.getConfigurations().findByName("mcpCoremodScan")).isNull();
        assertThat(project.getConfigurations().getByName("mcpRuntimeModClasspath").getExtendsFrom())
                .extracting(configuration -> configuration.getName())
                .containsExactlyInAnyOrder("modImplementation", "modRuntimeOnly", "modApi");
        assertThat(project.getConfigurations()
                .getByName("mcpRuntimeModClasspath")
                .getAttributes()
                .getAttribute(Usage.USAGE_ATTRIBUTE)
                .getName())
                        .isEqualTo(Usage.JAVA_RUNTIME);
        assertThat(run.getAdditionalLaunchPaths().getFiles())
                .containsExactly(project.file("build/mixin/run/main"));
        assertThat(run.getSystemProperties().getting("crl.dev.mixin").get())
                .isEqualTo("mixins.example.json");
        assertThat(run.getProgramArguments().get()).doesNotContain("--mixin.config", "mixins.example.json");
        assertThat(preparedSystemProperties(run)).doesNotContainKey("fml.coreMods.load");
    }

    private String expectedNativeLibraryPath() {
        return project.file("run/natives").getAbsolutePath()
                + File.pathSeparator
                + System.getProperty("java.library.path");
    }
}
