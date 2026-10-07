package net.neoforged.moddevgradle.legacyforge.dsl;

import javax.inject.Inject;
import org.gradle.api.Project;

/**
 * Settings for the legacy Forge {@code enable {}} block. On top of the shared {@link LegacyModdingSettings}, this
 * adds the no-recompile option, which the Forge and NeoForge binary-patch path supports.
 */
public abstract class LegacyForgeModdingSettings extends LegacyModdingSettings {
    private boolean disableRecompilation = "true".equals(System.getenv("CI"));

    @Inject
    public LegacyForgeModdingSettings(Project project) {
        super(project);
    }

    /**
     * {@code true} if MDG should skip the NeoForm decompilation/recompilation pipeline,
     * and instead apply transforms on the .class files and use binary patches.
     * This leads to a faster setup since Minecraft doesn't need to be decompiled,
     * however source files will not be available.
     * {@code false} by default.
     */
    public boolean isDisableRecompilation() {
        return disableRecompilation;
    }

    public void setDisableRecompilation(boolean disableRecompilation) {
        this.disableRecompilation = disableRecompilation;
    }
}
