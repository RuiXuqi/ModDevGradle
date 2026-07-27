package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Jar-level helper for stripping bundled SpongePowered Mixin classes.
 */
final class MixinJarUtils {
    /**
     * Package prefix for SpongePowered Mixin/ASM classes that bundler jars (e.g. VoxelMap) ship but shouldn't expose.
     */
    private static final String SPONGE_PREFIX = "org/spongepowered/asm/";

    private MixinJarUtils() {}

    /**
     * Rewrites the jar in place, removing every entry under org/spongepowered/asm/.
     */
    static void stripSpongePowered(File jar) throws IOException {
        var tmp = Path.of(jar.getAbsolutePath() + ".stripped.tmp");
        try (var input = new JarFile(jar); var output = new JarOutputStream(Files.newOutputStream(tmp))) {
            Enumeration<JarEntry> entries = input.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (entry.getName().startsWith(SPONGE_PREFIX) || isJarSignature(entry.getName())) continue;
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

    private static boolean isJarSignature(String name) {
        if (!name.regionMatches(true, 0, "META-INF/", 0, "META-INF/".length())) {
            return false;
        }
        var fileName = name.substring("META-INF/".length());
        if (fileName.indexOf('/') >= 0) {
            return false;
        }
        var upperName = fileName.toUpperCase(Locale.ROOT);
        return upperName.endsWith(".SF")
                || upperName.endsWith(".RSA")
                || upperName.endsWith(".DSA")
                || upperName.endsWith(".EC")
                || upperName.startsWith("SIG-");
    }
}
