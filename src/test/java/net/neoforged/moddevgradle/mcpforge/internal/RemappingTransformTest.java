package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.neoforged.moddevgradle.legacyforge.internal.MinecraftMappings;
import net.neoforged.moddevgradle.legacyforge.tasks.RemapOperation;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.type.ArtifactTypeDefinition;
import org.gradle.api.attributes.Usage;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

class RemappingTransformTest {
    @TempDir
    Path tempDir;

    @Test
    void neutralJarUsesOriginalArtifactPath() throws Exception {
        var jar = writeJar("neutral.jar", false);
        var configuration = createNamedConfiguration(jar);

        assertThat(configuration.getSingleFile()).isEqualTo(jar.toFile());
    }

    @Test
    void bundledMixinJarProducesOneStrippedArtifactWithoutRunningRemapper() throws Exception {
        var jar = writeJar("bundled-mixin.jar", true);
        var configuration = createNamedConfiguration(jar);

        var result = configuration.getSingleFile();
        assertThat(result).isNotEqualTo(jar.toFile());
        try (var output = new JarFile(result)) {
            assertThat(output.getEntry("example/Mod.class")).isNotNull();
            assertThat(output.getEntry("org/spongepowered/asm/launch/MixinBootstrap.class")).isNull();
        }
    }

    @Test
    void compileAndRuntimeRequestsReuseTheSameDerivedArtifact() throws Exception {
        var jar = writeJar("shared-bundled-mixin.jar", true);
        var project = createTransformProject();
        var compile = createNamedConfiguration(project, jar, "namedCompile", Usage.JAVA_API);
        var runtime = createNamedConfiguration(project, jar, "namedRuntime", Usage.JAVA_RUNTIME);

        assertThat(compile.getSingleFile())
                .isNotEqualTo(jar.toFile())
                .isEqualTo(runtime.getSingleFile());
    }

    @Test
    void declaredMixinProviderKeepsItsBundledMixin() throws Exception {
        var jar = writeJar("declared-provider.jar", true);
        var project = createTransformProject(Set.of(jar.getFileName().toString()));
        var configuration = createNamedConfiguration(project, jar, "named", null);

        // A declared provider is the jar that is meant to supply Mixin, so the strip has to leave it alone -- and with
        // nothing to strip and nothing to remap, the original artifact is passed straight through.
        assertThat(configuration.getSingleFile()).isEqualTo(jar.toFile());
    }

    private Configuration createNamedConfiguration(Path jar) throws Exception {
        return createNamedConfiguration(createTransformProject(), jar, "named", null);
    }

    private Project createTransformProject() throws Exception {
        return createTransformProject(Set.of());
    }

    private Project createTransformProject(Set<String> mixinProviderFileNames) throws Exception {
        var project = ProjectBuilder.builder().build();
        project.getPlugins().apply(JavaPlugin.class);
        var objects = project.getObjects();
        var srg = objects.named(MinecraftMappings.class, MinecraftMappings.SRG);
        var named = objects.named(MinecraftMappings.class, MinecraftMappings.NAMED);
        var mappings = writeMappings();

        project.getDependencies().getArtifactTypes().named(ArtifactTypeDefinition.JAR_TYPE, type -> type.getAttributes().attribute(MinecraftMappings.ATTRIBUTE, srg));
        project.getDependencies().registerTransform(RemappingTransform.class, transform -> {
            transform.parameters(parameters -> {
                parameters.getRemapOperation().getToolType().set(RemapOperation.ToolType.INSTALLER_TOOLS);
                parameters.getRemapOperation().getMappings().from(mappings);
                parameters.getMixinProviderFileNames().set(mixinProviderFileNames);
            });
            transform.getFrom()
                    .attribute(MinecraftMappings.ATTRIBUTE, srg)
                    .attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.JAR_TYPE);
            transform.getTo()
                    .attribute(MinecraftMappings.ATTRIBUTE, named)
                    .attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.JAR_TYPE);
        });
        return project;
    }

    private Configuration createNamedConfiguration(Project project, Path jar, String name, String usage) {
        var named = project.getObjects().named(MinecraftMappings.class, MinecraftMappings.NAMED);
        var configuration = project.getConfigurations().create(name, config -> {
            config.setCanBeConsumed(false);
            config.setCanBeResolved(true);
            config.getAttributes().attribute(MinecraftMappings.ATTRIBUTE, named);
            if (usage != null) {
                config.getAttributes().attribute(
                        Usage.USAGE_ATTRIBUTE,
                        project.getObjects().named(Usage.class, usage));
            }
        });
        project.getDependencies().add(configuration.getName(), project.files(jar));
        return configuration;
    }

    private Path writeMappings() throws Exception {
        var mappings = tempDir.resolve("mappings.zip");
        if (Files.exists(mappings)) {
            return mappings;
        }
        try (var output = new ZipOutputStream(Files.newOutputStream(mappings))) {
            output.putNextEntry(new ZipEntry("methods.csv"));
            output.write("searge,name,side,desc\nfunc_12345_a,namedMethod,2,\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            output.putNextEntry(new ZipEntry("fields.csv"));
            output.write("searge,name,side,desc\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return mappings;
    }

    private Path writeJar(String name, boolean bundledMixin) throws Exception {
        var jar = tempDir.resolve(name);
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeClass(output, "example/Mod.class", "example/Mod");
            if (bundledMixin) {
                writeClass(
                        output,
                        "org/spongepowered/asm/launch/MixinBootstrap.class",
                        "org/spongepowered/asm/launch/MixinBootstrap");
            }
        }
        return jar;
    }

    private static void writeClass(JarOutputStream output, String entryName, String className) throws Exception {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className, null, "java/lang/Object", null);
        writer.visitEnd();
        output.putNextEntry(new JarEntry(entryName));
        output.write(writer.toByteArray());
        output.closeEntry();
    }
}
