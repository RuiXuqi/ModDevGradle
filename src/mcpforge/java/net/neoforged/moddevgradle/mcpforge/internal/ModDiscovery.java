package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.File;
import java.io.IOException;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;

/** Whether a platform's own mod discovery has to be handed an artifact. */
final class ModDiscovery {
    private static final String MOD_ANNOTATION = "Lnet/minecraftforge/fml/common/Mod;";

    private ModDiscovery() {}

    /** Whether the artifact declares itself a mod or coremod, through its manifest, a descriptor or the annotation. */
    static boolean finds(File file) {
        if (file.isDirectory()) {
            // Exploded outputs on the mod runtime classpath are the build's own mods.
            return true;
        }
        try {
            var attributes = ModDependencyManifest.mainAttributes(file);
            if (attributes != null && (hasText(attributes, "FMLCorePlugin") || hasText(attributes, "ModType"))) {
                return true;
            }
            return hasModDescriptorOrAnnotation(file);
        } catch (IOException | RuntimeException e) {
            throw ModDependencyManifest.unreadable(file, e);
        }
    }

    private static boolean hasModDescriptorOrAnnotation(File file) throws IOException {
        try (var jar = new JarFile(file)) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                var name = entry.getName();
                if (name.equals("mcmod.info") || name.equals("META-INF/mods.toml")) {
                    return true;
                }

                if (!name.endsWith(".class") || entry.isDirectory()) {
                    continue;
                }
                try (var input = jar.getInputStream(entry)) {
                    if (hasModAnnotation(input.readAllBytes())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasText(Attributes attributes, String name) {
        var value = attributes.getValue(name);
        return value != null && !value.isBlank();
    }

    private static boolean hasModAnnotation(byte[] classBytes) {
        var found = new boolean[1];
        new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                if (MOD_ANNOTATION.equals(descriptor)) {
                    found[0] = true;
                }
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found[0];
    }
}
