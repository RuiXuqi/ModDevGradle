package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

class McpDependencyArtifactInspectorTest {
    @TempDir
    Path tempDir;

    @Test
    void neutralLibraryDoesNotNeedRemappingOrDiscovery() throws Exception {
        var jar = writeClassJar("neutral.jar", classBytes("example/Library", "ordinaryMethod", false));
        var mappings = writeMappings();

        var inspection = McpDependencyArtifactInspector.inspect(jar.toFile(), List.of(mappings.toFile()));

        assertThat(inspection.needsRemap()).isFalse();
    }

    @Test
    void mappedSrgMemberTriggersRemapping() throws Exception {
        var jar = writeClassJar("srg-mod.jar", classBytes("example/SrgMod", "func_12345_a", false));

        var inspection = McpDependencyArtifactInspector.inspect(jar.toFile(), List.of(writeMappings().toFile()));

        assertThat(inspection.needsRemap()).isTrue();
    }

    @Test
    void srgShapedStringConstantDoesNotTriggerRemapping() throws Exception {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "example/NeutralLibrary", null, "java/lang/Object", null);
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC, "message", "()Ljava/lang/String;", null, null);
        method.visitCode();
        method.visitLdcInsn("func_12345_a");
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(1, 1);
        method.visitEnd();
        writer.visitEnd();
        var jar = writeClassJar("string-constant.jar", writer.toByteArray());

        var inspection = McpDependencyArtifactInspector.inspect(jar.toFile(), List.of(writeMappings().toFile()));

        assertThat(inspection.needsRemap()).isFalse();
    }

    @Test
    void recognizesDedicatedMixinProviderWithSpongeToolsClasses() throws Exception {
        var jar = tempDir.resolve("mixin-provider.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(
                    output,
                    "org/spongepowered/asm/launch/MixinBootstrap.class",
                    classBytes("org/spongepowered/asm/launch/MixinBootstrap", "boot", false));
            writeEntry(
                    output,
                    "org/spongepowered/tools/agent/MixinAgent.class",
                    classBytes("org/spongepowered/tools/agent/MixinAgent", "run", false));
        }

        var inspection = McpDependencyArtifactInspector.inspect(jar.toFile(), List.of(writeMappings().toFile()));

        assertThat(inspection.dedicatedSpongePoweredProvider()).isTrue();
    }

    @Test
    void forgeModAnnotationTriggersDiscovery() throws Exception {
        var jar = writeClassJar("annotated-mod.jar", classBytes("example/AnnotatedMod", "run", true));

        assertThat(McpDependencyArtifactInspector.isDiscoverableMod(jar.toFile())).isTrue();
    }

    @Test
    void mcmodMetadataTriggersDiscovery() throws Exception {
        var jar = tempDir.resolve("metadata-mod.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "mcmod.info", new byte[] { 1 });
        }

        assertThat(McpDependencyArtifactInspector.isDiscoverableMod(jar.toFile())).isTrue();
    }

    @Test
    void coremodManifestTriggersDiscovery() throws Exception {
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLCorePlugin", "example.CorePlugin");
        var jar = tempDir.resolve("coremod.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            writeEntry(output, "marker.txt", new byte[] { 1 });
        }

        assertThat(McpDependencyArtifactInspector.isDiscoverableMod(jar.toFile())).isTrue();
    }

    private Path writeMappings() throws Exception {
        var mappings = tempDir.resolve("mappings.zip");
        try (var output = new ZipOutputStream(Files.newOutputStream(mappings))) {
            output.putNextEntry(new ZipEntry("methods.csv"));
            output.write("searge,name,side,desc\nfunc_12345_a,namedMethod,2,\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            output.putNextEntry(new ZipEntry("fields.csv"));
            output.write("searge,name,side,desc\nfield_54321_a,namedField,2,\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return mappings;
    }

    private Path writeClassJar(String name, byte[] classBytes) throws Exception {
        var jar = tempDir.resolve(name);
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "example/Test.class", classBytes);
        }
        return jar;
    }

    private static byte[] classBytes(String name, String methodName, boolean annotatedMod) {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        if (annotatedMod) {
            writer.visitAnnotation("Lnet/minecraftforge/fml/common/Mod;", true).visitEnd();
        }
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        method.visitCode();
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(0, 1);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static void writeEntry(JarOutputStream output, String name, byte[] content) throws Exception {
        output.putNextEntry(new JarEntry(name));
        output.write(content);
        output.closeEntry();
    }
}
