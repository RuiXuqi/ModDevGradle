package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipFile;
import net.neoforged.moddevgradle.internal.utils.FileUtils;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.Directory;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import org.jetbrains.annotations.ApiStatus;

/**
 * Mirrors the MCP data ModDevGradle produced into ForgeGradle-2's own MCP cache directory, so 1.12.2-era code that
 * resolves mappings the ForgeGradle-2 way keeps finding them. Runs configured by this plugin are handed the concrete
 * locations through the {@code net.minecraftforge.gradle.GradleStart.*} system properties; code that rebuilds the
 * ForgeGradle-2 cache path itself can only be served by writing to that path, which is why this task reaches outside
 * the build directory.
 */
@ApiStatus.Internal
@DisableCachingByDefault(because = "The outputs live in the Gradle user home, where a relocatable cache entry has no meaning")
public abstract class PopulateForgeGradleMcpCache extends DefaultTask {
    /**
     * The CSV names ForgeGradle-2 expects next to the cache root; an MCP zip that omits one simply leaves the
     * corresponding output absent.
     */
    private static final String[] MAPPING_CSVS = { "methods.csv", "fields.csv", "params.csv" };

    private static final String SRGS_DIRECTORY = "srgs";
    private static final String SRG_TO_MCP = "srg-mcp.srg";
    private static final String MCP_TO_SRG = "mcp-srg.srg";
    private static final String NOTCH_TO_SRG = "notch-srg.srg";
    private static final String SRG_TO_NOTCH = "srg-notch.srg";
    private static final String NOTCH_TO_MCP = "notch-mcp.srg";
    private static final String MCP_TO_NOTCH = "mcp-notch.srg";

    /**
     * Gradle dependency notation of the legacy MCP mapping zip, e.g. {@code de.oceanlabs.mcp:mcp_stable:39-1.12@zip}.
     */
    @Input
    public abstract Property<String> getMcpMappings();

    /**
     * The Minecraft version, e.g. {@code 1.12.2}.
     */
    @Input
    public abstract Property<String> getMinecraftVersion();

    /**
     * The ForgeGradle-2 cache base directory to populate, i.e.
     * {@code <gradleUserHome>/caches/minecraft/de/oceanlabs/mcp/<name>/<version>}. Resolved at configuration time so
     * the task remains configuration-cache compatible.
     */
    @Internal
    public abstract DirectoryProperty getCacheBaseDirectory();

    /**
     * The MCP CSV mapping zip (methods/fields/params), as produced by NFRT's {@code csvMapping} result.
     */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getCsvMappings();

    /**
     * The SRG-&gt;MCP SRG mapping file (NFRT {@code intermediaryToNamedMapping}), mirrors {@code srgs/srg-mcp.srg}.
     */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getSrgToMcpMappings();

    /**
     * The MCP-&gt;SRG mapping file (NFRT {@code namedToIntermediaryMappingSrg}), mirrors {@code srgs/mcp-srg.srg}.
     */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getMcpToSrgMappings();

    /**
     * The notch-&gt;SRG mapping file (NFRT {@code notchToIntermediaryMapping}); when present, {@code srgs/notch-srg.srg} and the derived maps are written.
     */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    @Optional
    public abstract RegularFileProperty getNotchToSrgMappings();

    // The outputs are declared file by file rather than as one @OutputDirectory over the cache root: that root belongs
    // to ForgeGradle-2 and also holds unrelated files this task neither produces nor cleans up.

    @OutputFile
    public Provider<RegularFile> getMethodsCsvOutput() {
        return getCacheBaseDirectory().file(MAPPING_CSVS[0]);
    }

    @OutputFile
    public Provider<RegularFile> getFieldsCsvOutput() {
        return getCacheBaseDirectory().file(MAPPING_CSVS[1]);
    }

    @OutputFile
    public Provider<RegularFile> getParamsCsvOutput() {
        return getCacheBaseDirectory().file(MAPPING_CSVS[2]);
    }

    @OutputFile
    public Provider<RegularFile> getSrgToMcpOutput() {
        return srgFile(SRG_TO_MCP);
    }

    @OutputFile
    public Provider<RegularFile> getMcpToSrgOutput() {
        return srgFile(MCP_TO_SRG);
    }

    // The four notch maps only exist when a notch->SRG input was supplied, so their declarations are made absent in
    // exactly the same case the task action skips them.
    @OutputFile
    @Optional
    public Provider<RegularFile> getNotchToSrgOutput() {
        return notchSrgFile(NOTCH_TO_SRG);
    }

    @OutputFile
    @Optional
    public Provider<RegularFile> getSrgToNotchOutput() {
        return notchSrgFile(SRG_TO_NOTCH);
    }

    @OutputFile
    @Optional
    public Provider<RegularFile> getNotchToMcpOutput() {
        return notchSrgFile(NOTCH_TO_MCP);
    }

    @OutputFile
    @Optional
    public Provider<RegularFile> getMcpToNotchOutput() {
        return notchSrgFile(MCP_TO_NOTCH);
    }

    @TaskAction
    public void populate() throws IOException {
        var cacheBase = getCacheBaseDirectory().get().getAsFile().toPath();

        extractCsvs(getCsvMappings().get().getAsFile().toPath(), cacheBase);

        var srgsDir = srgsDirectory().get().getAsFile().toPath();
        Files.createDirectories(srgsDir);

        var srgToMcp = getSrgToMcpMappings().get().getAsFile().toPath();
        var mcpToSrg = getMcpToSrgMappings().get().getAsFile().toPath();

        copyTo(srgToMcp, srgsDir.resolve(SRG_TO_MCP));
        copyTo(mcpToSrg, srgsDir.resolve(MCP_TO_SRG));

        if (getNotchToSrgMappings().isPresent()) {
            var notchToSrg = getNotchToSrgMappings().get().getAsFile().toPath();
            copyTo(notchToSrg, srgsDir.resolve(NOTCH_TO_SRG));

            var notchSrg = readSrg(notchToSrg);
            var srgMcp = readSrg(srgToMcp);
            var composed = compose(notchSrg, srgMcp);

            writeSrg(notchSrg.inverse(), srgsDir.resolve(SRG_TO_NOTCH));
            writeSrg(composed, srgsDir.resolve(NOTCH_TO_MCP));
            writeSrg(composed.inverse(), srgsDir.resolve(MCP_TO_NOTCH));
        }

        getLogger().lifecycle("Populated ForgeGradle-2 MCP cache at {}", cacheBase);
    }

    /**
     * The single definition of the {@code <minecraftVersion>/srgs} segment, shared by the output declarations, the task
     * action and the run system properties so they cannot drift apart.
     */
    Provider<Directory> srgsDirectory() {
        return getCacheBaseDirectory().dir(getMinecraftVersion().map(version -> version + "/" + SRGS_DIRECTORY));
    }

    private Provider<RegularFile> srgFile(String name) {
        return srgsDirectory().map(dir -> dir.file(name));
    }

    private Provider<RegularFile> notchSrgFile(String name) {
        return getNotchToSrgMappings().flatMap(notchToSrg -> srgFile(name));
    }

    /**
     * Every write goes through a temporary sibling and an atomic move: the destination is a cache shared with whatever
     * else on the machine speaks ForgeGradle-2, so a half-written mapping file must never become visible there.
     */
    private static void copyTo(Path src, Path dst) throws IOException {
        try (var out = FileUtils.newSafeFileOutputStream(dst)) {
            Files.copy(src, out);
        }
    }

    private static void extractCsvs(Path mappingsZip, Path targetDir) throws IOException {
        Files.createDirectories(targetDir);
        try (var zip = new ZipFile(mappingsZip.toFile())) {
            for (String csv : MAPPING_CSVS) {
                var entry = zip.getEntry(csv);
                if (entry == null) continue;
                try (InputStream in = zip.getInputStream(entry);
                        var out = FileUtils.newSafeFileOutputStream(targetDir.resolve(csv))) {
                    in.transferTo(out);
                }
            }
        }
    }

    private static SrgMap readSrg(Path file) throws IOException {
        var map = new SrgMap();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                // CL:/FD: carry one pair (left, right); MD: carries (leftOwner/leftName leftDesc, rightOwner/rightName rightDesc).
                // Splitting with a 4-way limit leaves the right side of MD: (name + desc) intact as a single token.
                var parts = line.split("\\s+", 4);
                switch (parts[0]) {
                    case "CL:", "FD:" -> {
                        if (parts.length >= 3) map.put(parts[0], parts[1], parts[2]);
                    }
                    case "MD:" -> {
                        if (parts.length >= 4) map.put("MD:", parts[1] + " " + parts[2], parts[3]);
                    }
                }
            }
        }
        return map;
    }

    private static void writeSrg(SrgMap map, Path dst) throws IOException {
        Files.createDirectories(dst.getParent());
        var content = new StringBuilder();
        for (var entry : map.entries()) {
            content.append(entry.tag()).append(' ').append(entry.left()).append(' ').append(entry.right()).append('\n');
        }
        FileUtils.writeStringSafe(dst, content.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Compose two maps: for each left->mid in {@code first}, emit left->(mid looked up in {@code second}).
     */
    private static SrgMap compose(SrgMap first, SrgMap second) {
        var result = new SrgMap();
        for (var entry : first.entries()) {
            var target = second.get(entry.right());
            result.put(entry.tag(), entry.left(), target != null ? target : entry.right());
        }
        return result;
    }

    private static final class SrgMap {
        private final Map<String, Entry> byLeft = new LinkedHashMap<>();

        void put(String tag, String left, String right) {
            byLeft.put(left, new Entry(tag, left, right));
        }

        String get(String left) {
            var e = byLeft.get(left);
            return e != null ? e.right() : null;
        }

        SrgMap inverse() {
            var inv = new SrgMap();
            for (var e : byLeft.values()) inv.put(e.tag(), e.right(), e.left());
            return inv;
        }

        Collection<Entry> entries() {
            return byLeft.values();
        }

        private record Entry(String tag, String left, String right) {}
    }
}
