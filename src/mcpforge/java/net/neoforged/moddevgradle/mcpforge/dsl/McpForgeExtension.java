package net.neoforged.moddevgradle.mcpforge.dsl;

import javax.inject.Inject;
import net.neoforged.moddevgradle.dsl.DataFileCollection;
import net.neoforged.moddevgradle.dsl.ModDevExtension;
import net.neoforged.moddevgradle.internal.ModDevArtifactsWorkflow;
import net.neoforged.moddevgradle.mcpforge.internal.McpForgeModDevPlugin;
import org.gradle.api.Action;
import org.gradle.api.InvalidUserCodeException;
import org.gradle.api.Project;
import org.gradle.api.provider.ListProperty;

/**
 * The {@code mcpForge} extension for the mcpforge plugin, owning its {@link #enable(Action)} wiring.
 * Settings are provided by {@link McpForgeModdingSettings}.
 */
public abstract class McpForgeExtension extends ModDevExtension {
    private final Project project;

    @Inject
    public McpForgeExtension(Project project,
            DataFileCollection accessTransformers,
            DataFileCollection interfaceInjectionData) {
        super(project, accessTransformers, interfaceInjectionData);
        this.project = project;
    }

    /**
     * Coordinates of the jars that supply the Mixin runtime.
     * <p>
     * Mod dependencies that bundle {@code org.spongepowered.asm.*} themselves have those classes removed while they are
     * remapped, so that an old bundled copy cannot shadow the Mixin version the workspace is meant to use. The jars
     * declared here are the ones that are meant to supply it, and are left as they are.
     */
    public abstract ListProperty<String> getMixinProviders();

    /**
     * Declares a jar as a supplier of the Mixin runtime.
     * <p>
     * For example:
     * <code>
     * mixinProvider 'zone.rong:mixinbooter:10.7'
     * </code>
     *
     * @see #getMixinProviders()
     */
    public void mixinProvider(String notation) {
        getMixinProviders().add(notation);
    }

    /**
     * Enables modding for the main source set using the given Forge version.
     * <p>
     * Shorthand for:
     * <code>
     * enable { forgeVersion = '...' }
     * </code>
     */
    public void setVersion(String version) {
        enable(settings -> settings.setForgeVersion(version));
    }

    /**
     * Enables modding for the main source set in vanilla MCP mode.
     * <p>
     * Shorthand for:
     * <code>
     * enable { mcpVersion = '...' }
     * </code>
     */
    public void setMcpVersion(String version) {
        enable(settings -> settings.setMcpVersion(version));
    }

    /** After enabling, the MCP version picked. Throws if not enabled. */
    public String getMcpVersion() {
        var dependencies = ModDevArtifactsWorkflow.get(project).dependencies();
        if (dependencies.neoFormDependency() == null) {
            throw new InvalidUserCodeException("You cannot retrieve the MCP version without setting it first.");
        }
        return dependencies.neoFormDependency().getVersion();
    }

    public void enable(Action<McpForgeModdingSettings> customizer) {
        var plugin = project.getPlugins().getPlugin(McpForgeModDevPlugin.class);

        var settings = project.getObjects().newInstance(McpForgeModdingSettings.class);
        customizer.execute(settings);

        plugin.enable(project, settings, this);
    }
}
