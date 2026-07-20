package net.neoforged.moddevgradle.internal;

import org.gradle.api.provider.Provider;
import org.jetbrains.annotations.Nullable;

/** Values produced by the artifact workflow for placeholders in a userdev run environment. */
public record RunTemplateParameters(
        @Nullable Provider<String> srgToMcp,
        @Nullable Provider<String> mcpMappings) {
    public static RunTemplateParameters empty() {
        return new RunTemplateParameters(null, null);
    }

    boolean isEmpty() {
        return srgToMcp == null && mcpMappings == null;
    }
}
