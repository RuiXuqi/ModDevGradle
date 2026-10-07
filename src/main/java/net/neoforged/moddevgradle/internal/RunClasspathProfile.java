package net.neoforged.moddevgradle.internal;

import org.jetbrains.annotations.ApiStatus;

/**
 * Platform-provided configuration for exposing development mod outputs to the game loader.
 *
 * @param excludesModOutputs whether mod outputs are kept off the launch classpath and only handed to the loader
 *                           through {@code discoveryProperty}, instead of being on both
 * @param discoveryProperty  the system property the loader reads the discoverable mod outputs from
 */
@ApiStatus.Internal
public record RunClasspathProfile(boolean excludesModOutputs, String discoveryProperty) {
    public static RunClasspathProfile modFolders() {
        return new RunClasspathProfile(false, "fml.modFolders");
    }

    public static RunClasspathProfile isolated(String discoveryProperty) {
        return new RunClasspathProfile(true, discoveryProperty);
    }
}
