package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.jar.JarFile;

/**
 * What a mod dependency jar carries that decides how {@link RemappingTransform} treats it: whether it has to be
 * remapped from SRG to named, and whether the Mixin implementation it bundles has to be stripped.
 *
 * @param needsRemap                     Whether any class references a member name the mappings rename.
 * @param containsSpongePowered          Whether the jar carries {@code org.spongepowered.asm.*} classes of its own.
 * @param dedicatedSpongePoweredProvider Whether those classes are all the jar contains, which is what a Mixin
 *                                       distribution looks like as opposed to a mod that bundles one.
 */
record ModJarRemapScan(boolean needsRemap, boolean containsSpongePowered, boolean dedicatedSpongePoweredProvider) {

    private static final String SPONGE_ROOT_PREFIX = "org/spongepowered/";
    private static final String SPONGE_PREFIX = "org/spongepowered/asm/";
    private static final String MIXIN_BOOTSTRAP = SPONGE_PREFIX + "launch/MixinBootstrap.class";
    /** Answers all three questions in a single pass, since each of them has to look at every entry of the jar. */
    static ModJarRemapScan of(File file, Set<String> mappedSourceNames) throws IOException {
        var needsRemap = false;
        var containsSpongePowered = false;
        var hasMixinBootstrap = false;
        var hasNonSpongeClass = false;

        try (var jar = new JarFile(file)) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                var name = entry.getName();
                var classFile = name.endsWith(".class") && !entry.isDirectory();
                if (name.startsWith(SPONGE_PREFIX)) {
                    containsSpongePowered = true;
                    if (name.equals(MIXIN_BOOTSTRAP)) {
                        hasMixinBootstrap = true;
                    }
                } else if (classFile && !name.startsWith(SPONGE_ROOT_PREFIX)) {
                    hasNonSpongeClass = true;
                }

                if (!needsRemap && classFile) {
                    try (var input = jar.getInputStream(entry)) {
                        needsRemap = ClassFileMemberNames.containsAny(input.readAllBytes(), mappedSourceNames);
                    }
                }
            }
        }

        return new ModJarRemapScan(needsRemap, containsSpongePowered, hasMixinBootstrap && !hasNonSpongeClass);
    }
}
