package net.neoforged.moddevgradle.mcpforge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import net.neoforged.moddevgradle.AbstractProjectBuilderTest;
import net.neoforged.moddevgradle.dsl.RunModel;
import net.neoforged.moddevgradle.internal.ExtractNatives;
import net.neoforged.moddevgradle.internal.McpToolchainHooks;
import net.neoforged.moddevgradle.internal.RunGameTask;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import net.neoforged.moddevgradle.mcpforge.internal.MixinExtension;
import net.neoforged.nfrtgradle.CreateMinecraftArtifacts;
import net.neoforged.nfrtgradle.DownloadAssets;
import net.neoforged.nfrtgradle.NeoFormRuntimeExtension;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.artifacts.repositories.MavenArtifactRepository;
import org.gradle.api.attributes.Usage;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;

class McpForgeModDevPluginTest extends AbstractProjectBuilderTest {
    private static final String FORGE_VERSION = "1.12.2-14.23.5.2860";
    private static final String CLEANROOM_VERSION = "0.5.17-alpha";
    private static final String MCP_MAPPINGS = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip";

    private final McpForgeExtension extension;

    McpForgeModDevPluginTest() {
        project = ProjectBuilder.builder().build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);

        extension = ExtensionUtils.getExtension(project, "mcpForge", McpForgeExtension.class);
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.41-legacy");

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
        assertThat(run.getSystemProperties().getting("fml.ignorePatchDiscrepancies").get()).isEqualTo("true");
        assertThat(run.getSystemProperties().keySet().get())
                .contains("mixin.env.refMapRemappingFile")
                .doesNotContain("java.library.path");
        assertThat(run.getEnvironment().get())
                .containsEntry("MCP_TO_SRG", project.file("build/moddev/artifacts/intermediateToNamed.srg").getAbsolutePath())
                .containsEntry("nativesDirectory", project.file("run/natives").getAbsolutePath());
    }

    @Test
    void mixinAnnotationProcessorDependenciesAreLeftToTheBuild() {
        project.getDependencies().add("annotationProcessor", "org.spongepowered:mixin:0.8.5");

        // Helper dependencies for the annotation processor are the build's own choice.
        assertThat(project.getConfigurations().getByName("annotationProcessor").getIncoming().getDependencies())
                .extracting(dep -> dep.getGroup() + ":" + dep.getName() + ":" + dep.getVersion())
                .containsExactly("org.spongepowered:mixin:0.8.5");
    }

    @Test
    void forge1122MixinConfigsRemainProgramArguments() {
        var mixin = ExtensionUtils.getExtension(project, "mixin", MixinExtension.class);
        mixin.config("mixins.example.json");
        var run = extension.getRuns().create("client");
        run.client();

        enableForge1122();

        assertThat(run.getProgramArguments().get()).containsSubsequence("--mixin.config", "mixins.example.json");
        assertThat(run.getSystemProperties().keySet().get()).doesNotContain("crl.dev.mixin");
    }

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
    void forge1122ClientExtractsVanillaNatives() {
        extension.getRuns().create("client").client();

        enableForge1122();

        var extractNatives = project.getTasks().named("extractClientNatives", ExtractNatives.class);
        assertThat(project.getRepositories().findByName("MinecraftMachina Apple Silicon LWJGL2")).isNotNull();
        assertThat(McpToolchainHooks.get(project).usesNativeExtraction("1.12.2")).isTrue();
        assertThat(McpToolchainHooks.get(project).usesVanillaNativeLibraries("1.12.2")).isTrue();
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
    void forgeRepositorySupportsJarOnlyLegacyArtifacts() {
        enableForge1122();

        var forgeRepository = (MavenArtifactRepository) project.getRepositories()
                .getByName("MinecraftForge (artifact metadata)");

        assertThat(forgeRepository.getMetadataSources().isMavenPomEnabled()).isTrue();
        assertThat(forgeRepository.getMetadataSources().isArtifactEnabled()).isTrue();
    }

    @Test
    void forgeDoesNotWriteMixinConfigsToJarManifest() throws IOException {
        enableForge1122();
        var mixin = ExtensionUtils.getExtension(project, McpForgeModDevPlugin.MIXIN_EXTENSION, MixinExtension.class);
        mixin.config("mixins.example.json");

        var manifestFile = project.file("MANIFEST.MF");
        project.getTasks()
                .named("jar", org.gradle.jvm.tasks.Jar.class)
                .get()
                .getManifest()
                .writeTo(manifestFile);
        try (var input = Files.newInputStream(manifestFile.toPath())) {
            assertThat(new Manifest(input).getMainAttributes().getValue("MixinConfigs")).isNull();
        }
    }

    @Test
    void forge1122RejectsNeoFormRuntimeWithoutLegacyMcpSupport() {
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.18");

        var e = assertThrows(InvalidUserCodeException.class, this::enableForge1122);

        assertThat(e).hasMessageContaining("Forge 1.12.2 requires NeoFormRuntime 2.0.20 or newer");
        assertThat(e).hasMessageContaining("neoForge.neoFormRuntime.version");
        assertThat(e).hasMessageContaining("2.0.41-legacy");
    }

    @Test
    void cleanroom1122EntersTheSharedMcpModelWithoutForgeCompatibilityBehavior() throws IOException {
        var run = extension.getRuns().create("client");
        run.client();
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.41-legacy");
        ExtensionUtils.getExtension(project, "java", JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(25));

        enableCleanroom();
        var assetProperties = project.file("build/moddev/minecraft_assets.properties").toPath();
        Files.createDirectories(assetProperties.getParent());
        Files.writeString(assetProperties, "asset_index=test\nassets_root=assets\n");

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
                .containsEntry(
                        "MCP_TO_SRG",
                        project.file("build/moddev/artifacts/intermediateToNamed.tsrg").getAbsolutePath())
                .containsEntry(
                        "MCP_MAPPINGS",
                        project.file("build/moddev/artifacts/intermediateToNamed.zip").getAbsolutePath());
        assertThat(run.getSystemProperties().keySet().get()).contains("mixin.env.refMapRemappingFile");
        assertThat(run.getSystemProperties().getting("java.library.path").get())
                .isEqualTo(expectedNativeLibraryPath());
        assertThat(project.getRepositories().findByName("MinecraftMachina Apple Silicon LWJGL2")).isNull();
        assertThat(project.getRepositories().findByName("MavenRepo")).isNotNull();
        assertThat(project.getRepositories().findByName("Cleanroom Releases")).isNotNull();
        assertThat(project.getRepositories().findByName("Arcseekers Releases")).isNotNull();
        var repositoryNames = project.getRepositories().stream().map(repository -> repository.getName()).toList();
        assertThat(repositoryNames.indexOf("MavenRepo"))
                .isLessThan(repositoryNames.indexOf("Mojang Minecraft Libraries"));
        assertThat(McpToolchainHooks.get(project).usesLegacyAppleLwjgl2("1.12.2")).isFalse();
        assertThat(McpToolchainHooks.get(project).usesNativeExtraction("1.12.2")).isTrue();
        assertThat(McpToolchainHooks.get(project).usesVanillaNativeLibraries("1.12.2")).isFalse();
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
    void cleanroom1122RejectsNeoFormRuntimeWithoutItsVerifiedCompatibilityFixes() {
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.18");
        var error = assertThrows(InvalidUserCodeException.class, () -> extension.enable(settings -> {
            settings.setCleanroomVersion(CLEANROOM_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        }));

        assertThat(error).hasMessageContaining("Cleanroom 1.12.2 requires NeoFormRuntime 2.0.29 or newer");
        assertThat(error).hasMessageContaining("2.0.29-legacy");
    }

    @Test
    void cleanroomProjectCoremodIsConfiguredOnTheSharedRunModel() throws IOException {
        project.getExtensions().getExtraProperties()
                .set("coreModPluginPath", "cleanroomtest.CleanroomCorePlugin");
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.41-legacy");
        ExtensionUtils.getExtension(project, "java", JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(25));

        enableCleanroom();
        var run = extension.getRuns().create("server");
        run.server();

        assertThat(preparedSystemProperties(run))
                .containsEntry("fml.coreMods.load", "cleanroomtest.CleanroomCorePlugin");
    }

    @Test
    void cleanroomRuntimeModDependenciesUseTheNativeDiscoveryPath() throws IOException {
        var dependency = createCoremodJar("dependency.CorePlugin");
        var compileOnlyDependency = createCoremodJar("compile-only-coremod.jar", "compileonly.CorePlugin");
        project.getDependencies().add("modRuntimeOnly", project.files(dependency));
        project.getDependencies().add("modCompileOnly", project.files(compileOnlyDependency));
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.38-legacy");
        ExtensionUtils.getExtension(project, "java", JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(25));

        enableCleanroom();
        var run = extension.getRuns().create("server");
        run.server();

        var discoveryPaths = project.files();
        McpToolchainHooks.get(project).configureAdditionalRunDiscoveryPaths(discoveryPaths);
        var mixin = ExtensionUtils.getExtension(project, "mixin", MixinExtension.class);
        mixin.config("mixins.example.json");
        mixin.add("example.refmap.json");
        var launchPaths = project.files();
        McpToolchainHooks.get(project).configureAdditionalRunClasspathPaths(launchPaths);

        assertThat(discoveryPaths.getFrom()).hasSize(1);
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
        assertThat(launchPaths.getFiles())
                .containsExactly(project.file("build/mixin/run/main"));
        assertThat(run.getSystemProperties().getting("crl.dev.mixin").get())
                .isEqualTo("mixins.example.json");
        assertThat(run.getProgramArguments().get()).doesNotContain("--mixin.config", "mixins.example.json");
        assertThat(preparedSystemProperties(run)).doesNotContainKey("fml.coreMods.load");
    }

    @Test
    void cleanroom1122RejectsAProjectToolchainBelowJava25() {
        ExtensionUtils.getExtension(project, "neoFormRuntime", NeoFormRuntimeExtension.class)
                .getVersion().set("2.0.38-legacy");
        ExtensionUtils.getExtension(project, "java", JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(JavaLanguageVersion.of(17));

        var error = assertThrows(InvalidUserCodeException.class, () -> extension.enable(settings -> {
            settings.setCleanroomVersion(CLEANROOM_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        }));

        assertThat(error).hasMessageContaining("project Java toolchain to use Java 25 or newer");
    }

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
    }

    private void enableForge1122() {
        try {
            writeForgeFixtureRepository();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        extension.enable(settings -> {
            settings.setForgeVersion(FORGE_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        });
    }

    private void enableCleanroom() throws IOException {
        writeCleanroomFixtureRepository();
        extension.enable(settings -> {
            settings.setCleanroomVersion(CLEANROOM_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        });
    }

    /**
     * Local stand-in for the Forge and MCP repositories so enabling never resolves against the network.
     */
    private void writeForgeFixtureRepository() throws IOException {
        var moduleDir = writeFixtureModule("net.minecraftforge", "forge", FORGE_VERSION);
        writeJarEntry(moduleDir.resolve("forge-" + FORGE_VERSION + "-userdev3.jar"), "config.json", """
                {
                  "libraries": [
                    "org.scala-lang:scala-library:2.11.1",
                    "org.scala-lang.plugins:scala-continuations-library_2.11:1.0.2_mc",
                    "org.scala-lang.plugins:scala-continuations-plugin_2.11.1:1.0.2_mc",
                    "org.scala-lang:scala-actors-migration_2.11:1.1.0",
                    "org.scala-lang:scala-parser-combinators_2.11:1.0.1",
                    "org.scala-lang:scala-swing_2.11:1.0.1",
                    "org.scala-lang:scala-xml_2.11:1.0.2"
                  ],
                  "runs": {
                    "client": {
                      "name": "client",
                      "main": "net.minecraftforge.legacydev.MainClient",
                      "env": {
                        "MCP_TO_SRG": "{mcp_to_srg}",
                        "MCP_MAPPINGS": "{mcp_mappings}",
                        "FORGE_VERSION": "14.23.5.2860",
                        "FORGE_GROUP": "net.minecraftforge",
                        "assetIndex": "{asset_index}",
                        "assetDirectory": "{assets_root}",
                        "nativesDirectory": "{natives}"
                      }
                    },
                    "server": {
                      "name": "server",
                      "main": "net.minecraftforge.legacydev.MainServer",
                      "env": {
                        "MCP_TO_SRG": "{mcp_to_srg}",
                        "MCP_MAPPINGS": "{mcp_mappings}",
                        "FORGE_VERSION": "14.23.5.2860",
                        "FORGE_GROUP": "net.minecraftforge"
                      }
                    }
                  }
                }
                """);
        writeMcpConfigFixture("1.12.2");
    }

    /**
     * Local stand-in for the Cleanroom and MCP repositories so enabling never resolves against the network.
     */
    private void writeCleanroomFixtureRepository() throws IOException {
        var moduleDir = writeFixtureModule("com.cleanroommc", "cleanroom", CLEANROOM_VERSION);
        writeJarEntry(moduleDir.resolve("cleanroom-" + CLEANROOM_VERSION + "-userdev.jar"), "config.json", """
                {
                  "notchObf": true,
                  "mcp": "de.oceanlabs.mcp:mcp_config:1.12.2-test@zip",
                  "universal": "com.cleanroommc:cleanroom:%1$s:universal@jar",
                  "sources": "com.cleanroommc:cleanroom:%1$s:sources@jar",
                  "libraries": [],
                  "spec": 2,
                  "runs": {
                    "client": {
                      "name": "client",
                      "main": "com.cleanroommc.boot.MainClient",
                      "env": {
                        "MCP_TO_SRG": "{mcp_to_srg}",
                        "MCP_MAPPINGS": "{mcp_mappings}",
                        "FORGE_VERSION": "14.23.5.2864",
                        "FORGE_GROUP": "com.cleanroommc",
                        "assetIndex": "{asset_index}",
                        "assetDirectory": "{assets_root}",
                        "nativesDirectory": "{natives}"
                      }
                    },
                    "server": {
                      "name": "server",
                      "main": "com.cleanroommc.boot.MainServer",
                      "env": {
                        "MCP_TO_SRG": "{mcp_to_srg}",
                        "MCP_MAPPINGS": "{mcp_mappings}",
                        "FORGE_VERSION": "14.23.5.2864",
                        "FORGE_GROUP": "com.cleanroommc"
                      }
                    }
                  }
                }
                """.formatted(CLEANROOM_VERSION));
        writeJarEntry(moduleDir.resolve("cleanroom-" + CLEANROOM_VERSION + "-installer.jar"), "version.json", """
                {"libraries": [{"name": "example:runtime:1.0"}]}
                """);
        writeMcpConfigFixture("1.12.2-test");
    }

    private void writeScalaFixtureModules() throws IOException {
        writeFixtureModule("net.neoforged", "minecraft-dependencies", "1.12.2");
        writeFixtureModule("org.scala-lang", "scala-library", "2.11.1");
        writeFixtureModule("org.scala-lang.modules", "scala-parser-combinators_2.11", "1.0.1");
        writeFixtureModule("org.scala-lang.modules", "scala-swing_2.11", "1.0.1");
        writeFixtureModule("org.scala-lang.modules", "scala-xml_2.11", "1.0.2");
    }

    private void writeMcpConfigFixture(String version) throws IOException {
        var moduleDir = writeFixtureModule("de.oceanlabs.mcp", "mcp_config", version);
        writeJarEntry(moduleDir.resolve("mcp_config-" + version + ".zip"), "config.json", """
                {"java_target": 8, "functions": {}, "libraries": {"joined": []}}
                """);
    }

    private Path writeFixtureModule(String group, String artifact, String version) throws IOException {
        registerFixtureRepository();
        var moduleDir = project.getProjectDir().toPath()
                .resolve("fixture-repo/" + group.replace('.', '/') + "/" + artifact + "/" + version);
        Files.createDirectories(moduleDir);
        Files.writeString(moduleDir.resolve(artifact + "-" + version + ".pom"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version>
                </project>
                """.formatted(group, artifact, version));
        return moduleDir;
    }

    private void registerFixtureRepository() {
        if (project.getRepositories().findByName("Fixture") != null) {
            return;
        }
        var repository = project.getRepositories().maven(maven -> {
            maven.setName("Fixture");
            maven.setUrl(project.getProjectDir().toPath().resolve("fixture-repo").toUri());
        });
        // First in the list so the bootstrap resolution never queries the remote repositories.
        project.getRepositories().remove(repository);
        project.getRepositories().add(0, repository);
    }

    private static void writeJarEntry(Path jar, String entryName, String content) throws IOException {
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry(entryName));
            output.write(content.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
    }

    private String expectedNativeLibraryPath() {
        return project.file("run/natives").getAbsolutePath()
                + File.pathSeparator
                + System.getProperty("java.library.path");
    }

    private Path createCoremodJar(String coremodClass) throws IOException {
        return createCoremodJar("dependency-coremod.jar", coremodClass);
    }

    private Path createCoremodJar(String fileName, String coremodClass) throws IOException {
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLCorePlugin", coremodClass);
        var jar = project.getProjectDir().toPath().resolve(fileName);
        try (var output = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            output.putNextEntry(new JarEntry("marker.txt"));
            output.write("dependency coremod".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return jar;
    }

    private Map<String, String> preparedSystemProperties(RunModel run) {
        var configuredCoremods = run.getSystemProperties()
                .getting("fml.coreMods.load")
                .map(value -> Map.of("fml.coreMods.load", value))
                .orElse(project.provider(() -> Map.of()));
        return McpToolchainHooks.get(project)
                .prepareRunSystemProperties(configuredCoremods)
                .get();
    }
}
