package net.neoforged.moddevgradle.mcpforge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import net.neoforged.moddevgradle.AbstractProjectBuilderTest;
import net.neoforged.moddevgradle.dsl.InternalModelHelper;
import net.neoforged.moddevgradle.dsl.RunModel;
import net.neoforged.moddevgradle.internal.PrepareRun;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.testfixtures.ProjectBuilder;

/**
 * Shared fixture for the tests that apply {@link McpForgeModDevPlugin} to a synthetic project: the plugin is applied,
 * and the platforms are enabled against a local fixture repository so that enabling never resolves against the network.
 */
abstract class AbstractMcpForgeProjectTest extends AbstractProjectBuilderTest {
    protected static final String FORGE_VERSION = "1.12.2-14.23.5.2860";
    protected static final String CLEANROOM_VERSION = "0.5.17-alpha";
    protected static final String MCP_MAPPINGS = "de.oceanlabs.mcp:mcp_stable:39-1.12@zip";

    protected final McpForgeExtension extension;

    AbstractMcpForgeProjectTest() {
        project = ProjectBuilder.builder().build();
        project.getPlugins().apply(McpForgeModDevPlugin.class);

        extension = ExtensionUtils.getExtension(project, "mcpForge", McpForgeExtension.class);
        // Set the Java version to the currently running Java to make it use that
        setToolchainVersion(JavaLanguageVersion.current());
    }

    protected final void setToolchainVersion(JavaLanguageVersion version) {
        ExtensionUtils.getExtension(project, "java", JavaPluginExtension.class)
                .getToolchain().getLanguageVersion().set(version);
    }

    protected final void enableForge1122() {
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

    protected final void enableCleanroom() throws IOException {
        writeCleanroomFixtureRepository();
        extension.enable(settings -> {
            settings.setCleanroomVersion(CLEANROOM_VERSION);
            settings.setMcpMappings(MCP_MAPPINGS);
        });
    }

    protected final Map<String, String> preparedSystemProperties(RunModel run) {
        return project.getTasks()
                .named(InternalModelHelper.nameOfRun(run, "prepare", "run"), PrepareRun.class)
                .get()
                .getSystemProperties()
                .get();
    }

    protected final Path createCoremodJar(String coremodClass) throws IOException {
        return createCoremodJar("dependency-coremod.jar", coremodClass);
    }

    protected final Path createCoremodJar(String fileName, String coremodClass) throws IOException {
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

    protected final void writeScalaFixtureModules() throws IOException {
        writeFixtureModule("net.neoforged", "minecraft-dependencies", "1.12.2");
        writeFixtureModule("org.scala-lang", "scala-library", "2.11.1");
        writeFixtureModule("org.scala-lang.modules", "scala-parser-combinators_2.11", "1.0.1");
        writeFixtureModule("org.scala-lang.modules", "scala-swing_2.11", "1.0.1");
        writeFixtureModule("org.scala-lang.modules", "scala-xml_2.11", "1.0.2");
    }

    protected final void writeMcpConfigFixture(String version) throws IOException {
        var moduleDir = writeFixtureModule("de.oceanlabs.mcp", "mcp_config", version);
        writeJarEntry(moduleDir.resolve("mcp_config-" + version + ".zip"), "config.json", """
                {"java_target": 8, "functions": {}, "libraries": {"joined": []}}
                """);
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
}
