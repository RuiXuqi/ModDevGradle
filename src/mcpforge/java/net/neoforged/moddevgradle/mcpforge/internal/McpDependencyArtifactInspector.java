package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Inspects MCP-era dependency jars for remapping, bundled Mixin and mod-discovery concerns.
 */
final class McpDependencyArtifactInspector {
    private static final String MOD_ANNOTATION = "Lnet/minecraftforge/fml/common/Mod;";
    private static final String SPONGE_ROOT_PREFIX = "org/spongepowered/";
    private static final String SPONGE_PREFIX = "org/spongepowered/asm/";
    private static final String MIXIN_BOOTSTRAP = SPONGE_PREFIX + "launch/MixinBootstrap.class";
    private static final ConcurrentHashMap<MappingKey, Set<String>> MAPPING_CACHE = new ConcurrentHashMap<>();

    private McpDependencyArtifactInspector() {}

    static Inspection inspect(File file, Collection<File> mappingFiles) throws IOException {
        var mappedSourceNames = loadMappedSourceNames(mappingFiles);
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
                        needsRemap = containsMappedSourceName(input.readAllBytes(), mappedSourceNames);
                    }
                }
            }
        }

        return new Inspection(needsRemap, containsSpongePowered, hasMixinBootstrap && !hasNonSpongeClass);
    }

    static boolean isDiscoverableMod(File file) {
        if (file.isDirectory()) {
            return true;
        }
        try {
            return hasDiscoverableModMetadata(file);
        } catch (IOException | RuntimeException ignored) {
            // A user explicitly placed this artifact in mod*; do not silently omit it on inspection failure.
            return true;
        }
    }

    private static boolean hasDiscoverableModMetadata(File file) throws IOException {
        try (var jar = new JarFile(file)) {
            var manifest = jar.getManifest();
            if (manifest != null) {
                var attributes = manifest.getMainAttributes();
                if (hasText(attributes, "FMLCorePlugin") || hasText(attributes, "ModType")) {
                    return true;
                }
            }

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

    private static boolean containsMappedSourceName(byte[] classBytes, Set<String> mappedSourceNames) throws IOException {
        if (mappedSourceNames.isEmpty()) {
            return false;
        }
        try (var input = new DataInputStream(new ByteArrayInputStream(classBytes))) {
            if (input.readInt() != 0xCAFEBABE) {
                throw new IOException("Invalid class-file magic");
            }
            input.readUnsignedShort();
            input.readUnsignedShort();
            var constantPoolCount = input.readUnsignedShort();
            var utf8Constants = new String[constantPoolCount];
            var nameAndTypeNameIndices = new int[constantPoolCount];
            for (var index = 1; index < constantPoolCount; index++) {
                var tag = input.readUnsignedByte();
                switch (tag) {
                    case 1 -> utf8Constants[index] = input.readUTF();
                    case 3, 4 -> input.skipNBytes(4);
                    case 5, 6 -> {
                        input.skipNBytes(8);
                        index++;
                    }
                    case 7, 8, 16, 19, 20 -> input.skipNBytes(2);
                    case 9, 10, 11, 17, 18 -> input.skipNBytes(4);
                    case 12 -> {
                        nameAndTypeNameIndices[index] = input.readUnsignedShort();
                        input.skipNBytes(2);
                    }
                    case 15 -> input.skipNBytes(3);
                    default -> throw new IOException("Unsupported class-file constant-pool tag " + tag);
                }
            }

            for (var nameIndex : nameAndTypeNameIndices) {
                if (nameIndex != 0 && mappedSourceNames.contains(utf8Constants[nameIndex])) {
                    return true;
                }
            }

            input.skipNBytes(6); // access_flags, this_class, super_class
            input.skipNBytes(input.readUnsignedShort() * 2L);
            if (containsMappedDeclaredMember(input, utf8Constants, mappedSourceNames)) {
                return true;
            }
            return containsMappedDeclaredMember(input, utf8Constants, mappedSourceNames);
        }
    }

    private static boolean containsMappedDeclaredMember(
            DataInputStream input,
            String[] utf8Constants,
            Set<String> mappedSourceNames) throws IOException {
        var memberCount = input.readUnsignedShort();
        for (var memberIndex = 0; memberIndex < memberCount; memberIndex++) {
            input.skipNBytes(2); // access_flags
            var nameIndex = input.readUnsignedShort();
            input.skipNBytes(2); // descriptor_index
            var attributeCount = input.readUnsignedShort();
            for (var attributeIndex = 0; attributeIndex < attributeCount; attributeIndex++) {
                input.skipNBytes(2); // attribute_name_index
                input.skipNBytes(Integer.toUnsignedLong(input.readInt()));
            }
            if (mappedSourceNames.contains(utf8Constants[nameIndex])) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> loadMappedSourceNames(Collection<File> mappingFiles) throws IOException {
        var key = MappingKey.create(mappingFiles);
        var cached = MAPPING_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        var names = new HashSet<String>();
        for (var file : mappingFiles) {
            try (var zip = new ZipFile(file)) {
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    if (!entry.getName().endsWith("methods.csv") && !entry.getName().endsWith("fields.csv")) {
                        continue;
                    }
                    try (var reader = new BufferedReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            var columns = line.split(",", 3);
                            if (columns.length >= 2 && !columns[0].equals("searge") && !columns[0].equals(columns[1])) {
                                names.add(columns[0]);
                            }
                        }
                    }
                }
            }
        }
        var result = Set.copyOf(names);
        MAPPING_CACHE.putIfAbsent(key, result);
        return result;
    }

    record Inspection(boolean needsRemap, boolean containsSpongePowered, boolean dedicatedSpongePoweredProvider) {}

    private record MappingKey(List<MappingFileState> files) {
        static MappingKey create(Collection<File> files) throws IOException {
            var states = new ArrayList<MappingFileState>();
            for (var file : files) {
                var path = file.toPath().toAbsolutePath().normalize();
                states.add(new MappingFileState(
                        path,
                        Files.size(path),
                        Files.getLastModifiedTime(path).toMillis()));
            }
            states.sort(Comparator.comparing(state -> state.path().toString()));
            return new MappingKey(List.copyOf(states));
        }
    }

    private record MappingFileState(Path path, long size, long lastModified) {}
}
