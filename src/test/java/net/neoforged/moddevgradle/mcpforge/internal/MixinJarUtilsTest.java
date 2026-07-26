package net.neoforged.moddevgradle.mcpforge.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MixinJarUtilsTest {
    @TempDir
    Path tempDir;

    @Test
    void recognizesDedicatedMixinProviderJar() throws Exception {
        var jar = tempDir.resolve("mixin-provider.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "org/spongepowered/asm/launch/MixinBootstrap.class", "bootstrap");
            writeEntry(output, "org/spongepowered/tools/agent/MixinAgent.class", "agent");
        }

        assertThat(MixinJarUtils.isDedicatedSpongePoweredProvider(jar.toFile())).isTrue();
    }

    @Test
    void rejectsModJarWithBundledMixinAsDedicatedProvider() throws Exception {
        var jar = tempDir.resolve("mod-with-bundled-mixin.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "org/spongepowered/asm/launch/MixinBootstrap.class", "bootstrap");
            writeEntry(output, "example/mod/ExampleMod.class", "mod");
        }

        assertThat(MixinJarUtils.isDedicatedSpongePoweredProvider(jar.toFile())).isFalse();
    }

    @Test
    void stripsBundledSpongePoweredClassesAndKeepsModClasses() throws Exception {
        var jar = tempDir.resolve("mod-with-bundled-mixin.jar");
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            writeEntry(output, "org/spongepowered/asm/launch/MixinBootstrap.class", "bootstrap");
            writeEntry(output, "example/mod/ExampleMod.class", "mod");
        }

        assertThat(MixinJarUtils.containsSpongePowered(jar.toFile())).isTrue();
        MixinJarUtils.stripSpongePowered(jar.toFile());

        assertThat(MixinJarUtils.containsSpongePowered(jar.toFile())).isFalse();
        try (var result = new JarFile(jar.toFile())) {
            assertThat(result.getEntry("org/spongepowered/asm/launch/MixinBootstrap.class")).isNull();
            assertThat(result.getEntry("example/mod/ExampleMod.class")).isNotNull();
        }
    }

    private static void writeEntry(JarOutputStream output, String name, String content) throws Exception {
        output.putNextEntry(new JarEntry(name));
        output.write(content.getBytes(StandardCharsets.UTF_8));
        output.closeEntry();
    }
}
