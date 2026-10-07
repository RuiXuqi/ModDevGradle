package net.neoforged.moddevgradle.mcpforge.internal;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.neoforged.moddevgradle.internal.Branding;
import net.neoforged.moddevgradle.mcpforge.dsl.McpForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.file.FileSystemLocation;
import org.gradle.api.provider.Provider;

/**
 * The ForgeGradle 2 MCP cache layout, {@code ~/.gradle/caches/minecraft/de/oceanlabs/mcp/<name>/<version>/}. Legacy
 * tooling and scripts hardcode that path, and 1.12.2 mods (e.g. CodeChickenLib) read the mappings at runtime from the
 * {@code net.minecraftforge.gradle.GradleStart.*} system properties, so the MCP data is mirrored into the cache and the
 * properties are set on the runs. Only used for legacy MCP versions.
 */
final class ForgeGradleMcpCache {
    /** The system property namespace ForgeGradle-2's {@code GradleStartCommon} publishes the MCP data under. */
    private static final String GRADLE_START_PREFIX = "net.minecraftforge.gradle.GradleStart.";

    private ForgeGradleMcpCache() {}

    static void configure(
            Project project,
            ResolvedMcpPlatform profile,
            McpForgeExtension extension,
            McpMappingArtifacts mappings) {
        var mcpCoordinate = profile.mcpMappings();
        if (mcpCoordinate == null) {
            throw new IllegalStateException("FG2 cache compatibility requires MCP mappings");
        }
        // Resolve the FG-2 cache base dir at configuration time so the task stays config-cache compatible.
        var gradleUserHome = project.getGradle().getGradleUserHomeDir().toPath().toAbsolutePath();
        var fg2CacheBase = project.getProviders().provider(() -> {
            var withoutExt = mcpCoordinate.indexOf('@') >= 0 ? mcpCoordinate.substring(0, mcpCoordinate.indexOf('@')) : mcpCoordinate;
            var parts = withoutExt.split(":");
            var name = parts.length > 1 ? parts[1] : "mcp";
            var rawVersion = parts.length > 2 ? parts[2] : "unknown";
            var version = rawVersion.indexOf('-') >= 0 ? rawVersion.substring(0, rawVersion.indexOf('-')) : rawVersion;
            return gradleUserHome.resolve(Path.of("caches", "minecraft", "de", "oceanlabs", "mcp", name, version)).toFile();
        });
        var populateTask = project.getTasks().register("populateForgeGradleMcpCache", PopulateForgeGradleMcpCache.class, task -> {
            task.setGroup(Branding.MDG.internalTaskGroup());
            task.setDescription("Populates the ForgeGradle-2 MCP cache directory with ModDevGradle's MCP data for legacy-tool compatibility.");
            task.getMcpMappings().set(mcpCoordinate);
            task.getMinecraftVersion().set(profile.versionCapabilities().minecraftVersion());
            task.getCacheBaseDirectory().fileProvider(fg2CacheBase);
            task.getCsvMappings().set(mappings.mappingsCsv());
            task.getSrgToMcpMappings().set(mappings.intermediateToNamed());
            task.getMcpToSrgMappings().set(mappings.namedToIntermediate());
            task.getNotchToSrgMappings().set(mappings.notchToIntermediate());
        });
        project.getTasks().named("createMinecraftArtifacts", task -> task.finalizedBy(populateTask));

        // Mirror FG-2's GradleStartCommon: expose every SRG map it would have generated plus the CSV directory, so
        // 1.12.2 mods that read these at runtime resolve correctly. Taking the values from the task's own output
        // declarations keeps the run free of any Project reference and makes it wait for the cache to be populated.
        var gradleStartProperties = populateTask.map(ForgeGradleMcpCache::gradleStartProperties);
        extension.getRuns().configureEach(run -> run.getSystemProperties().putAll(gradleStartProperties));
    }

    private static Map<String, String> gradleStartProperties(PopulateForgeGradleMcpCache task) {
        var properties = new LinkedHashMap<String, String>();
        properties.put(GRADLE_START_PREFIX + "csvDir", absolutePath(task.getCacheBaseDirectory().get()));
        properties.put(GRADLE_START_PREFIX + "srgDir", absolutePath(task.srgsDirectory().get()));
        putSrgProperty(properties, "notch-srg", task.getNotchToSrgOutput());
        putSrgProperty(properties, "notch-mcp", task.getNotchToMcpOutput());
        putSrgProperty(properties, "srg-mcp", task.getSrgToMcpOutput());
        putSrgProperty(properties, "mcp-srg", task.getMcpToSrgOutput());
        putSrgProperty(properties, "mcp-notch", task.getMcpToNotchOutput());
        return properties;
    }

    /**
     * Absent outputs are left out, so the properties describe exactly the files the task declares that it writes.
     */
    private static void putSrgProperty(
            Map<String, String> properties,
            String name,
            Provider<? extends FileSystemLocation> output) {
        var location = output.getOrNull();
        if (location != null) {
            properties.put(GRADLE_START_PREFIX + "srg." + name, absolutePath(location));
        }
    }

    private static String absolutePath(FileSystemLocation location) {
        return location.getAsFile().getAbsolutePath();
    }
}
