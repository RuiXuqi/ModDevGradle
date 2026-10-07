package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PopulateForgeGradleMcpCacheTest {
    private static final String NOTCH_TO_SRG = """
            CL: a net/minecraft/Foo
            FD: a/b net/minecraft/Foo/field_1_x
            MD: a/c ()V net/minecraft/Foo/func_1_x ()V
            """;
    private static final String SRG_TO_MCP = """
            CL: net/minecraft/Foo net/minecraft/Foo
            FD: net/minecraft/Foo/field_1_x net/minecraft/Foo/exampleField
            MD: net/minecraft/Foo/func_1_x ()V net/minecraft/Foo/exampleMethod ()V
            """;
    private static final String MCP_TO_SRG = """
            CL: net/minecraft/Foo net/minecraft/Foo
            FD: net/minecraft/Foo/exampleField net/minecraft/Foo/field_1_x
            MD: net/minecraft/Foo/exampleMethod ()V net/minecraft/Foo/func_1_x ()V
            """;

    @TempDir
    Path tempDir;

    @Test
    void declaresEveryFileItWritesAsAnOutput() throws IOException {
        var task = createTask(true);

        assertThat(task.getOutputs().getFiles())
                .containsExactlyInAnyOrderElementsOf(expectedOutputs(true));
    }

    @Test
    void omitsTheNotchDerivedOutputsWhenNoNotchMappingIsSupplied() throws IOException {
        var task = createTask(false);

        assertThat(task.getOutputs().getFiles())
                .containsExactlyInAnyOrderElementsOf(expectedOutputs(false));
    }

    @Test
    void writesTheForgeGradle2LayoutAndDerivesTheMissingNotchMaps() throws IOException {
        var task = createTask(true);

        task.populate();

        var srgs = cacheBase().resolve("1.12.2").resolve("srgs");
        assertThat(cacheBase().resolve("methods.csv")).hasContent("searge,name,side,desc");
        assertThat(cacheBase().resolve("fields.csv")).hasContent("searge,name,side,desc");
        assertThat(cacheBase().resolve("params.csv")).hasContent("param,name,side");
        assertThat(srgs.resolve("srg-mcp.srg")).hasContent(SRG_TO_MCP);
        assertThat(srgs.resolve("mcp-srg.srg")).hasContent(MCP_TO_SRG);
        assertThat(srgs.resolve("notch-srg.srg")).hasContent(NOTCH_TO_SRG);
        assertThat(srgs.resolve("srg-notch.srg"))
                .hasContent("""
                        CL: net/minecraft/Foo a
                        FD: net/minecraft/Foo/field_1_x a/b
                        MD: net/minecraft/Foo/func_1_x ()V a/c ()V
                        """);
        assertThat(srgs.resolve("notch-mcp.srg"))
                .hasContent("""
                        CL: a net/minecraft/Foo
                        FD: a/b net/minecraft/Foo/exampleField
                        MD: a/c ()V net/minecraft/Foo/exampleMethod ()V
                        """);
        assertThat(srgs.resolve("mcp-notch.srg"))
                .hasContent("""
                        CL: net/minecraft/Foo a
                        FD: net/minecraft/Foo/exampleField a/b
                        MD: net/minecraft/Foo/exampleMethod ()V a/c ()V
                        """);
    }

    private Path cacheBase() {
        return tempDir.resolve("fg2cache");
    }

    private Iterable<File> expectedOutputs(boolean withNotchMappings) {
        var srgs = cacheBase().resolve("1.12.2").resolve("srgs");
        var outputs = new ArrayList<File>();
        outputs.add(cacheBase().resolve("methods.csv").toFile());
        outputs.add(cacheBase().resolve("fields.csv").toFile());
        outputs.add(cacheBase().resolve("params.csv").toFile());
        outputs.add(srgs.resolve("srg-mcp.srg").toFile());
        outputs.add(srgs.resolve("mcp-srg.srg").toFile());
        if (withNotchMappings) {
            outputs.add(srgs.resolve("notch-srg.srg").toFile());
            outputs.add(srgs.resolve("srg-notch.srg").toFile());
            outputs.add(srgs.resolve("notch-mcp.srg").toFile());
            outputs.add(srgs.resolve("mcp-notch.srg").toFile());
        }
        return List.copyOf(outputs);
    }

    private PopulateForgeGradleMcpCache createTask(boolean withNotchMappings) throws IOException {
        var project = ProjectBuilder.builder().withProjectDir(tempDir.toFile()).build();
        var task = project.getTasks()
                .register("populateForgeGradleMcpCache", PopulateForgeGradleMcpCache.class)
                .get();
        task.getMcpMappings().set("de.oceanlabs.mcp:mcp_stable:39-1.12@zip");
        task.getMinecraftVersion().set("1.12.2");
        task.getCacheBaseDirectory().set(cacheBase().toFile());
        task.getCsvMappings().set(writeCsvZip().toFile());
        task.getSrgToMcpMappings().set(writeSrg("srg-mcp.srg", SRG_TO_MCP).toFile());
        task.getMcpToSrgMappings().set(writeSrg("mcp-srg.srg", MCP_TO_SRG).toFile());
        if (withNotchMappings) {
            task.getNotchToSrgMappings().set(writeSrg("notch-srg.srg", NOTCH_TO_SRG).toFile());
        }
        return task;
    }

    private Path writeSrg(String name, String content) throws IOException {
        var file = tempDir.resolve("nfrt").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private Path writeCsvZip() throws IOException {
        var zip = tempDir.resolve("nfrt/mappings.zip");
        Files.createDirectories(zip.getParent());
        var entries = Map.of(
                "methods.csv", "searge,name,side,desc",
                "fields.csv", "searge,name,side,desc",
                "params.csv", "param,name,side");
        try (var output = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (var entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return zip;
    }
}
