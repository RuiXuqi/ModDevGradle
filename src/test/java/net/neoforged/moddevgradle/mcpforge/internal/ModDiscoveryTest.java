package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

class ModDiscoveryTest {
    @TempDir
    Path tempDir;

    @Test
    void forgeModAnnotationTriggersDiscovery() throws Exception {
        var jar = tempDir.resolve("annotated-mod.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "example/Test.class", annotatedModClassBytes());
        }

        assertThat(ModDiscovery.finds(jar.toFile())).isTrue();
    }

    @Test
    void mcmodMetadataTriggersDiscovery() throws Exception {
        var jar = tempDir.resolve("metadata-mod.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "mcmod.info", new byte[] { 1 });
        }

        assertThat(ModDiscovery.finds(jar.toFile())).isTrue();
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

        assertThat(ModDiscovery.finds(jar.toFile())).isTrue();
    }

    private static byte[] annotatedModClassBytes() {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "example/AnnotatedMod", null, "java/lang/Object", null);
        writer.visitAnnotation("Lnet/minecraftforge/fml/common/Mod;", true).visitEnd();
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC, "run", "()V", null, null);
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
