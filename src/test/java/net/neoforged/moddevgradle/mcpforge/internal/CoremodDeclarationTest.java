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

class CoremodDeclarationTest {
    @TempDir
    Path tempDir;

    @Test
    void coremodClassIsReadFromTheJarManifest() throws Exception {
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLCorePlugin", " example.CorePlugin ");
        var jar = tempDir.resolve("coremod-class.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            writeEntry(output, "marker.txt", new byte[] { 1 });
        }

        assertThat(CoremodDeclaration.declaredBy(jar.toFile())).isEqualTo("example.CorePlugin");
    }

    @Test
    void coremodClassIsReadFromAnExplodedOutputDirectory() throws Exception {
        var directory = tempDir.resolve("exploded");
        Files.createDirectories(directory.resolve("META-INF"));
        Files.writeString(
                directory.resolve("META-INF/MANIFEST.MF"),
                "Manifest-Version: 1.0\nFMLCorePlugin: example.DirectoryCorePlugin\n\n");

        assertThat(CoremodDeclaration.declaredBy(directory.toFile()))
                .isEqualTo("example.DirectoryCorePlugin");
    }

    @Test
    void artifactWithoutManifestDeclaresNoCoremod() throws Exception {
        var jar = tempDir.resolve("no-manifest.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "example/Test.class", plainClassBytes());
        }

        assertThat(CoremodDeclaration.declaredBy(jar.toFile())).isNull();
    }

    private static byte[] plainClassBytes() {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "example/Library", null, "java/lang/Object", null);
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC, "ordinaryMethod", "()V", null, null);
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
