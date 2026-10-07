package net.neoforged.moddevgradle.mcpforge.dsl;

import javax.inject.Inject;
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyModdingSettings;
import org.gradle.api.Project;
import org.jetbrains.annotations.Nullable;

/**
 * Settings for the mcpforge {@code enable {}} block. The mcpforge toolchain only supports the decompile+recompile
 * path.
 */
public abstract class McpForgeModdingSettings extends LegacyModdingSettings {
    @Nullable
    private String cleanroomVersion;

    @Nullable
    private String mcpMappings;

    @Inject
    public McpForgeModdingSettings(Project project) {
        super(project);
    }

    public @Nullable String getCleanroomVersion() {
        return cleanroomVersion;
    }

    /**
     * Cleanroom version for Minecraft 1.12.2. This is mutually exclusive with the other platform versions.
     */
    public void setCleanroomVersion(String version) {
        this.cleanroomVersion = version;
    }

    /**
     * Gradle dependency notation of the legacy MCP mapping zip, e.g.
     * {@code de.oceanlabs.mcp:mcp_stable:39-1.12@zip}. Optional: NeoFormRuntime picks a default mapping zip for the
     * legacy MCP toolchain, and this overrides it.
     *
     * <p>Setting it also makes the build mirror the MCP data into the ForgeGradle-2 cache layout and hand the runs the
     * {@code net.minecraftforge.gradle.GradleStart.*} properties pointing at it, which is what 1.12.2 mods that read
     * their mappings the ForgeGradle-2 way expect. Cleanroom's loader does not, so it skips that mirroring.
     */
    public @Nullable String getMcpMappings() {
        return mcpMappings;
    }

    public void setMcpMappings(String mcpMappings) {
        this.mcpMappings = mcpMappings;
    }
}
