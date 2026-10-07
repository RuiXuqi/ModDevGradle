package net.neoforged.moddevgradle.legacyforge.dsl;

import java.util.HashSet;
import java.util.Set;
import javax.inject.Inject;
import net.neoforged.moddevgradle.internal.utils.ExtensionUtils;
import org.gradle.api.Project;
import org.gradle.api.tasks.SourceSet;
import org.jetbrains.annotations.Nullable;

/**
 * The settings that the {@code enable {}} blocks of the legacy Forge and the MCP plugin have in common: the
 * platform to build against, the source sets that get access to Minecraft, and whether the jar is reobfuscated.
 * Exactly one platform version has to be set.
 */
public abstract class LegacyModdingSettings {
    @Nullable
    private String neoForgeVersion;

    @Nullable
    private String forgeVersion;

    @Nullable
    private String mcpVersion;

    private Set<SourceSet> enabledSourceSets = new HashSet<>();

    private boolean obfuscateJar = true;

    @Inject
    public LegacyModdingSettings(Project project) {
        // By default, enable modding deps only for the main source set
        var sourceSets = ExtensionUtils.getSourceSets(project);
        var mainSourceSet = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        enabledSourceSets.add(mainSourceSet);
    }

    public @Nullable String getNeoForgeVersion() {
        return neoForgeVersion;
    }

    public @Nullable String getForgeVersion() {
        return forgeVersion;
    }

    public @Nullable String getMcpVersion() {
        return mcpVersion;
    }

    /**
     * NeoForge version number. This is mutually exclusive with the other platform versions.
     * Only NeoForge for Minecraft 1.20.1 is supported: both plugins request NeoForge as
     * {@code net.neoforged:forge}, which is how that version line is published.
     */
    public void setNeoForgeVersion(String version) {
        this.neoForgeVersion = version;
    }

    /**
     * Minecraft Forge version. This is mutually exclusive with the other platform versions.
     */
    public void setForgeVersion(String version) {
        this.forgeVersion = version;
    }

    /**
     * Set this to a version of <a href="https://maven.neoforged.net/#/releases/de/oceanlabs/mcp/mcp">MCP</a>
     * to compile against Vanilla artifacts that have no Forge code added.
     * This is mutually exclusive with the other platform versions.
     */
    public void setMcpVersion(String version) {
        this.mcpVersion = version;
    }

    /**
     * Contains the list of source sets for which access to Minecraft classes should be configured.
     * Defaults to the main source set, but can also be set to an empty list.
     */
    public Set<SourceSet> getEnabledSourceSets() {
        return enabledSourceSets;
    }

    public void setEnabledSourceSets(Set<SourceSet> enabledSourceSets) {
        this.enabledSourceSets = enabledSourceSets;
    }

    /**
     * {@return true if the default reobfuscation task should be created}
     */
    public boolean isObfuscateJar() {
        return obfuscateJar;
    }

    public void setObfuscateJar(boolean obfuscateJar) {
        this.obfuscateJar = obfuscateJar;
    }
}
