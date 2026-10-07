package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.BufferedReader;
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
import java.util.zip.ZipFile;

/**
 * The SRG member names an MCP mapping set renames, read from the {@code methods.csv} and {@code fields.csv} of its
 * mapping archives. A class that mentions one of them is written against SRG names and has to be remapped.
 */
final class MappedSourceNames {
    private static final ConcurrentHashMap<List<MappingFile>, Set<String>> CACHE = new ConcurrentHashMap<>();

    private MappedSourceNames() {}

    static Set<String> forMappingFiles(Collection<File> mappingFiles) throws IOException {
        var key = key(mappingFiles);
        var cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        var names = new HashSet<String>();
        for (var file : mappingFiles) {
            read(file, names);
        }
        var result = Set.copyOf(names);
        CACHE.putIfAbsent(key, result);
        return result;
    }

    /** Collects the SRG names of every renamed member, skipping the CSV header and members that keep their name. */
    private static void read(File mappingFile, Set<String> names) throws IOException {
        try (var zip = new ZipFile(mappingFile)) {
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

    /** Stamps the mapping files in a stable order, so that the order they are handed in cannot split cache entries. */
    private static List<MappingFile> key(Collection<File> mappingFiles) throws IOException {
        var files = new ArrayList<MappingFile>();
        for (var file : mappingFiles) {
            var path = file.toPath().toAbsolutePath().normalize();
            files.add(new MappingFile(path, Files.size(path), Files.getLastModifiedTime(path).toMillis()));
        }
        files.sort(Comparator.comparing(mappingFile -> mappingFile.path().toString()));
        return List.copyOf(files);
    }

    /**
     * @param path         Absolute, normalized location of a mapping archive.
     * @param size         Its size in bytes.
     * @param lastModified Its modification time in milliseconds.
     */
    private record MappingFile(Path path, long size, long lastModified) {}
}
