package net.neoforged.moddevgradle.internal;

import java.util.Objects;

/** Platform-provided configuration for exposing development mod outputs to the game loader. */
public record RunClasspathProfile(RunClasspathLayout layout, String discoveryProperty) {
    public RunClasspathProfile {
        Objects.requireNonNull(layout, "layout");
        Objects.requireNonNull(discoveryProperty, "discoveryProperty");
        if (discoveryProperty.isBlank()) {
            throw new IllegalArgumentException("Discovery property must not be blank");
        }
    }

    public static RunClasspathProfile modFolders() {
        return new RunClasspathProfile(RunClasspathLayout.MOD_FOLDERS, "fml.modFolders");
    }

    public static RunClasspathProfile isolated(String discoveryProperty) {
        return new RunClasspathProfile(RunClasspathLayout.ISOLATED_MOD_PATH, discoveryProperty);
    }

    public boolean excludesModOutputs() {
        return layout.excludesModOutputs();
    }
}
