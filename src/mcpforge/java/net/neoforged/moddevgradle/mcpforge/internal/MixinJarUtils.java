package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

/** Jar-level helpers for detecting and stripping bundled SpongePowered Mixin classes. */
final class MixinJarUtils {
    /** Package prefix for SpongePowered Mixin/ASM classes that bundler jars (e.g. VoxelMap) ship but shouldn't expose. */
    private static final String SPONGE_PREFIX = "org/spongepowered/asm/";

    private MixinJarUtils() {}

    /** Rewrites the jar in place, removing every entry under org/spongepowered/asm/. */
    static void stripSpongePowered(File jar) throws IOException {
        var tmp = Path.of(jar.getAbsolutePath() + ".stripped.tmp");
        try (var input = new JarFile(jar); var output = new JarOutputStream(Files.newOutputStream(tmp))) {
            Enumeration<JarEntry> entries = input.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (entry.getName().startsWith(SPONGE_PREFIX)) continue;
                var copy = new JarEntry(entry.getName());
                copy.setTime(entry.getTime());
                output.putNextEntry(copy);
                if (!entry.isDirectory()) {
                    try (var in = input.getInputStream(entry)) {
                        in.transferTo(output);
                    }
                }
                output.closeEntry();
            }
        }
        Files.move(tmp, jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** True if the jar contains any org/spongepowered/asm/ entry. */
    static boolean containsSpongePowered(File jar) throws IOException {
        try (var jf = new JarFile(jar)) {
            return jf.stream().map(ZipEntry::getName).anyMatch(n -> n.startsWith(SPONGE_PREFIX));
        }
    }

    /** True if the jar is a standalone Mixin distribution rather than a mod bundling Mixin classes. */
    static boolean isDedicatedSpongePoweredProvider(File jar) throws IOException {
        var hasBootstrap = false;
        try (var jf = new JarFile(jar)) {
            var entries = jf.entries();
            while (entries.hasMoreElements()) {
                var name = entries.nextElement().getName();
                if (name.equals("org/spongepowered/asm/launch/MixinBootstrap.class")) {
                    hasBootstrap = true;
                } else if (name.endsWith(".class") && !name.startsWith("org/spongepowered/")) {
                    return false;
                }
            }
        }
        return hasBootstrap;
    }
}
